package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.LibraryPanel.*;
import static com.banktagpacks.Planner.*;

import com.banktagpacks.Book.Shape;

import net.runelite.client.util.LinkBrowser;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** User-initiated edits. All dialogs run on the Swing event thread. */
final class Tools {
    private Tools() {}

    static String escape(String v) {
        return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String nextId() {
        return "custom-" + UUID.randomUUID();
    }

    private static void tell(Component owner, Object text) {
        // Swing labels can render HTML, including in malformed user input reported by the parser.
        if (text instanceof String) text = ((String) text).replace('<', '‹').replace('>', '›');
        JOptionPane.showMessageDialog(
                owner, text, "Bank Tag Packs", JOptionPane.INFORMATION_MESSAGE);
    }

    // A modal dialog runs a nested event loop. Login, logout or a profile switch
    // can replace the active book while the user is reading the prompt.
    private static boolean current(LibraryPanel v, Book expected) {
        if (v.book == expected) return true;
        v.message("Profile changed · reopen this tool");
        return false;
    }

    private static boolean ok(LibraryPanel v, String title, Object body) {
        Book b = v.book;
        return JOptionPane.showConfirmDialog(
                                v,
                                body,
                                title,
                                JOptionPane.OK_CANCEL_OPTION,
                                JOptionPane.PLAIN_MESSAGE)
                        == JOptionPane.OK_OPTION
                && current(v, b);
    }

    private static int choice(LibraryPanel v, String title, Object body, String... options) {
        Book b = v.book;
        int answer =
                JOptionPane.showOptionDialog(
                        v,
                        body,
                        title,
                        JOptionPane.DEFAULT_OPTION,
                        JOptionPane.PLAIN_MESSAGE,
                        null,
                        options,
                        options[0]);
        return current(v, b) ? answer : -1;
    }

    private static <T> JComboBox<T> combo(T[] values, T current) {
        JComboBox<T> box = new JComboBox<>(values);
        box.setSelectedItem(current);
        return box;
    }

    private static JPanel form(Object... pairs) {
        JPanel result = new JPanel(new GridLayout(0, 2, 9, 5));
        for (Object o : pairs)
            result.add(o instanceof Component ? (Component) o : new JLabel(o.toString()));
        return result;
    }

    private static JTextArea area(String text, int rows) {
        JTextArea a = new JTextArea(text, rows, 45);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        return a;
    }

    private static void share(Component owner, String text, String hint) {
        JTextArea a = area(text, 8);
        a.setEditable(false);
        a.setWrapStyleWord(false);
        a.selectAll();
        tell(owner, new Object[] {hint, new JScrollPane(a), "Select all and copy to share."});
    }

    static void menu(LibraryPanel v, String selected) {
        switch (selected) {
            case "Bank review":
                v.bankReview();
                break;
            case "Equipment upgrades":
                v.go(1);
                v.filter = "Upgrades";
                v.header();
                v.refresh(0);
                break;
            case "Undo last change":
                if (v.undo.isEmpty()) tell(v, "No changes to undo in this session.");
                else {
                    if (v.savingTab()) {
                        v.message("Finish adding your tab first.");
                        return;
                    }
                    v.book = Book.read(v.gson, v.undo.getFirst(), v.c);
                    v.undo.removeFirst();
                    v.settingsChanged();
                    v.save();
                    v.go(v.tab);
                }
                break;
            default:
                LinkBrowser.browse(
                        "https://github.com/tyleralthouse1994/bank-tag-packs/blob/main/CONTRIBUTING.md");
        }
    }

    static String names(LibraryPanel v, Set<Integer> ids) {
        return ids.stream().map(v.c::name).collect(Collectors.joining("\n"));
    }

    static void global(LibraryPanel v, JTextArea always, JTextArea hidden, JTextArea swaps) {
        Book b = v.book;
        try {
            Set<Integer> fixed = new LinkedHashSet<>(), excluded = new HashSet<>();
            Map<Integer, Integer> replace = new LinkedHashMap<>();
            for (String n : always.getText().split("\n")) if (!n.isBlank()) fixed.add(v.c.id(n));
            for (String n : hidden.getText().split("\n")) if (!n.isBlank()) excluded.add(v.c.id(n));
            for (String n : swaps.getText().split("\n"))
                if (!n.isBlank()) {
                    String[] pair = n.split("=", -1);
                    require(pair.length == 2, "Enter an item on both sides of =");
                    int from = v.c.id(pair[0]), to = v.c.id(pair[1]);
                    require(
                            from != to && replace.putIfAbsent(from, to) == null,
                            "Use each original item once and choose a different replacement.");
                }
            require(fixed.size() <= 32, "Pin at most 32 items.");
            require(
                    Collections.disjoint(excluded, fixed)
                            && Collections.disjoint(excluded, replace.values()),
                    "An excluded item cannot also be pinned or used as a replacement.");
            long affected =
                    b.collection.values().stream()
                            .filter(
                                    p ->
                                            p.slots.stream()
                                                    .anyMatch(
                                                            s ->
                                                                    s.choices.stream()
                                                                            .anyMatch(
                                                                                    replace
                                                                                            ::containsKey)))
                            .count();
            if (ok(
                    v,
                    "Apply across this profile?",
                    replace.size()
                            + " replacements affect "
                            + affected
                            + " layouts. Check equipment compatibility."))
                v.apply(
                        () -> {
                            b.always = fixed;
                            b.block = excluded;
                            b.replacements = replace;
                        });
            return;
        } catch (IllegalArgumentException e) {
            v.message(e.getMessage());
        }
    }

    static void folder(LibraryPanel v, String name, List<Pack> group) {
        Book b = v.book;
        int action =
                choice(
                        v,
                        name,
                        group.size() + " layouts in this group",
                        "Save group to My packs",
                        b.muted.contains(name) ? "Resume" : "Pause",
                        "Move",
                        "Color",
                        b.subscriptions.contains(name) ? "Unsubscribe" : "Subscribe",
                        "Cancel");
        if (action < 0 || action == 5) return;
        if (action == 0)
            v.apply(
                    () ->
                            group.forEach(
                                    p -> {
                                        b.enable(p, true);
                                        v.planner.baseline(p, b, v.stock);
                                    }));
        if (action == 1)
            v.apply(
                    () -> {
                        toggle(b.muted, name);
                    });
        if (action == 2) move(v, group);
        if (action == 3) {
            Color result = JColorChooser.showDialog(v, "Folder color", v.gold);
            if (result != null && current(v, b)) v.apply(() -> b.colors.put(name, result.getRGB()));
        }
        if (action == 4) {
            boolean on = b.subscriptions.contains(name);
            if (!on && group.stream().anyMatch(p -> !p.category.equals(name))) {
                tell(v, "Subscribe from a category in Browse.");
                return;
            }
            if (!on
                    && !ok(
                            v,
                            "Subscribe to " + name + "?",
                            "Save all current and future packs in this category, including other"
                                    + " catalog levels?")) return;
            v.apply(
                    () -> {
                        toggle(b.subscriptions, name);
                        b.index(v.c);
                    });
        }
    }

    private static void move(LibraryPanel v, List<Pack> packs) {
        Book b = v.book;
        String folder =
                JOptionPane.showInputDialog(v, "Folder name, or leave blank for the default");
        if (folder == null || !current(v, b)) return;
        if (!folder.isBlank() && !folder.matches("[\\p{L}0-9 _-]{1,42}")) {
            tell(v, "Use up to 42 letters, spaces or numbers.");
            return;
        }
        v.apply(
                () -> {
                    if (v.book.folders == Folders.Automatic) v.book.folders = Folders.Hybrid;
                    packs.forEach(p -> v.book.change(p).folder = folder.trim());
                });
    }

    static void bulk(LibraryPanel v) {
        Book b = v.book;
        List<Pack> packs =
                v.selected.stream()
                        .map(v.book.collection::get)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toList());
        if (packs.isEmpty()) return;
        int a =
                choice(
                        v,
                        "Bulk actions",
                        packs.size() + " layouts selected",
                        "Save to My packs",
                        "Remove from My packs",
                        "Favorite",
                        "Move",
                        "Combine",
                        "Reset",
                        "Compare",
                        "Cancel");
        if (a < 0 || a == 7) return;
        if (a == 6) {
            Comparison.show(v, packs);
            return;
        }
        if (a == 3) move(v, packs);
        else if (a == 4) {
            try {
                editor(v, v.c.custom(nextId(), "Combined trip", v.c.combine(packs)), true);
            } catch (IllegalArgumentException ex) {
                tell(v, ex.getMessage());
            }
        } else {
            if (a == 5
                    && !ok(
                            v,
                            "Reset selected packs?",
                            "This removes personal edits and deletes selected custom packs."))
                return;
            v.apply(
                    () -> {
                        for (Pack p : packs) {
                            if (a < 2) b.enable(p, a == 0);
                            if (a == 0) v.planner.baseline(p, b, v.stock);
                            if (a == 2) v.book.favorites.add(p.key);
                            if (a == 5) v.book.reset(v.c, p);
                        }
                    });
        }
        if (b == v.book) {
            v.selected.clear();
            v.bulk = false;
            v.refresh();
        }
    }

    static String[] options(LibraryPanel v, Pack p) {
        Book b = v.book;
        return new String[] {
            "Notes and icon",
            "Move to folder",
            "Duplicate",
            "Share BTP1",
            "Export to Bank Tags",
            b.hidden.contains(p.key) ? "Unhide" : "Hide",
            "Use global layout defaults",
            b.enabled.contains(p.key) ? "Move to top of My packs" : "Save at top of My packs",
            "Wiki search",
            b.custom.contains(p.key) ? "Delete custom pack" : "Reset to original",
            "Restore excluded items",
            "Review ignored upgrades again",
            b.favorites.contains(p.key) ? "Remove from Favorites" : "Save to Favorites",
            b.pinned.contains(p.key) ? "Unpin shortcut" : "Pin shortcut"
        };
    }

    static void packAction(LibraryPanel v, Pack p, int a) {
        Book b = v.book;
        String action = options(v, p)[a];
        if (a == 1) move(v, List.of(p));
        if (a == 2) editor(v, p, true);
        if (a == 3)
            share(
                    v,
                    v.c.exportPack(v.c.custom(p.key, p.title, v.c.displayDefinition(p))),
                    "Template with quantities and alternatives. Personal notes, locks and grid"
                            + " positions stay private.");
        if (a == 4) {
            Plan plan = v.planner.plan(p, b, v.stock);
            if (plan.grid.isEmpty()) {
                tell(v, "No visible items. Choose Complete to export every item.");
                return;
            }
            String tag = b.custom.contains(p.key) ? p.title : p.label();
            tag = tag.replaceAll("[,<>/:]", " ").strip();
            if (tag.isEmpty()) tag = "My pack";
            JTextField name = new JTextField(tag.substring(0, Math.min(76, tag.length())));
            Object[] form = {
                "Choose a new tag name. Importing over an existing name can replace its layout.",
                name,
                plan.grid.size()
                        + " visible cells from "
                        + b.mode(p)
                        + " mode. Review the items before sharing."
            };
            if (!ok(v, "Export visible layout to Bank Tags", form)) return;
            try {
                int icon = b.pref(p).icon > 0 ? b.pref(p).icon : p.icon();
                share(
                        v,
                        nativeExport(v.c, name.getText(), icon, plan.grid),
                        "RuneLite Bank Tags v1 · Visible items and positions only. Quantities and"
                                + " notes stay private.");
            } catch (IllegalArgumentException ex) {
                tell(v, ex.getMessage());
            }
        }
        if (a == 5) v.apply(() -> toggle(b.hidden, p.key));
        if (a == 6)
            v.apply(
                    () -> {
                        b.change(p).mode = null;
                        b.change(p).shape = null;
                    });
        if (a == 7)
            v.apply(
                    () -> {
                        b.enable(p, true);
                        v.planner.baseline(p, b, v.stock);
                        Set<String> order = new LinkedHashSet<>();
                        order.add(p.key);
                        order.addAll(b.enabled);
                        b.enabled = order;
                    });
        if (a == 8)
            LinkBrowser.browse(
                    "https://oldschool.runescape.wiki/w/Special:Search?search="
                            + java.net.URLEncoder.encode(
                                    p.activity, java.nio.charset.StandardCharsets.UTF_8));
        if (a == 9
                && ok(
                        v,
                        action + "?",
                        p.label() + "\nThis will discard the personal layout and its notes.")) {
            v.apply(() -> b.reset(v.c, p));
            v.back();
        }
        if (a == 10) v.apply(() -> b.change(p).excluded.clear());
        if (a == 11) v.apply(() -> b.change(p).ignored.clear());
        if (a == 12) v.apply(() -> toggle(b.favorites, p.key));
        if (a == 13)
            v.apply(
                    () -> {
                        b.enable(p, true);
                        toggle(b.pinned, p.key);
                    });
    }

    static void editor(LibraryPanel v, Pack original, boolean copy) {
        Book b = v.book;
        String key = copy || original == null ? nextId() : original.key;
        JTextField title = new JTextField(original == null ? "My trip" : original.title);
        JTextArea data =
                area(
                        original == null
                                ? "Tools=Spade\nTravel=Teleport to house"
                                : v.c.displayDefinition(original).replace("/", "\n"),
                        9);
        JTextField search = new JTextField();
        DefaultListModel<String> model = new DefaultListModel<>();
        JList<String> items = new JList<>(model);
        items.setVisibleRowCount(4);
        List<String> choices =
                v.c.primary.values().stream().map(v.c::name).sorted().collect(Collectors.toList());
        watch(
                search,
                () -> {
                    model.clear();
                    String term = normalize(search.getText());
                    if (!term.isEmpty())
                        choices.stream()
                                .filter(n -> normalize(n).contains(term))
                                .limit(60)
                                .forEach(model::addElement);
                });
        JButton add =
                v.button(
                        "Append to last section",
                        () -> {
                            String n = items.getSelectedValue();
                            if (n == null) return;
                            String d = data.getText().stripTrailing();
                            data.setText(
                                    d
                                            + (d.isEmpty()
                                                    ? "Kit="
                                                    : d.endsWith("=") || d.endsWith(";") ? "" : ";")
                                            + n);
                        });
        Object[] fields = {
            "Layout name",
            title,
            "One section per line. Use ; between items and | between alternatives.",
            "Example    Supplies=4*Shark;?Stamina potion(4)     (? means optional)",
            new JScrollPane(data),
            "Look up an item",
            search,
            new JScrollPane(items),
            add
        };
        while (b == v.book && ok(v, "Edit layout", fields)) {
            try {
                require(data.getDocument().getLength() <= MAX_LENGTH, "Layout too long.");
                String def =
                        data.getText()
                                .strip()
                                .lines()
                                .map(String::strip)
                                .collect(Collectors.joining("/"));
                Pack draft = checked(v.c.custom(key, title.getText(), def));
                if (original != null) draft = restoreStacks(v.c, original, draft);
                v.mark();
                Pack source = copy ? original : b.collection.get(key);
                Pack p = saveEdit(v.c, b, source, draft, false);
                v.save();
                v.inspect(p);
                return;
            } catch (IllegalArgumentException ex) {
                tell(v, ex.getMessage());
            }
        }
    }

    // Editing a name, order or unrelated item must preserve hidden data in a
    // personal template. No historical stack target is used as a withdrawal goal.
    static Pack restoreStacks(Catalog c, Pack source, Pack draft) {
        List<Slot> slots = new ArrayList<>(draft.slots);
        matchesByChoice(source.slots, slots)
                .forEach(
                        (from, to) -> {
                            Slot old = source.slots.get(from), next = slots.get(to);
                            if (old.amount > 1
                                    && next.amount == 1
                                    && old.choices.stream().allMatch(id -> Restock.stack(c, id)))
                                slots.set(
                                        to,
                                        new Slot(
                                                next.section,
                                                next.choices,
                                                old.amount,
                                                next.optional));
                        });
        return checked(c.custom(draft.key, draft.title, c.serialize(slots)));
    }

    private static Pack checked(Pack draft) {
        require(
                draft.slots.stream().mapToInt(s -> s.choices.size()).sum() <= 800,
                "This layout would exceed 800 bank cells. Split it into smaller packs.");
        require(
                draft.definition.chars().noneMatch(Character::isISOControl),
                "Use plain text for item and section names.");
        return draft;
    }

    // Match repeated slots one at a time. Do not transfer locks between unrelated items.
    private static Map<Integer, Integer> matchesByChoice(List<Slot> from, List<Slot> to) {
        Map<List<Integer>, Deque<Integer>> indexes = new HashMap<>();
        Map<Integer, Integer> pairs = new HashMap<>();
        for (int i = 0; i < to.size(); i++)
            indexes.computeIfAbsent(to.get(i).choices, k -> new ArrayDeque<>()).add(i);
        for (int i = 0; i < from.size(); i++) {
            Deque<Integer> available = indexes.get(from.get(i).choices);
            if (available != null && !available.isEmpty()) pairs.put(i, available.removeFirst());
        }
        return pairs;
    }

    static Pack saveEdit(Catalog c, Book b, Pack source, Pack draft, boolean restore) {
        if (source == null) return b.save(c, draft.key, draft.title, draft.definition);
        Pref old = b.pref(source);
        Pref kept = new Pref();
        matchesByChoice(source.slots, draft.slots)
                .forEach(
                        (from, to) -> {
                            if (old.locks.containsKey(from))
                                kept.locks.put(to, old.locks.get(from));
                            if (old.fills.containsKey(from))
                                kept.fills.put(to, old.fills.get(from));
                            for (int unit = 0; unit < 28; unit++) {
                                Integer position = old.positions.get(positionKey(from, unit));
                                if (position != null)
                                    kept.positions.put(positionKey(to, unit), position);
                            }
                            if (old.ignored.contains(from)) kept.ignored.add(to);
                        });
        if (restore) {
            b.archive(source);
            Pref pref = b.change(source);
            pref.name = pref.base = pref.edit = "";
            b.index(c);
        } else b.save(c, draft.key, draft.title, draft.definition);
        Pref f = b.change(draft);
        if (!source.key.equals(draft.key)) {
            f.icon = old.icon;
            f.trips = old.trips;
            f.patches = old.patches;
            if (Farming.patches(source, old) > 0) f.farmTemplate = Farming.template(source, old);
            f.mode = old.mode;
            f.shape = old.shape;
            f.note = old.note;
            f.excluded.addAll(old.excluded);
        }
        f.locks = kept.locks;
        f.fills = kept.fills;
        f.positions = kept.positions;
        f.ignored = kept.ignored;
        return b.collection.get(draft.key);
    }

    static void importPack(LibraryPanel v) {
        Book b = v.book;
        JTextArea data = area("", 8);
        Object[] input = {
            "Paste BTP1, RuneLite Bank Tags v1, or a Bank Tag Layouts export.",
            new JScrollPane(data),
            "Imports create separate custom packs. Your existing layouts stay in place."
        };
        while (b == v.book && ok(v, "Import a layout", input)) {
            try {
                require(data.getDocument().getLength() <= MAX_LENGTH + 96, "Import too large.");
                String raw = data.getText().strip();
                if (!raw.startsWith("banktags,") && !raw.startsWith("banktaglayoutsplugin:")) {
                    editor(v, checked(v.c.importPack(nextId(), raw)), true);
                    return;
                }
                NativeTab tab = parseNative(v.c, raw);
                Pack p = tab.pack;
                StringJoiner details = new StringJoiner("\n");
                for (int i = 0; i < p.slots.size(); i++)
                    details.add(
                            "Cell "
                                    + (tab.positions.get(i) + 1)
                                    + "   "
                                    + v.c.name(p.slots.get(i).choices.get(0)));
                JTextArea summary = area(details.toString(), 8);
                summary.setEditable(false);
                summary.setCaretPosition(0);
                Object[] review = {
                    p.title
                            + " · "
                            + p.slots.size()
                            + " slots · "
                            + tab.loose
                            + " without a preset position",
                    new JScrollPane(summary),
                    tab.normalized
                            ? "Some items use matching names instead of exact variant IDs."
                            : "Icon and layout positions are included."
                };
                if (!ok(v, "Save a new custom pack?", review)) return;
                v.apply(
                        () -> {
                            b.save(v.c, p.key, p.title, p.definition);
                            Pref pref = b.change(p);
                            pref.positions.putAll(tab.positions);
                            pref.shape = Shape.Custom;
                            pref.icon = tab.icon;
                        });
                v.inspect(b.collection.get(p.key));
                return;
            } catch (IllegalArgumentException ex) {
                tell(v, "Import failed. " + ex.getMessage());
            }
        }
    }

    static final class NativeTab {
        final Pack pack;
        final int icon, loose;
        final boolean normalized;
        final Map<Integer, Integer> positions;

        NativeTab(
                Pack pack,
                int icon,
                int loose,
                boolean normalized,
                Map<Integer, Integer> positions) {
            this.pack = pack;
            this.icon = icon;
            this.loose = loose;
            this.normalized = normalized;
            this.positions = Map.copyOf(positions);
        }
    }

    private static int number(String token) {
        require(token.matches("[0-9]{1,9}"), "Expected a non-negative item ID or cell number.");
        return Integer.parseInt(token);
    }

    private static String nativeName(String title) {
        String name = clean(title, 76);
        require(!name.matches(".*[,/:].*"), "Choose a tag name without commas, / or :");
        return name;
    }

    private static int knownItem(Catalog c, int id) {
        require(id > 0 && c.names.containsKey(id), "Unknown item ID " + id + ".");
        return id;
    }

    // Bank Tag Layouts exports use id:cell pairs, followed by a named Bank Tags tab.
    private static String legacyLayout(String text) {
        String[] fields = text.split(",", -1);
        String title = nativeName(fields[0].substring("banktaglayoutsplugin:".length()));
        int cursor = 1;
        StringBuilder cells = new StringBuilder();
        Set<Integer> placed = new HashSet<>();
        while (cursor < fields.length && !fields[cursor].startsWith("banktag:")) {
            String[] pair = fields[cursor++].split(":", -1);
            require(pair.length == 2, "Expected item ID and cell number.");
            int item = number(pair[0]);
            placed.add(item);
            cells.append(',').append(number(pair[1])).append(',').append(item);
        }
        require(cursor + 1 < fields.length, "Missing tab name or icon.");
        cursor++;
        StringBuilder converted =
                new StringBuilder("banktags,1,")
                        .append(title)
                        .append(',')
                        .append(number(fields[cursor++]));
        while (cursor < fields.length) {
            String token = fields[cursor++];
            if (token.isEmpty() && cursor == fields.length) break;
            int item = number(token.startsWith("-") ? token.substring(1) : token);
            if (!placed.contains(item)) converted.append(',').append(token);
        }
        return converted.append(",layout").append(cells).toString();
    }

    // Native v1 permits tagged items ahead of the optional layout marker.
    // A negative ID there denotes variation matching, never a negative grid cell.
    static NativeTab parseNative(Catalog c, String raw) {
        require(raw != null && raw.length() <= MAX_LENGTH, "Invalid layout size.");
        if (raw.startsWith("banktaglayoutsplugin:")) raw = legacyLayout(raw);
        String[] fields = raw.strip().split(",", -1);
        require(
                fields.length >= 5 && fields[0].equals("banktags") && fields[1].equals("1"),
                "Expected a version 1 Bank Tags export.");
        String title = nativeName(fields[2]);
        int icon = knownItem(c, number(fields[3]));
        List<Integer> loose = new ArrayList<>();
        Map<Integer, Integer> placed = new TreeMap<>();
        boolean normalized = false;
        int i = 4;
        for (; i < fields.length && !fields[i].equals("layout"); i++) {
            String token = fields[i];
            if (token.startsWith("-")) {
                token = token.substring(1);
                normalized = true;
            }
            loose.add(knownItem(c, number(token)));
            require(loose.size() <= LIMIT, "Too many tagged items.");
        }
        if (i < fields.length) {
            i++;
            require((fields.length - i) % 2 == 0, "Each position needs an item ID.");
            for (; i < fields.length; i += 2) {
                int cell = number(fields[i]);
                int item = knownItem(c, number(fields[i + 1]));
                require(
                        cell < 800 && placed.putIfAbsent(cell, item) == null,
                        "Duplicate or out-of-range cell.");
            }
        }
        int count = placed.size() + loose.size();
        require(count > 0 && count <= LIMIT, "Import between 1 and " + LIMIT + " items.");
        int next = 0;
        for (int item : loose) {
            while (placed.containsKey(next)) next++;
            placed.put(next++, item);
        }
        Map<Integer, Integer> positions = new LinkedHashMap<>();
        StringJoiner list = new StringJoiner(";");
        for (Map.Entry<Integer, Integer> entry : placed.entrySet()) {
            int item = entry.getValue();
            String name = c.name(item);
            normalized |= c.id(name) != item;
            positions.put(positions.size(), entry.getKey());
            list.add(name);
        }
        Pack pack = checked(c.custom(nextId(), title, "Items=" + list));
        return new NativeTab(pack, icon, loose.size(), normalized, positions);
    }

    static Pack nativePack(Catalog c, String raw) {
        return parseNative(c, raw).pack;
    }

    static String nativeExport(Catalog c, String name, int icon, Map<Integer, Integer> grid) {
        require(
                !grid.isEmpty() && grid.size() <= LIMIT,
                "Export between 1 and " + LIMIT + " cells.");
        StringBuilder out =
                new StringBuilder("banktags,1,")
                        .append(nativeName(name))
                        .append(',')
                        .append(knownItem(c, icon))
                        .append(",layout");
        new TreeMap<>(grid)
                .forEach(
                        (pos, id) -> {
                            require(pos >= 0 && pos < 800, "Cell outside layout.");
                            out.append(',').append(pos).append(',').append(knownItem(c, id));
                        });
        return out.toString();
    }

    static void slot(LibraryPanel v, Pack p, Entry e) {
        if (e.slot >= p.slots.size()) {
            v.showPage("Global items");
            return;
        }
        Slot slot = p.slots.get(e.slot);
        Book b = v.book;
        List<Integer> ids =
                slot.choices.stream()
                        .map(id -> b.replacements.getOrDefault(id, id))
                        .distinct()
                        .filter(id -> !b.block.contains(id) && !b.pref(p).excluded.contains(id))
                        .collect(Collectors.toList());
        List<String> options = ids.stream().map(v.c::name).collect(Collectors.toList());
        options.add(0, "Use pack choices");
        int lock = b.pref(p).locks.getOrDefault(e.slot, -1);
        JComboBox<String> pin =
                combo(
                        options.toArray(new String[0]),
                        ids.contains(lock) ? v.c.name(lock) : options.get(0));
        JTextField quantity = new JTextField("" + slot.amount);
        JCheckBox optional = new JCheckBox("Optional", slot.optional);
        JCheckBox exclude =
                new JCheckBox("Exclude from entire pack", b.pref(p).excluded.contains(e.base));
        String name = v.c.name(e.item);
        boolean stack = Restock.stack(v.c, e.item);
        Plan plan = v.planner.plan(p, b, v.stock);
        int act =
                choice(
                        v,
                        name,
                        new Object[] {
                            form(
                                    "Lock choice",
                                    pin,
                                    stack ? "Reminder" : "Target quantity",
                                    stack ? new JLabel("Settings → Restock") : quantity,
                                    optional,
                                    exclude),
                            stockDetails(v.c, plan, v.stock, e)
                        },
                        "Save",
                        "Duplicate",
                        "Remove slot",
                        "Cancel");
        if (act == 3 || act < 0 || b != v.book) return;
        try {
            String amount = quantity.getText().trim();
            require(
                    act != 0 || amount.matches("[1-9][0-9]{0,8}"),
                    "Use a quantity from 1 to 999,999,999.");
            int n = act == 0 ? Integer.parseInt(amount) : slot.amount;
            List<Slot> slots = new ArrayList<>(p.slots);
            if (act == 1) slots.add(e.slot, slot);
            if (act == 2) slots.remove(e.slot);
            if (act == 0)
                slots.set(e.slot, new Slot(slot.section, slot.choices, n, optional.isSelected()));
            require(!slots.isEmpty(), "Keep at least one item in a layout.");
            String edit = v.c.serialize(slots);
            checked(v.c.custom(p.key, p.title, edit));
            v.apply(
                    () -> {
                        if (!edit.equals(p.definition)) {
                            Pref old = b.pref(p);
                            Map<Integer, Integer> locks = new HashMap<>(old.locks),
                                    fills = new HashMap<>(old.fills),
                                    positions = new HashMap<>(old.positions);
                            Set<Integer> ignored = new HashSet<>(old.ignored);
                            b.save(v.c, p.key, p.title, edit);
                            remap(locks, b.change(p).locks, act, e.slot);
                            remap(fills, b.change(p).fills, act, e.slot);
                            remap(positions, b.change(p).positions, act, e.slot);
                            for (int i : ignored)
                                if (act != 2 || i != e.slot)
                                    b.change(p).ignored.add(remapIndex(i, act, e.slot));
                        }
                        Pref f = b.change(p);
                        if (act == 0) {
                            if (pin.getSelectedIndex() <= 0
                                    || exclude.isSelected()
                                            && ids.get(pin.getSelectedIndex() - 1) == e.base)
                                f.locks.remove(e.slot);
                            else f.locks.put(e.slot, ids.get(pin.getSelectedIndex() - 1));
                            if (exclude.isSelected()) f.excluded.add(e.base);
                            else f.excluded.remove(e.base);
                        }
                    });
        } catch (IllegalArgumentException ex) {
            tell(v, "Could not change this slot. " + ex.getMessage());
        }
    }

    private static void remap(
            Map<Integer, Integer> before, Map<Integer, Integer> after, int action, int at) {
        before.forEach(
                (i, v) -> {
                    int slot = i % 1024;
                    if (action != 2 || slot != at)
                        after.put(positionKey(remapIndex(slot, action, at), i / 1024), v);
                });
    }

    private static int remapIndex(int i, int action, int at) {
        return i >= at ? i + (action == 1 ? 1 : action == 2 ? -1 : 0) : i;
    }

    static String gearSummary(LibraryPanel v, int id) {
        int actual = id;
        if (v.stock.owned(id) == 0)
            for (int variant : v.c.variants.getOrDefault(id, List.of()))
                if (v.stock.owned(variant) > 0) {
                    actual = variant;
                    break;
                }
        if (Restock.stack(v.c, actual)) return v.c.name(actual);
        String stats = v.stock.stats.get(actual);
        return v.c.name(actual)
                + "   ·   "
                + v.stock.bank(actual)
                + " in bank, "
                + v.stock.carried(actual)
                + " carried"
                + (stats == null ? "" : "\n" + stats);
    }

    // Preserve personal ordering, quantities, duplicates and deletions. For a
    // changed choice list keep the old slot and present the new one for review.
    static Pack merge(Catalog c, Pack mine, Pack previous, Pack latest) {
        List<Slot> result = new ArrayList<>(mine.slots);
        Map<Integer, Integer> oldToMine = matchesByChoice(previous.slots, mine.slots);
        Map<Integer, Integer> oldToLatest = matchesByChoice(previous.slots, latest.slots);
        Set<Integer> existing = new HashSet<>(oldToLatest.values());
        existing.addAll(matchesByChoice(latest.slots, mine.slots).keySet());
        oldToMine.forEach(
                (old, local) -> {
                    if (!oldToLatest.containsKey(old)) return;
                    Slot before = previous.slots.get(old),
                            personal = mine.slots.get(local),
                            updated = latest.slots.get(oldToLatest.get(old));
                    result.set(
                            local,
                            new Slot(
                                    personal.section.equals(before.section)
                                            ? updated.section
                                            : personal.section,
                                    personal.choices,
                                    personal.amount == before.amount
                                            ? updated.amount
                                            : personal.amount,
                                    personal.optional == before.optional
                                            ? updated.optional
                                            : personal.optional));
                });
        for (int i = 0; i < latest.slots.size(); i++)
            if (!existing.contains(i)) result.add(latest.slots.get(i));
        return checked(c.custom(mine.key, mine.title, c.serialize(result)));
    }

    static void compare(LibraryPanel v, Pack p) {
        Book b = v.book;
        Pack original = v.c.all.get(p.key);
        if (original == null) return;
        JTextArea old = area(v.c.displayDefinition(p).replace("/", "\n"), 7),
                current = area(v.c.displayDefinition(original).replace("/", "\n"), 7);
        old.setEditable(false);
        current.setEditable(false);
        int a =
                choice(
                        v,
                        "Review changes",
                        new Object[] {
                            "Your version",
                            new JScrollPane(old),
                            "Current catalog",
                            new JScrollPane(current),
                            "Merge keeps personal slots and adds new choices for review.",
                            "Check any replaced items before saving. Both versions may appear."
                        },
                        "Keep mine",
                        "Edit merge",
                        "Restore catalog",
                        "Cancel");
        if (a == 0) v.apply(() -> b.change(p).base = original.definition);
        if (a == 1) {
            try {
                Pack previous = v.c.custom(p.key, p.title, b.pref(p).base);
                editor(v, merge(v.c, p, previous, original), false);
            } catch (IllegalArgumentException ex) {
                tell(v, "Could not merge safely. Your version is unchanged. " + ex.getMessage());
            }
        }
        if (a == 2
                && ok(
                        v,
                        "Restore catalog layout?",
                        "Replace the edited layout and title? Notes, folder and matching slot"
                                + " settings will be kept."))
            v.apply(() -> saveEdit(v.c, b, p, original, true));
    }

    static DefaultTableModel observations(LibraryPanel v) {
        Set<Integer> used = new HashSet<>();
        Set<Integer> quest = new HashSet<>();
        for (Pack p : v.book.collection.values()) {
            if (v.book.active(p))
                for (Entry e : v.planner.plan(p, v.book, v.stock).rows) used.add(e.item);
            if (p.category.equals("Quests")) for (Slot s : p.slots) quest.addAll(s.choices);
        }
        DefaultTableModel model =
                new DefaultTableModel(new String[] {"Item", "Bank", "Review suggestion"}, 0) {
                    @Override
                    public boolean isCellEditable(int r, int col) {
                        return false;
                    }

                    @Override
                    public Class<?> getColumnClass(int i) {
                        return i == 1 ? Integer.class : String.class;
                    }
                };
        v.stock.bank.forEach(
                (id, count) -> {
                    String item = v.c.name(id);
                    String n = item.toLowerCase(Locale.ROOT);
                    if (v.stock.untagged.contains(id))
                        model.addRow(
                                new Object[] {
                                    item,
                                    Restock.stack(v.c, id) ? null : count,
                                    "Untagged · find a pack for this item"
                                });
                    if (Restock.stack(v.c, id)) {
                        if (!used.contains(id))
                            model.addRow(
                                    new Object[] {item, null, "Outside current pack selections"});
                        return;
                    }
                    if (!used.contains(id))
                        model.addRow(new Object[] {item, count, "Outside current pack selections"});
                    if (n.matches(
                            ".*(potion|brew|restore|super"
                                    + " combat|antidote.*|antifire.*|stamina.*)\\([1-3]\\)"))
                        model.addRow(new Object[] {item, count, "Part dose · consider decanting"});
                    if (n.matches(".*(amulet|necklace|pendant|ring of|bracelet).*\\([1-3]\\)"))
                        model.addRow(new Object[] {item, count, "Low charges · use these first"});
                    if (count > 1
                            && v.stock.equipment.containsKey(id)
                            && v.stock.equipment.get(id) != 13)
                        model.addRow(
                                new Object[] {
                                    item, count, "Multiple equipment copies · check spares"
                                });
                    if (n.contains("seed") || n.contains("sapling") || n.contains("compost"))
                        model.addRow(
                                new Object[] {
                                    item, count, "Check seed vault or tool leprechaun eligibility"
                                });
                    if (n.matches(".*(robe|graceful|cape|outfit|mask).*"))
                        model.addRow(new Object[] {item, count, "Check costume room eligibility"});
                    if (quest.contains(id))
                        model.addRow(
                                new Object[] {
                                    item, count, "Quest pack item · check future uses on the Wiki"
                                });
                });
        for (int id : v.stock.empty)
            model.addRow(
                    new Object[] {
                        v.c.name(id),
                        Restock.stack(v.c, id) ? null : 0,
                        "Empty placeholder · check if reserved"
                    });
        return model;
    }
}
