package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure planning and positioning. Never withdraws, equips or changes an item. */
final class Planner {
    static final class Stock {
        final Map<Integer, Integer> bank = new LinkedHashMap<>(),
                bag = new HashMap<>(),
                worn = new HashMap<>();
        final Map<Integer, Integer> equipment = new HashMap<>();
        final Map<String, Integer> levels = new HashMap<>();
        final Set<Integer> twoHanded = new HashSet<>(), members = new HashSet<>();
        final Map<Integer, Long> prices = new HashMap<>();
        final Map<Integer, String> stats = new HashMap<>();
        final Set<Integer> empty = new HashSet<>();
        boolean known, open;

        int bank(int id) {
            return bank.getOrDefault(id, 0);
        }

        long carried(int id) {
            return (long) bag.getOrDefault(id, 0) + worn.getOrDefault(id, 0);
        }

        long owned(int id) {
            return bank(id) + carried(id);
        }
    }

    static final class Entry {
        final int slot, item, base, pos, target, need, upgrade;
        final long owned;
        final boolean optional, display, usable;
        final String section;

        Entry(
                int slot,
                int item,
                int base,
                int pos,
                int target,
                long owned,
                int need,
                int upgrade,
                boolean optional,
                boolean display,
                boolean usable,
                String section) {
            this.slot = slot;
            this.item = item;
            this.base = base;
            this.pos = pos;
            this.target = target;
            this.need = need;
            this.owned = owned;
            this.optional = optional;
            this.display = display;
            this.upgrade = upgrade;
            this.usable = usable;
            this.section = section;
        }
    }

    static final class Plan {
        final List<Entry> rows = new ArrayList<>();
        final Map<Integer, Integer> grid = new TreeMap<>();
        int ready, required, found, upgrades;
        long price;
        boolean incompletePrice, eligibleOnly;

        int[] layout(boolean goals, Stock stock) {
            int last = rows.stream().mapToInt(e -> e.pos).max().orElse(-1);
            int[] cells = new int[last + 1];
            Arrays.fill(cells, -1);
            for (Entry e : rows)
                if (e.pos >= 0 && (!eligibleOnly || e.usable) && (goals || stock.bank(e.item) > 0))
                    cells[e.pos] = e.item;
            return cells;
        }

        String summary() {
            return required == 0
                    ? found + "/" + rows.size() + " held"
                    : ready + "/" + required + " ready";
        }
    }

    private final Catalog c;
    private final Map<Integer, List<Integer>> families = new HashMap<>();
    private static final Pattern CHARGES = Pattern.compile("^(.*?)( ?\\()([1-9])\\)$");
    private static final int[] WORN = {1, 8, 9, 16, 17, 18, -1, 25, -1, 32, 33, -1, 34, 10};

    Planner(Catalog c) {
        this.c = c;
        for (Map.Entry<String, Integer> key : c.primary.entrySet()) {
            String name = c.name(key.getValue());
            Matcher m = CHARGES.matcher(name);
            if (!m.matches()
                    || !name.toLowerCase(Locale.ROOT)
                            .matches(
                                    ".*(pendant|ring of |amulet of"
                                            + " |necklace|bracelet|talisman|games necklace|skills"
                                            + " necklace).*")) continue;
            List<Integer> family = new ArrayList<>();
            for (int n = 1; n <= 9; n++) {
                Integer v = c.primary.get(normalize(m.group(1) + "(" + n + ")"));
                if (v != null) family.add(v);
            }
            if (family.size() > 1) families.put(key.getValue(), family);
        }
    }

    private int preferred(int key, Book b, Stock s, boolean exactCharge) {
        List<Integer> family = exactCharge ? null : families.get(key);
        if (family != null) {
            for (int i = 0; i < family.size(); i++) {
                int n = family.get(b.lowCharges ? i : family.size() - 1 - i);
                if (s.bank(n) > 0 && !b.block.contains(n)) return n;
            }
        }
        List<Integer> variants = c.variants.get(key);
        if (variants != null) {
            for (int v : variants) if (s.bank(v) > 0 && !b.block.contains(v)) return v;
            for (int v : variants) if (s.carried(v) > 0 && !b.block.contains(v)) return v;
        }
        if (family != null)
            for (int n : family) if (s.carried(n) > 0 && !b.block.contains(n)) return n;
        return key;
    }

    boolean allowed(int item, Stock s, Book b) {
        if (b.account == Account.Free && s.members.contains(item)) return false;
        if (!b.levelCheck) return true;
        Map<String, Integer> rules = c.requirements.get(item);
        if (rules == null) return true;
        for (Map.Entry<String, Integer> rule : rules.entrySet()) {
            String skill = rule.getKey();
            int min = rule.getValue();
            if (skill.equals("Defence") && min > 1 && b.account == Account.Pure) return false;
            if (b.account == Account.Skiller
                    && !Set.of("Slayer", "Hunter", "Agility").contains(skill)
                    && min > (skill.equals("Hitpoints") ? 10 : 1)) return false;
            if (s.levels.getOrDefault(skill, 99) < min) return false;
        }
        return true;
    }

    private static int free(Set<Integer> occupied, int start) {
        while (start < 800 && occupied.contains(start)) start++;
        if (start >= 800) {
            start = 0;
            while (occupied.contains(start) && start < 800) start++;
        }
        return start < 800 ? start : -1;
    }

    private static int position(
            Shape shape, int n, int gear, int inv, int slot, boolean isGear, int next) {
        if (shape == Shape.Combined || shape == Shape.Equipment) {
            if (isGear) {
                if (slot >= 0 && slot < WORN.length && WORN[slot] >= 0) return WORN[slot];
                return (gear % 3) + (gear / 3) * 8;
            }
            if (shape == Shape.Combined && inv < 28) return 4 + inv % 4 + 8 * (inv / 4);
            return 56 + inv - (shape == Shape.Combined ? 28 : 0);
        }
        if (shape == Shape.Inventory) return n % 4 + 8 * (n / 4);
        if (shape == Shape.Zigzag) return (n / 16) * 16 + ((n % 16) / 2) + (n % 2) * 8;
        return next;
    }

    Plan plan(Pack p, Book b, Stock s) {
        Pref f = b.pref(p);
        Mode mode = b.mode(p);
        Shape shape = b.shape(p);
        Plan out = new Plan();
        out.eligibleOnly = mode == Mode.Best || mode == Mode.Personal;
        boolean strict = mode == Mode.Banked || mode == Mode.Best || mode == Mode.Personal;
        boolean fixed = b.fixed && shape != Shape.Compact;
        int next = 0, n = 0, gear = 0, inv = 0;
        String section = "";
        boolean twoHanded = false;
        int extra = 56;
        Set<Integer> occupied = new HashSet<>();
        Map<Integer, Long> used = new HashMap<>();
        List<Slot> rows = new ArrayList<>(p.slots);
        for (int id : b.always)
            if (c.names.containsKey(id) && p.slots.stream().noneMatch(o -> o.choices.contains(id)))
                rows.add(new Slot("Pinned", List.of(id), 1, true));
        for (int i = 0; i < rows.size(); i++) {
            Slot row = rows.get(i);
            boolean isGear = row.gear();
            boolean best = mode == Mode.Best || mode == Mode.Personal;
            Integer lock = f.locks.get(i);
            List<Integer> choices = new ArrayList<>();
            for (int original : row.choices) {
                int id = b.replacements.getOrDefault(original, original);
                if (!f.excluded.contains(id) && !b.block.contains(id) && !choices.contains(id))
                    choices.add(id);
            }
            if (choices.isEmpty()) continue;
            if (!choices.contains(lock)) lock = null;
            int candidate = choices.get(0);
            boolean matched = false;
            Map<Integer, Integer> resolved = new LinkedHashMap<>();
            for (int item : choices) {
                List<Integer> family = families.get(item);
                boolean exact =
                        lock != null
                                || (!best
                                        && family != null
                                        && choices.stream()
                                                .anyMatch(v -> v != item && family.contains(v)));
                int real = preferred(item, b, s, exact);
                if (f.excluded.contains(real)) real = item;
                resolved.put(item, real);
                long have = s.owned(real) - used.getOrDefault(real, 0L);
                if (have > 0
                        && (!isGear || allowed(real, s, b))
                        && (!matched
                                || have >= row.amount
                                        && s.owned(resolved.get(candidate))
                                                        - used.getOrDefault(
                                                                resolved.get(candidate), 0L)
                                                < row.amount)) {
                    candidate = item;
                    matched = true;
                }
            }
            int selected = lock != null ? lock : f.fills.getOrDefault(i, candidate);
            if (!choices.contains(selected)) selected = candidate;
            int upgrade =
                    best
                                    && matched
                                    && isGear
                                    && lock == null
                                    && !f.ignored.contains(i)
                                    && choices.indexOf(candidate) < choices.indexOf(selected)
                            ? candidate
                            : -1;
            List<Integer> displayed = best || lock != null ? List.of(selected) : choices;
            boolean counted = false;
            Set<Integer> seen = new HashSet<>();
            if (shape == Shape.Categorized && !row.section.equals(section))
                next = ((next + 7) / 8) * 8;
            section = row.section;
            for (int choice : displayed) {
                int item = resolved.get(choice);
                if (!seen.add(item)) continue;
                boolean show =
                        mode == Mode.Complete || (strict ? s.bank(item) > 0 : s.owned(item) > 0);
                int equip = s.equipment.getOrDefault(item, -1);
                if (isGear && best && twoHanded && equip == 5) continue;
                boolean acceptable = !isGear || allowed(item, s, b);
                if (best && !acceptable) show = false;
                if (isGear && best && acceptable && s.twoHanded.contains(item) && s.owned(item) > 0)
                    twoHanded = true;
                boolean primary = !counted && (best || lock != null || choice == candidate);
                boolean optional = row.store() || row.optional || !primary;
                if (primary) counted = true;
                long previous = used.getOrDefault(item, 0L);
                int target = row.amount;
                long have = Math.max(0L, s.owned(item) - previous);
                int need = (int) Math.max(0, target - Math.max(0L, s.carried(item) - previous));
                if (!optional) {
                    used.put(item, previous + target);
                    out.required++;
                    if (acceptable && have >= target) out.ready++;
                    long price = s.prices.getOrDefault(item, 0L);
                    if (price == 0) out.incompletePrice = true;
                    if (price > (Long.MAX_VALUE - out.price) / target) out.incompletePrice = true;
                    else out.price += price * target;
                }
                if (have > 0) out.found++;
                if (upgrade > 0) out.upgrades++;
                int pos = -1;
                if (fixed || show) {
                    boolean separated = shape == Shape.Combined || shape == Shape.Equipment;
                    boolean sideChoice = separated && isGear && !primary;
                    int desired =
                            sideChoice ? extra : position(shape, n, gear, inv, equip, isGear, next);
                    if (isGear && separated && occupied.contains(desired)) desired = extra;
                    if (isGear && separated && desired >= 56) extra = desired + 1;
                    if (shape == Shape.Custom
                            && displayed.size() == 1
                            && f.positions.containsKey(i)) desired = f.positions.get(i);
                    pos = free(occupied, desired);
                    if (pos >= 0) {
                        occupied.add(pos);
                        if (show) out.grid.put(pos, item);
                        next = pos + 1;
                    }
                    if (isGear) {
                        if (!sideChoice) gear++;
                    } else inv++;
                    n++;
                }
                out.rows.add(
                        new Entry(
                                i,
                                item,
                                choice,
                                pos,
                                target,
                                have,
                                need,
                                upgrade,
                                optional,
                                show,
                                acceptable,
                                section));
            }
        }
        return out;
    }

    // Called exclusively on the Swing thread. Establish a baseline once, before suggesting changes.
    void baseline(Pack p, Book b, Stock s) {
        if (!s.known || (b.mode(p) != Mode.Best && b.mode(p) != Mode.Personal)) return;
        for (Entry e : plan(p, b, s).rows)
            if (e.slot < p.slots.size() && p.slots.get(e.slot).gear() && e.owned > 0 && e.usable)
                b.change(p).fills.putIfAbsent(e.slot, e.base);
    }
}
