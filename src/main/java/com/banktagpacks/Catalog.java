package com.banktagpacks;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Immutable, data-only pack descriptions. No game/client access while parsing. */
final class Catalog {
    static final int LIMIT = 700;
    static final int MAX_LENGTH = 24000;

    static final class Slot {
        final String section;
        final List<Integer> choices;
        final int amount;
        final boolean optional;

        Slot(String section, List<Integer> choices, int amount, boolean optional) {
            this.section = section;
            this.choices = List.copyOf(choices);
            this.amount = amount;
            this.optional = optional;
        }

        boolean gear() {
            return section.equalsIgnoreCase("Gear");
        }

        boolean equipment() {
            return gear()
                    || section.equalsIgnoreCase("Switches")
                    || section.equalsIgnoreCase("Switch")
                    || section.equalsIgnoreCase("Special")
                    || section.equalsIgnoreCase("Special attack");
        }

        boolean store() {
            return section.equalsIgnoreCase("Store") || section.equalsIgnoreCase("Loot");
        }
    }

    static final class Pack {
        final String key, category, activity, title, keywords, definition, index;
        final int scope;
        final List<Slot> slots;

        Pack(String[] f, List<Slot> list, String search) {
            key = f[0];
            scope = Integer.parseInt(f[1]);
            category = f[2];
            activity = f[3];
            title = f[4];
            keywords = f[5];
            definition = f[6];
            slots = List.copyOf(list);
            index =
                    (category
                                    + " "
                                    + activity
                                    + " "
                                    + title
                                    + " "
                                    + keywords
                                    + " "
                                    + search
                                    + " "
                                    + Discovery.aliases(activity, category))
                            .toLowerCase(Locale.ROOT);
        }

        String label() {
            return title.equalsIgnoreCase(activity) ? title : activity + " · " + title;
        }

        boolean matches(String search) {
            for (String term : search.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
                if (!index.contains(term)) return false;
            }
            return true;
        }

        int icon() {
            return slots.get(0).choices.get(0);
        }
    }

    final Map<String, Discovery.Guide> guides = new LinkedHashMap<>();
    final Set<String> community = new HashSet<>();
    final Map<Integer, GridStyle.Rule> combatStyles = new HashMap<>();
    final Map<String, Pack> all = new LinkedHashMap<>();
    final Map<Integer, String> names = new HashMap<>();
    final Map<String, Integer> primary = new HashMap<>();
    final Map<Integer, List<Integer>> variants = new HashMap<>();
    final Map<Integer, Map<String, Integer>> requirements = new HashMap<>();
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    static String normalize(String text) {
        return WHITESPACE.matcher(text.toLowerCase(Locale.ROOT).replace('’', '\'')).replaceAll("");
    }

    private static void lines(String file, Consumer<String> read) throws IOException {
        try (BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(
                                Objects.requireNonNull(
                                        Catalog.class.getResourceAsStream(file), file),
                                StandardCharsets.UTF_8))) {
            String line;
            int row = 0;
            while ((line = in.readLine()) != null) {
                row++;
                if (line.isBlank() || line.startsWith("#")) continue;
                try {
                    read.accept(line);
                } catch (RuntimeException ex) {
                    throw new IOException(file + " row " + row + " " + ex.getMessage(), ex);
                }
            }
        }
    }

    Catalog() throws IOException {
        lines(
                "items.tsv",
                line -> {
                    String[] f = line.split("\t");
                    List<Integer> ids = new ArrayList<>();
                    for (String str : f[1].split(",")) {
                        int id = Integer.parseInt(str);
                        ids.add(id);
                        names.put(id, f[0]);
                    }
                    primary.putIfAbsent(normalize(f[0]), ids.get(0));
                    variants.put(ids.get(0), List.copyOf(ids));
                });
        lines(
                "requirements.tsv",
                line -> {
                    String[] fields = line.split("\t");
                    Map<String, Integer> skills = new LinkedHashMap<>();
                    for (String requirement : fields[1].split(",")) {
                        String[] parts = requirement.split("=");
                        int level = Integer.parseInt(parts[1]);
                        require(level >= 1 && level <= 99, "Invalid skill level");
                        skills.put(parts[0], level);
                    }
                    require(
                            requirements.put(id(fields[0]), Map.copyOf(skills)) == null,
                            "Duplicate skill rule");
                });
        lines(
                "boss-guides.tsv",
                line -> {
                    String[] f = line.split("\t", -1);
                    require(
                            f.length == 5
                                    && f[3].startsWith("https://oldschool.runescape.wiki/w/")
                                    && f[4].matches("[0-9]+"),
                            "Invalid wiki reference");
                    require(
                            guides.put(f[0], new Discovery.Guide(id(f[1]), f[2], f[3], f[4]))
                                    == null,
                            "Duplicate guide");
                });
        // Keep explicitly requested forms exact. A generic name may accept a usable equivalent.
        Pattern barrows =
                Pattern.compile(
                        "^((?:Ahrim|Guthan|Torag|Dharok|Verac|Karil)'s .+) (100|75|50|25)$");
        for (int id : new TreeSet<>(primary.values())) {
            String name = name(id);
            java.util.regex.Matcher m = barrows.matcher(name);
            if (m.matches()) variant(m.group(1), id);
            if (name.endsWith(" (or)")) variant(name.substring(0, name.length() - 5), id);
            if (name.endsWith(" slayer helmet (i)")) variant("Slayer helmet (i)", id);
            if (name.endsWith(" slayer helmet")) variant("Slayer helmet", id);
            if (name.equals("Dragon hunter crossbow (b)")
                    || name.equals("Dragon hunter crossbow (t)"))
                variant("Dragon hunter crossbow", id);
            if (name.equals("Bow of Faerdhinen (c)")) variant("Bow of Faerdhinen", id);
            if (name.startsWith("Trident of the Seas (")) variant("Trident of the Seas", id);
            if (name.startsWith("Trident of the Swamp (")) variant("Trident of the Swamp", id);
        }
        variant("Divine rune pouch", id("Divine rune pouch (l)"));
        variant("Rune pouch", id("Rune pouch (l)"));
        for (int id : primary.values()) {
            Map<String, Integer> req = requirements.get(id);
            if (req != null)
                for (int variant : variants.get(id)) requirements.putIfAbsent(variant, req);
        }
        lines(
                "combat-styles.tsv",
                line -> {
                    String[] f = line.split("\t", -1);
                    require(
                            f.length == 3 && (f[1].equals("Weapon") || f[1].equals("Item")),
                            "Invalid gear style");
                    GridStyle.Rule role = new GridStyle.Rule(f[0], f[1].equals("Weapon"));
                    require(combatStyles.put(id(f[2]), role) == null, "Duplicate gear style");
                });
        // Preserve these roles for charged, locked and ornamental variants too.
        for (int id : primary.values()) {
            GridStyle.Rule role = combatStyles.get(id);
            if (role != null)
                for (int variant : variants.get(id)) combatStyles.putIfAbsent(variant, role);
        }
        for (String file : List.of("routines.tsv", "combat.tsv", "utility.tsv", "community.tsv")) {
            lines(
                    file,
                    line -> {
                        String[] f = line.split("\t", -1);
                        require(
                                f.length == 7
                                        && f[0].matches("[a-z0-9_-]+")
                                        && f[1].matches("[123]"),
                                "Invalid row");
                        if (file.equals("community.tsv")) community.add(f[0]);
                        require(all.putIfAbsent(f[0], parse(f)) == null, "Duplicate pack " + f[0]);
                    });
        }
    }

    private void variant(String base, int alternate) {
        Integer main = primary.get(normalize(base));
        if (main == null || alternate == main) return;
        Set<Integer> union = new LinkedHashSet<>(variants.get(main));
        union.addAll(variants.get(alternate));
        variants.put(main, List.copyOf(union));
    }

    String name(int id) {
        return names.getOrDefault(id, "Unknown item");
    }

    int id(String name) {
        Integer id = primary.get(normalize(name));
        require(
                id != null,
                "Unknown item “" + name.substring(0, Math.min(54, name.length())) + "”");
        return id;
    }

    static void require(boolean ok, String msg) {
        if (!ok) throw new IllegalArgumentException(msg);
    }

    static String clean(String value, int size) {
        require(
                value != null
                        && !value.isBlank()
                        && value.length() <= size
                        && !Pattern.compile("[\\p{Cntrl}<>]").matcher(value).find(),
                "Use 1–" + size + " plain characters");
        return value.trim();
    }

    Pack custom(String key, String title, String definition) {
        return parse(
                new String[] {
                    key, "1", "Custom", "Personal", clean(title, 76), "personal", definition.trim()
                });
    }

    private Pack parse(String[] f) {
        require(f[6].length() <= MAX_LENGTH, "Layout too long");
        List<Slot> slots = new ArrayList<>();
        StringBuilder terms = new StringBuilder();
        for (String part : f[6].split("/", -1)) {
            int eq = part.indexOf('=');
            require(eq > 0, "Start each section with a name and =");
            String section = clean(part.substring(0, eq), 48);
            for (String token : part.substring(eq + 1).split(";", -1)) {
                String text = token.trim();
                boolean optional = text.startsWith("?");
                if (optional) text = text.substring(1);
                int star = text.indexOf('*');
                int qty = 1;
                if (star >= 0) {
                    require(
                            text.substring(0, star).matches("[1-9][0-9]{0,8}"),
                            "Use a positive whole quantity");
                    qty = Integer.parseInt(text.substring(0, star));
                    text = text.substring(star + 1);
                }
                List<Integer> options = new ArrayList<>();
                for (String n : text.split("\\|", -1)) {
                    int choice = id(n);
                    if (!options.contains(choice)) options.add(choice);
                    require(options.size() <= 160, "Too many alternatives");
                    terms.append(name(choice)).append(' ');
                }
                slots.add(new Slot(section, options, qty, optional));
                require(slots.size() <= LIMIT, "Too many item slots");
            }
        }
        return new Pack(f, slots, terms.toString());
    }

    // This format is deliberately limited to curated text fields, with no account data.
    String exportPack(Pack pack) {
        return "BTP1\t" + pack.title + "\t" + pack.definition;
    }

    Pack importPack(String key, String raw) {
        require(raw != null && raw.length() <= MAX_LENGTH + 96, "Invalid import size");
        String[] fields = raw.strip().split("\t", -1);
        require(fields.length == 3 && fields[0].equals("BTP1"), "Paste a Bank Tag Packs export");
        return custom(key, fields[1], fields[2]);
    }

    // The data interchange format stays lossless. Interactive views omit historical
    // stack targets, even for packs created before low-stock reminders existed.
    String displayDefinition(Pack pack) {
        List<Slot> slots = new ArrayList<>();
        for (Slot slot : pack.slots)
            slots.add(
                    slot.amount > 1 && slot.choices.stream().allMatch(id -> Restock.stack(this, id))
                            ? new Slot(slot.section, slot.choices, 1, slot.optional)
                            : slot);
        return serialize(slots);
    }

    String describe(Slot s) {
        StringJoiner j = new StringJoiner("|");
        for (int choice : s.choices) j.add(name(choice));
        return (s.optional ? "?" : "") + (s.amount == 1 ? "" : s.amount + "*") + j;
    }

    String serialize(List<Slot> slots) {
        StringBuilder result = new StringBuilder();
        String previous = "";
        for (Slot s : slots) {
            if (!previous.equals(s.section)) {
                if (result.length() > 0) result.append('/');
                result.append(s.section).append('=');
                previous = s.section;
            } else result.append(';');
            result.append(describe(s));
        }
        return result.toString();
    }

    String combine(Collection<Pack> packs) {
        Map<List<Integer>, Slot> items = new LinkedHashMap<>();
        for (Pack p : packs) {
            for (Slot s : p.slots) {
                items.merge(
                        s.choices,
                        s,
                        (a, b) ->
                                new Slot(
                                        a.store() && !b.store() ? b.section : a.section,
                                        a.choices,
                                        Math.max(a.amount, b.amount),
                                        (a.optional || a.store()) && (b.optional || b.store())));
            }
        }
        return serialize(new ArrayList<>(items.values()));
    }
}
