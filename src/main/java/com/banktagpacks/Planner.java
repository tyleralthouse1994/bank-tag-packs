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
        final Map<Integer, Integer> container = new HashMap<>(), equipment = new HashMap<>();
        final Map<String, Integer> levels = new HashMap<>();
        final Set<Integer> twoHanded = new HashSet<>(), members = new HashSet<>();
        final Map<Integer, Long> prices = new HashMap<>();
        final Map<Integer, String> stats = new HashMap<>();
        final Set<Integer> untagged = new HashSet<>();
        final Set<Integer> empty = new HashSet<>();
        final Set<String> tabs = new HashSet<>();
        final Set<net.runelite.api.Quest> unfinished = new HashSet<>(), completed = new HashSet<>();
        String activeTag;
        boolean known, open;

        int bank(int id) {
            return bank.getOrDefault(id, 0);
        }

        long carried(int id) {
            return (long) bag.getOrDefault(id, 0)
                    + worn.getOrDefault(id, 0)
                    + container.getOrDefault(id, 0);
        }

        long owned(int id) {
            return bank(id) + carried(id);
        }
    }

    static final class Entry {
        final int slot, item, base, target, need, upgrade;
        int pos = -1;
        final long owned;
        final boolean optional, display, usable, primary;
        final String section;

        Entry(
                int slot,
                int item,
                int base,
                boolean primary,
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
            this.primary = primary;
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

    static String stockDetails(Catalog c, Plan plan, Stock s, Entry e) {
        if (Restock.stack(c, e.item)) return Restock.stackStatus(c, e.item, plan, s);
        if (!s.known) return "Open bank to check";
        // Exclude stock already allocated to an earlier slot. 'need' is the goal
        // after carried items, including any units not available for withdrawal.
        long missing = Math.max(0L, e.target - e.owned);
        return s.bank(e.item)
                + " banked · "
                + s.carried(e.item)
                + " carried · "
                + (e.need - missing)
                + " to take"
                + (missing > 0 ? " · " + missing + " short" : "");
    }

    // One checklist row can supply several physical cells without multiplying its target.
    static final class Cell {
        final Entry entry;
        final int unit;
        final int threshold;
        final boolean visible;

        Cell(Entry entry, int unit, int threshold, boolean visible) {
            this.entry = entry;
            this.unit = unit;
            this.threshold = threshold;
            this.visible = visible;
        }

        int key() {
            return positionKey(entry.slot, unit);
        }
    }

    // Legacy single-position keys remain valid as unit zero.
    static int positionKey(int slot, int unit) {
        return unit * 1024 + slot;
    }

    static final class Plan {
        final Map<Integer, Integer> reserves = new HashMap<>();

        int bank(Stock stock, int id) {
            return Math.max(0, stock.bank(id) - reserves.getOrDefault(id, 0));
        }

        final List<Entry> rows = new ArrayList<>();
        final Map<Integer, Integer> grid = new TreeMap<>();
        final NavigableMap<Integer, Cell> cells = new TreeMap<>();
        int ready, required, found, upgrades, inventory;
        int trips, runeReminder, ammoReminder;
        final Map<Integer, Integer> wornUpgrades = new LinkedHashMap<>();
        boolean truncated;

        boolean fits() {
            return inventory <= 28 && !truncated;
        }

        boolean ready() {
            return required > 0 && required == ready && fits();
        }

        long price;
        boolean incompletePrice, eligibleOnly;

        int[] layout(boolean goals, Stock stock) {
            int last = cells.isEmpty() ? -1 : cells.lastKey();
            int[] cells = new int[last + 1];
            Arrays.fill(cells, -1);
            this.cells.forEach(
                    (position, cell) -> {
                        Entry e = cell.entry;
                        if ((!eligibleOnly || e.usable)
                                && (goals || bank(stock, e.item) >= cell.threshold))
                            cells[position] = e.item;
                    });
            return cells;
        }

        String summary() {
            if (inventory > 28) return inventory + "/28 slots · over";
            if (truncated) return "Layout too large";
            return required == 0
                    ? found + "/" + rows.size() + " held"
                    : ready + "/" + required + " ready";
        }
    }

    private final Catalog c;
    private final Map<Integer, List<Integer>> families = new HashMap<>();
    private static final Pattern CHARGES = Pattern.compile("^(.*?)( ?\\()([1-9])\\)$");
    private static final int[] UNKNOWN_GEAR = {16, 1, 8, 9, 17, 18, 25, 32, 33, 34};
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
                return gear < UNKNOWN_GEAR.length ? UNKNOWN_GEAR[gear] : 56 + gear;
            }
            if (shape == Shape.Combined && inv < 28) return 4 + inv % 4 + 8 * (inv / 4);
            return 56 + inv - (shape == Shape.Combined ? 28 : 0);
        }
        if (shape == Shape.Inventory) return n % 4 + 8 * (n / 4);
        if (shape == Shape.Zigzag) return (n / 16) * 16 + ((n % 16) / 2) + (n % 2) * 8;
        return next;
    }

    Plan plan(Pack p, Book b, Stock s) {
        return plan(p, b, s, -1);
    }

    private Plan plan(Pack p, Book b, Stock s, int spare) {
        Pref f = b.pref(p);
        Mode mode = b.mode(p);
        Shape shape = b.shape(p);
        Plan out = new Plan();
        out.eligibleOnly = mode == Mode.Best || mode == Mode.Personal;
        boolean strict = mode == Mode.Banked || mode == Mode.Best || mode == Mode.Personal;
        boolean twoHanded = false;
        boolean fallbackCape = false;
        out.trips = Math.max(1, Math.min(999, f.trips));
        out.runeReminder = b.runeReminder;
        out.ammoReminder = b.ammoReminder;
        Map<Integer, Long> used = new HashMap<>();
        List<Slot> rows = SupplyPolicy.rows(c, p, b, s);
        for (int id : b.always)
            if (c.names.containsKey(id) && p.slots.stream().noneMatch(o -> o.choices.contains(id)))
                rows.add(new Slot("Pinned", List.of(id), 1, true));
        for (int i = 0; i < rows.size(); i++) {
            Slot row = rows.get(i);
            boolean isGear = row.gear();
            boolean equipment = row.equipment();
            boolean best = mode == Mode.Best || mode == Mode.Personal;
            Integer lock = f.locks.get(i);
            List<Integer> choices = new ArrayList<>();
            for (int original : row.choices) {
                int id =
                        lock != null && lock == original
                                ? original
                                : b.replacements.getOrDefault(original, original);
                if (!f.excluded.contains(id) && !b.block.contains(id) && !choices.contains(id))
                    choices.add(id);
            }
            if (choices.isEmpty()) continue;
            if (!choices.contains(lock)) lock = null;
            if (lock == null && !equipment && !row.store() && !b.supplies.isEmpty())
                Discovery.prioritize(c, b.supplies, choices);
            if (lock == null && isGear && "Prefer worn".equals(b.supplies.get(SupplyPolicy.WORN)))
                choices.sort(Comparator.comparingInt(id -> s.worn.containsKey(id) ? 0 : 1));
            int candidate = choices.get(0);
            boolean matched = false, full = false;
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
                if (lock == null && !row.store() && !equipment && !b.supplies.isEmpty())
                    real = SupplyPolicy.dose(c, b, f, s, real, row.amount);
                if (!row.store() && !equipment && !b.reserves.isEmpty()) {
                    int minimum = SupplyPolicy.reserved(c, b, real);
                    if (minimum > 0) out.reserves.put(real, minimum);
                }
                resolved.put(item, real);
                long have = s.carried(real) + out.bank(s, real) - used.getOrDefault(real, 0L);
                int amount =
                        Restock.stack(c, real)
                                ? 1
                                : Farming.target(c, p, f, row, real) - (i == spare ? 1 : 0);
                if (have > 0
                        && (!equipment || allowed(real, s, b))
                        && (!matched || !full && have >= amount)) {
                    candidate = item;
                    full = have >= amount;
                    matched = true;
                }
            }
            int selected = lock != null ? lock : f.fills.getOrDefault(i, candidate);
            if (!choices.contains(selected)
                    || lock == null
                            && matched
                            && equipment
                            && !allowed(resolved.get(selected), s, b)) selected = candidate;
            if (isGear
                    && lock == null
                    && matched
                    && s.known
                    && !f.ignored.contains(i)
                    && !Restock.stack(c, resolved.get(candidate))) {
                // Compare with worn gear even on the first visit, before a saved
                // baseline exists. Never change the player's outfit or saved lock.
                for (int j = choices.indexOf(candidate) + 1; j < choices.size(); j++) {
                    int worn = resolved.get(choices.get(j));
                    int better = resolved.get(candidate);
                    if (worn != better && s.worn.containsKey(worn) && s.bank(better) > 0) {
                        out.wornUpgrades.put(worn, better);
                        break;
                    }
                }
            }
            boolean tracked =
                    equipment
                            && b.enabled.contains(p.key)
                            && (mode == Mode.Banked || mode == Mode.Owned)
                            && f.fills.containsKey(i);
            if (tracked && s.owned(resolved.get(selected)) == 0) selected = candidate;
            int upgrade =
                    (best || tracked)
                                    && matched
                                    && equipment
                                    && lock == null
                                    && !f.ignored.contains(i)
                                    && choices.indexOf(candidate) < choices.indexOf(selected)
                            ? candidate
                            : -1;
            List<Integer> displayed = best || lock != null ? List.of(selected) : choices;
            boolean counted = false;
            Set<Integer> seen = new HashSet<>();
            for (int choice : displayed) {
                int item = resolved.get(choice);
                if (!seen.add(item)) continue;
                boolean show =
                        mode == Mode.Complete
                                || (strict
                                        ? out.bank(s, item) > 0
                                        : out.bank(s, item) + s.carried(item) > 0);
                int equip = s.equipment.getOrDefault(item, -1);
                if (isGear && best && twoHanded && equip == 5) continue;
                boolean acceptable = !equipment || allowed(item, s, b);
                if (best && !acceptable) show = false;
                if (isGear && best && acceptable && s.twoHanded.contains(item) && s.owned(item) > 0)
                    twoHanded = true;
                boolean primary =
                        !counted
                                && (best
                                        || lock != null
                                        || item == resolved.get(tracked ? selected : candidate));
                boolean optional = row.store() || row.optional || !primary;
                if (primary) counted = true;
                long previous = used.getOrDefault(item, 0L);
                if (primary
                        && isGear
                        && c.name(row.choices.get(0)).contains("quiver")
                        && !c.name(item).contains("quiver")) {
                    fallbackCape = true;
                }
                int target = Farming.target(c, p, f, row, item) - (i == spare ? 1 : 0);
                int required = Restock.stack(c, item) ? 1 : target;
                long have = Math.max(0L, out.bank(s, item) + s.carried(item) - previous);
                int need = (int) Math.max(0, target - Math.max(0L, s.carried(item) - previous));
                if (!optional) {
                    used.put(item, previous + required);
                    out.required++;
                    if (acceptable && have >= required) out.ready++;
                    long price = s.prices.getOrDefault(item, 0L);
                    if (price == 0) out.incompletePrice = true;
                    if (price > (Long.MAX_VALUE - out.price) / target) out.incompletePrice = true;
                    else out.price += price * target;
                }
                if (have > 0) out.found++;
                if (upgrade > 0 && primary) out.upgrades++;
                out.rows.add(
                        new Entry(
                                i,
                                item,
                                choice,
                                primary,
                                target,
                                have,
                                need,
                                primary ? upgrade : -1,
                                optional,
                                show,
                                acceptable,
                                row.section));
            }
        }
        project(out, shape, mode, b.fixed && shape != Shape.Compact, f, s);
        if (fallbackCape && spare < 0 && out.inventory == 29) {
            int food = makeRoomForAmmo(p, out);
            if (food >= 0) return plan(p, b, s, food);
        }
        return out;
    }

    // Apply the quiver fallback to a full layout, including copies. Do not
    // reduce a personal food target when the extra ammo already has room.
    private int makeRoomForAmmo(Pack p, Plan plan) {
        int stacks = 0, food = -1;
        for (Entry e : plan.rows) {
            if (!e.primary || e.slot >= p.slots.size()) continue;
            Slot slot = p.slots.get(e.slot);
            if (slot.store()) continue;
            if (ammo(c.name(e.item).toLowerCase(Locale.ROOT))) stacks++;
            String name = c.name(slot.choices.get(0)).toLowerCase(Locale.ROOT);
            if (slot.amount > 1
                    && (name.equals("manta ray")
                            || name.equals("anglerfish")
                            || name.equals("saradomin brew(4)"))) food = e.slot;
        }
        return stacks >= 2 ? food : -1;
    }

    private void project(Plan out, Shape shape, Mode mode, boolean fixed, Pref pref, Stock stock) {
        boolean combined = shape == Shape.Combined;
        boolean rack = combined || shape == Shape.Equipment;
        boolean inventoryView = combined || shape == Shape.Inventory || shape == Shape.Custom;
        int pouchCapacity = 0;
        boolean explicitPouch = false;
        boolean combat = combined;
        boolean ammoWorn = false, quiver = false;
        // Match core Bank Tags coordinates, including the separate quiver and rune pouch spaces.
        for (Entry e : out.rows) {
            if (!e.primary
                    || e.section.equalsIgnoreCase("Store")
                    || e.section.equalsIgnoreCase("Loot")) continue;
            String name = c.name(e.item).toLowerCase(Locale.ROOT);
            if (e.section.equalsIgnoreCase("Pouch")) explicitPouch = true;
            if (name.equals("divine rune pouch") || name.equals("divine rune pouch (l)"))
                pouchCapacity = 4;
            else if (name.equals("rune pouch") || name.equals("rune pouch (l)"))
                pouchCapacity = Math.max(pouchCapacity, 3);
            if (e.section.equalsIgnoreCase("Gear")) {
                combat = true;
                if (name.contains("quiver")) quiver = true;
                if (stock.equipment.getOrDefault(e.item, -1) == 13 || ammo(name)) ammoWorn = true;
            }
        }
        Map<Integer, Integer> allocated = new HashMap<>();
        int next = 0, n = 0, gear = 0, inv = 0, runes = 0, extra = 56;
        boolean extraAmmo = false;
        String lastSection = "";
        Set<Integer> occupied = out.cells.navigableKeySet();
        int remainingRows = out.rows.size();
        for (Entry e : out.rows) {
            remainingRows--;
            boolean worn = e.section.equalsIgnoreCase("Gear");
            boolean storage =
                    e.section.equalsIgnoreCase("Store") || e.section.equalsIgnoreCase("Loot");
            boolean side = rack && (!e.primary || storage);
            String name = c.name(e.item).toLowerCase(Locale.ROOT);
            boolean inPouch =
                    combat
                            && e.primary
                            && !storage
                            && !worn
                            && runes < pouchCapacity
                            && (!explicitPouch || e.section.equalsIgnoreCase("Pouch"))
                            && name.endsWith(" rune");
            int equip = stock.equipment.getOrDefault(e.item, -1);
            int reserved = -1;
            if (inPouch) {
                if (rack) reserved = 40 + runes;
                runes++;
            }
            if (combat && e.primary && !storage && ammo(name)) {
                if (worn || !ammoWorn) {
                    if (rack) reserved = 10;
                    ammoWorn = true;
                    worn = true;
                } else if (quiver && !extraAmmo) {
                    if (rack) reserved = 2;
                    extraAmmo = true;
                    worn = true;
                }
            }
            // Capacity always counts the full primary trip. Compact views may
            // omit missing items, and a saved drag order may change the shape.
            boolean individual =
                    Restock.perSlot(c, e.item)
                            || name.equals("rope")
                            || name.equals("bucket")
                            || name.equals("bucket of water")
                            || name.equals("logs");
            if ((combat || shape == Shape.Inventory) && e.primary && !worn && !storage && !inPouch)
                out.inventory =
                        (int)
                                Math.min(
                                        Integer.MAX_VALUE,
                                        (long) out.inventory + (individual ? e.target : 1));
            if (!fixed && !e.display) continue;
            if (shape == Shape.Categorized && !lastSection.equals(e.section))
                next = ((next + 7) / 8) * 8;
            lastSection = e.section;
            int count = 1;
            boolean perUnit =
                    inventoryView && e.primary && !worn && !storage && !inPouch && individual;
            if (perUnit && e.target > 1) {
                count =
                        Math.min(
                                28,
                                Math.min(
                                        e.target,
                                        Math.max(1, 800 - out.cells.size() - remainingRows)));
                if (count < e.target) out.truncated = true;
            }
            long available =
                    out.bank(stock, e.item) + (mode == Mode.Owned ? stock.carried(e.item) : 0);
            for (int unit = 0; unit < count; unit++) {
                int threshold = perUnit ? allocated.merge(e.item, 1, Integer::sum) : 1;
                boolean visible = e.display && (mode == Mode.Complete || threshold <= available);
                if (!fixed && !visible) continue;
                int desired;
                if (shape == Shape.Custom
                        && e.primary
                        && pref.positions.containsKey(positionKey(e.slot, unit))) {
                    desired = pref.positions.get(positionKey(e.slot, unit));
                    if (desired < 0 || desired >= 800) desired = next;
                } else if (side || (combined && !worn && !inPouch && inv >= 28)) desired = extra;
                else if (reserved >= 0) desired = reserved;
                else desired = position(shape, n, gear, inv, equip, worn, next);
                if (rack && worn && occupied.contains(desired)) desired = extra;
                int pos = free(occupied, desired);
                if (pos < 0) {
                    out.truncated = true;
                    break;
                }
                if (e.pos < 0) e.pos = pos;
                out.cells.put(pos, new Cell(e, unit, threshold, visible));
                if (visible) out.grid.put(pos, e.item);
                if (rack && pos >= 56) extra = pos + 1;
                if (!side && !inPouch) {
                    if (worn) gear++;
                    else inv++;
                }
                next = pos + 1;
                n++;
            }
        }
    }

    private static boolean ammo(String name) {
        return name.endsWith(" arrow")
                || name.endsWith(" arrows")
                || name.endsWith(" bolts")
                || name.endsWith(" bolts (e)")
                || name.endsWith(" bolts (p++)")
                || name.endsWith(" arrow(p++)");
    }

    // Called exclusively on the Swing thread. Establish a baseline once, before suggesting changes.
    void baseline(Pack p, Book b, Stock s) {
        if (!s.known
                || b.mode(p) == Mode.Complete
                || (b.mode(p) != Mode.Best
                        && b.mode(p) != Mode.Personal
                        && !b.enabled.contains(p.key))) return;
        for (Entry e : plan(p, b, s).rows)
            if (e.primary
                    && e.slot < p.slots.size()
                    && p.slots.get(e.slot).equipment()
                    && e.owned > 0
                    && e.usable) b.change(p).fills.putIfAbsent(e.slot, e.base);
    }
}
