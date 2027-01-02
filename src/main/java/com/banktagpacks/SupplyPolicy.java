package com.banktagpacks;

import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import java.util.*;

/** Profile preferences apply to the plan only. A reserve never blocks a manual withdrawal. */
final class SupplyPolicy {
    static final String BUDGET = "Budget food",
            COMBO = "Combo food",
            DOSE = "Potion doses",
            ESCAPE = "Emergency teleport",
            STAMINA = "Stamina",
            WORN = "Gear priority";
    static final List<String> budget =
            List.of("Shark", "Monkfish", "Swordfish", "Lobster", "Tuna", "Salmon", "Trout");
    static final List<String> escape =
            List.of(
                    "Teleport to house",
                    "Varrock teleport",
                    "Falador teleport",
                    "Royal seed pod",
                    "Ectophial");
    static final List<String> doses = List.of("1 dose", "2 doses", "3 doses", "4 doses");

    static void configure(Map<String, List<String>> map) {
        map.put(BUDGET, budget);
        map.put(COMBO, List.of("Cooked karambwan", "Blighted karambwan"));
        map.put(ESCAPE, escape);
        map.put(STAMINA, List.of("Bring one"));
        map.put(DOSE, doses);
        map.put(WORN, List.of("Prefer worn"));
    }

    static boolean setting(String key) {
        return Set.of("Combat boosts", STAMINA, DOSE, WORN).contains(key);
    }

    static boolean permitted(Book b, Book.Pref f, int id) {
        return !b.block.contains(id) && !f.excluded.contains(id) && !b.replacements.containsKey(id);
    }

    static int reserved(Catalog c, Book b, int id) {
        return Math.max(0, b.reserves.getOrDefault(c.name(id), 0));
    }

    static long available(Catalog c, Book b, Stock s, int id) {
        return s.carried(id) + Math.max(0, s.bank(id) - reserved(c, b, id));
    }

    static int dose(Catalog c, Book b, Book.Pref f, Stock s, int id, int target) {
        int n = doses.indexOf(b.supplies.getOrDefault(DOSE, "")) + 1;
        if (n == 0) return id;
        String name = c.name(id);
        if (!name.endsWith("(4)") || !Restock.perSlot(c, id)) return id;
        Integer adjusted =
                c.primary.get(normalize(name.substring(0, name.length() - 3) + "(" + n + ")"));
        return adjusted != null
                        && permitted(b, f, adjusted)
                        && available(c, b, s, adjusted) >= target
                ? adjusted
                : id;
    }

    static Map<String, Integer> parse(Catalog c, String input) {
        Map<String, Integer> data = new LinkedHashMap<>();
        for (String line : input.split("\\R")) {
            if (line.isBlank()) continue;
            String[] pair = line.split("=", -1);
            require(
                    pair.length == 2 && pair[1].trim().matches("[0-9]{1,8}"),
                    "Use a supply and amount, e.g. Shark = 10");
            int id = c.id(pair[0].trim());
            require(
                    Restock.perSlot(c, id) || Restock.stack(c, id),
                    "Choose food, a potion, runes or ammunition.");
            int n = Integer.parseInt(pair[1].trim());
            if (n > 0) data.put(c.name(id), n);
        }
        return data;
    }

    static List<Slot> rows(Catalog c, Pack p, Book b, Stock s) {
        List<Slot> out = new ArrayList<>(p.slots);
        if (b.supplies.isEmpty() || p.slots.stream().noneMatch(Slot::gear)) return out;
        Book.Pref f = b.pref(p);
        boolean budgetTrip = Sidebar.tier(p, "Budget or starter");
        boolean wild = p.category.equals("Wilderness");
        boolean fixed = p.key.equals("b-barrows-max");
        Set<Integer> existing = new HashSet<>();
        for (Slot slot : p.slots) existing.addAll(slot.choices);
        int food = -1;
        boolean hasEscape = false;
        for (int i = 0; i < p.slots.size(); i++) {
            Slot row = p.slots.get(i);
            if (row.section.equalsIgnoreCase("Escape")) hasEscape = true;
            if (f.locks.containsKey(i) || row.equipment() || row.store()) continue;
            List<Integer> choices = new ArrayList<>(row.choices);
            if (!wild && row.section.equalsIgnoreCase("Escape")) {
                String pick = b.supplies.getOrDefault(ESCAPE, "");
                if (escape.contains(pick)) {
                    int id = c.id(pick);
                    if (permitted(b, f, id) && available(c, b, s, id) > 0) {
                        choices.remove(Integer.valueOf(id));
                        choices.add(0, id);
                    }
                }
            }
            if (!fixed
                    && row.section.equalsIgnoreCase("Supplies")
                    && !row.optional
                    && row.amount >= 3
                    && choices.stream()
                            .allMatch(
                                    x ->
                                            Discovery.SUPPLIES.get("Food").contains(c.name(x))
                                                    || budget.contains(c.name(x)))) {
                food = i;
                String pick = b.supplies.getOrDefault(BUDGET, "");
                if (!wild && budgetTrip && budget.contains(pick)) {
                    int id = c.id(pick);
                    if (permitted(b, f, id)) {
                        choices.remove(Integer.valueOf(id));
                        choices.add(0, id);
                    }
                }
            }
            if (!choices.equals(row.choices))
                out.set(i, new Slot(row.section, choices, row.amount, row.optional));
        }
        // Append optional single-slot supplies so all original locks and saved slot indices
        // survive.
        if (food < 0 || b.shape(p) == Book.Shape.Custom || out.size() >= Catalog.LIMIT - 2)
            return out;
        List<Integer> extras = new ArrayList<>();
        String combo = b.supplies.getOrDefault(COMBO, "");
        if (combo.equals("Cooked karambwan") || wild && combo.equals("Blighted karambwan"))
            extras.add(c.id(combo));
        if ("Bring one".equals(b.supplies.get(STAMINA))
                && existing.stream().noneMatch(id -> c.name(id).startsWith("Stamina potion(")))
            extras.add(c.id("Stamina potion(4)"));
        String emergency = b.supplies.getOrDefault(ESCAPE, "");
        if (!wild && !hasEscape && escape.contains(emergency)) extras.add(c.id(emergency));
        int count = 0;
        for (int id : extras)
            if (out.get(food).amount > count + 1
                    && permitted(b, f, id)
                    && !existing.contains(id)
                    && available(c, b, s, id) > 0) {
                out.add(new Slot("Extra supplies", List.of(id), 1, false));
                count++;
            }
        Slot base = out.get(food);
        if (count > 0)
            out.set(food, new Slot(base.section, base.choices, base.amount - count, false));
        return out;
    }
}
