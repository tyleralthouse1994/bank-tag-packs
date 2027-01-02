package com.banktagpacks;

import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import net.runelite.api.Quest;

import java.util.*;

/** Metadata used for discovery. These checks never grant access to an encounter. */
final class Discovery {
    static final class Guide {
        final int gear;
        final String note, source, revision;

        Guide(int gear, String note, String source, String revision) {
            this.gear = gear;
            this.note = note;
            this.source = source;
            this.revision = revision;
        }
    }

    static final Map<String, Quest> QUESTS =
            Map.ofEntries(
                    Map.entry("Vorkath", Quest.DRAGON_SLAYER_II),
                    Map.entry("The Gauntlet", Quest.SONG_OF_THE_ELVES),
                    Map.entry("Zalcano", Quest.SONG_OF_THE_ELVES),
                    Map.entry("Tombs of Amascut", Quest.BENEATH_CURSED_SANDS),
                    Map.entry("Duke Sucellus", Quest.DESERT_TREASURE_II__THE_FALLEN_EMPIRE),
                    Map.entry("The Leviathan", Quest.DESERT_TREASURE_II__THE_FALLEN_EMPIRE),
                    Map.entry("The Whisperer", Quest.DESERT_TREASURE_II__THE_FALLEN_EMPIRE),
                    Map.entry("Vardorvis", Quest.DESERT_TREASURE_II__THE_FALLEN_EMPIRE));
    static final Set<String> BOSSES = Set.of("Bosses", "God Wars Dungeon", "Slayer bosses");

    static String aliases(String activity, String category) {
        String extra = BOSSES.contains(category) ? "bosses collection log pvm " : "";
        if (category.equals("God Wars Dungeon")) extra += "gwd ";
        if (category.equals("Slayer bosses")) extra += "slayer ";
        if (activity.equals("Vorkath") || activity.equals("Dragon Slayer II"))
            extra += "ds2 dragon slayer ii ";
        if (activity.contains("Dagannoth")) extra += "dks ";
        if (activity.equals("Tombs of Amascut")) extra += "toa ";
        if (activity.equals("Chambers of Xeric")) extra += "cox ";
        if (activity.equals("Theatre of Blood")) extra += "tob ";
        if (activity.equals("Nex")) extra += "ancient prison ";
        return extra;
    }

    static boolean boss(Catalog c, Pack p) {
        return c.guides.containsKey(p.activity)
                && c.all.containsKey(p.key)
                && p.key.startsWith("b-")
                && !p.category.equals("Loot");
    }

    static boolean category(Catalog c, Pack p, String category) {
        if (category.equals("All") || p.category.equals(category)) return true;
        switch (category) {
            case "Collection Log":
            case "Bosses":
                return boss(c, p);
            case "Slayer":
                return p.category.equals("Slayer bosses");
            case "Bank organization":
                return p.slots.stream().allMatch(Slot::store);
            case "Community":
                return c.community.contains(p.key);
            default:
                return false;
        }
    }

    static boolean style(Catalog c, Pack p, String filter) {
        if (filter.equals("Any style")) return true;
        Set<GridStyle> roles = EnumSet.noneOf(GridStyle.class);
        for (Slot s : p.slots)
            if (s.gear() || s.section.equalsIgnoreCase("Switches"))
                for (int id : s.choices) {
                    GridStyle.Rule rule = c.combatStyles.get(id);
                    if (rule != null && rule.weapon && rule.style != null) roles.add(rule.style);
                }
        if (filter.equals("Hybrid")) return roles.size() > 1;
        return roles.contains(GridStyle.valueOf(filter));
    }

    static boolean eligible(Plan plan) {
        return plan.required > 0
                && plan.fits()
                && plan.rows.stream().noneMatch(e -> !e.optional && !e.usable);
    }

    static boolean almost(Plan plan) {
        int missing = plan.required - plan.ready;
        return eligible(plan) && missing > 0 && missing <= 3 && plan.ready > 0;
    }

    static int compare(Plan a, Plan b) {
        // Rank by fraction ready, then missing requirements, then the known value.
        int n = Long.compare((long) b.ready * a.required, (long) a.ready * b.required);
        if (n != 0) return n;
        n = Integer.compare(a.required - a.ready, b.required - b.ready);
        if (n != 0) return n;
        if (a.incompletePrice != b.incompletePrice) return a.incompletePrice ? 1 : -1;
        return a.incompletePrice ? 0 : Long.compare(a.price, b.price);
    }

    static Pack pick(List<Pack> packs, Planner planner, Book book, Stock stock) {
        if (!stock.known || packs.size() < 2) return null;
        Pack best = null;
        Plan before = null;
        for (Pack p : packs) {
            if (!p.activity.equals(packs.get(0).activity) || p.category.equals("Custom"))
                return null;
            if (stock.unfinished.contains(QUESTS.get(p.activity))) continue;
            Plan next = planner.plan(p, book, stock);
            if (!eligible(next) || next.ready == 0 || next.grid.isEmpty()) continue;
            int pref = SmartBank.preference(p, book, next);
            if (before == null
                    || pref > SmartBank.preference(best, book, before)
                    || pref == SmartBank.preference(best, book, before)
                            && compare(next, before) < 0) {
                best = p;
                before = next;
            }
        }
        return best;
    }

    static final String DEFAULT = "Pack order";
    static final Map<String, List<String>> SUPPLIES = new LinkedHashMap<>();

    static {
        SUPPLIES.put(
                "Food",
                List.of(
                        "Anglerfish",
                        "Manta ray",
                        "Dark crab",
                        "Shark",
                        "Monkfish",
                        "Lobster",
                        "Swordfish",
                        "Cooked karambwan"));
        SUPPLIES.put("Prayer", List.of("Prayer potion(4)", "Super restore(4)"));
        SUPPLIES.put("Pouch", List.of("Rune pouch", "Divine rune pouch"));
        SUPPLIES.put(
                "Travel",
                List.of(
                        "Teleport to house",
                        "Construction cape",
                        "Max cape",
                        "Royal seed pod",
                        "Ring of dueling(8)",
                        "Games necklace(8)"));
        SUPPLIES.put("Combat boosts", List.of("Divine", "Regular"));
        SupplyPolicy.configure(SUPPLIES);
    }

    static void prioritize(Catalog c, Map<String, String> preferences, List<Integer> choices) {
        if (choices.size() < 2) return;
        for (String key : SUPPLIES.keySet()) {
            if (!Set.of("Food", "Prayer", "Travel", "Pouch", "Combat boosts").contains(key))
                continue;
            String value = preferences.get(key);
            if (value == null || !SUPPLIES.get(key).contains(value)) continue;
            for (int i = 0; i < choices.size(); i++) {
                String item = c.name(choices.get(i));
                boolean boost =
                        key.equals("Combat boosts")
                                && item.toLowerCase(Locale.ROOT)
                                        .matches(
                                                "(divine )?(super"
                                                    + " combat|ranging|magic|bastion|battlemage)"
                                                    + " potion\\(4\\)");
                if (value.equals(item)
                        || (boost && item.startsWith("Divine ") == value.equals("Divine"))) {
                    if (i != 0) choices.add(0, choices.remove(i));
                    return;
                }
            }
        }
    }

    /**
     * Limit sample swaps to an unlocked single armour slot. Do not guess weapon, ammo or set
     * substitutions.
     */
    static Entry replaceable(Catalog c, Pack p, Book b, Stock s, Plan plan, Guide guide) {
        int slot = s.equipment.getOrDefault(guide.gear, -1);
        if (!Set.of(0, 1, 2, 4, 7, 9, 10, 12).contains(slot)
                || b.block.contains(guide.gear)
                || b.pref(p).excluded.contains(guide.gear)
                || b.replacements.containsKey(guide.gear)
                || c.name(guide.gear).equals("Amulet of avarice")) return null;
        for (Entry e : plan.rows)
            if (e.primary
                    && e.section.equalsIgnoreCase("Gear")
                    && s.equipment.getOrDefault(e.item, -1) == slot
                    && e.item != guide.gear
                    && !b.pref(p).locks.containsKey(e.slot)) return e;
        return null;
    }

    static Pack copyWith(Catalog c, Book book, Pack p, Entry old, Guide guide) {
        List<Slot> slots = new ArrayList<>(p.slots);
        Slot s = slots.get(old.slot);
        slots.set(old.slot, new Slot(s.section, List.of(guide.gear), 1, s.optional));
        String title = p.activity + " - " + c.name(guide.gear);
        Pack draft =
                c.custom(
                        "local-" + UUID.randomUUID(),
                        title.substring(0, Math.min(76, title.length())),
                        c.serialize(slots));
        return Tools.saveEdit(c, book, p, draft, false);
    }

    static List<String> warnings(Catalog c, Plan plan, Stock s) {
        Set<String> notes = new LinkedHashSet<>();
        boolean shield = false, two = false, bolts = false, crossbow = false;
        for (Entry e : plan.rows) {
            if (!e.primary || e.optional) continue;
            String name = c.name(e.item).toLowerCase(Locale.ROOT);
            if (e.section.equalsIgnoreCase("Gear")) {
                shield |= s.equipment.getOrDefault(e.item, -1) == 5;
                two |= s.twoHanded.contains(e.item);
                crossbow |=
                        name.contains("crossbow")
                                && !name.contains("sunlight")
                                && !name.contains("karil");
            }
            bolts |= name.contains("bolts") && s.owned(e.item) > 0;
            if (!e.usable) notes.add(c.name(e.item) + " fails a level or account check.");
        }
        if (shield && two)
            notes.add("The two-handed weapon and off-hand item cannot be worn together.");
        if (crossbow && !bolts && s.known)
            notes.add("Check your ammunition. No listed bolts were found.");
        return new ArrayList<>(notes);
    }
}
