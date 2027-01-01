package com.banktagpacks;

import com.banktagpacks.Book.Pref;
import com.banktagpacks.Catalog.Pack;
import com.banktagpacks.Catalog.Slot;

/** Suggested routes. Players choose a patch count based on the stops they can access. */
final class Farming {
    private Farming() {}

    static String template(Pack p, Pref pref) {
        return pref.farmTemplate.isEmpty() ? p.key : pref.farmTemplate;
    }

    static int suggested(String key) {
        switch (key) {
            case "r-herb-runs-disease-free-circuit":
            case "r-herb-runs-early-patches":
                return 3;
            case "r-farm-runs-tree-run":
            case "r-farm-runs-fruit-tree-run":
            case "r-farm-runs-combined-tree-circuit":
                return 6;
            case "r-farm-runs-hops-circuit":
            case "r-farm-runs-bushes-and-berries":
                return 4;
            case "r-farm-runs-cactus-and-potato-cactus":
                return 2;
            case "r-farm-runs-white-lilies-and-flowers":
                return 7;
            case "r-farm-runs-allotments":
                return 14;
            default:
                if (key.startsWith("r-herb-runs-")
                        || key.startsWith("r-farm-runs-") && key.endsWith("-seed-run")) return 10;
                return key.endsWith("-per-patch") ? 1 : 0;
        }
    }

    static int patches(Pack p, Pref pref) {
        int suggested = suggested(template(p, pref));
        return suggested > 0 && pref.patches > 0 ? Math.min(28, pref.patches) : suggested;
    }

    // The catalog expresses seed and protection quantities per patch. Personal edits
    // to an amount are explicit totals and take precedence over that convention.
    static int target(Catalog c, Pack p, Pref pref, Slot slot, int id) {
        int count = patches(p, pref);
        if (count <= 1 || slot.optional) return slot.amount;
        String name = c.name(id);
        if (!(name.endsWith(" seed")
                || name.endsWith(" sapling")
                || slot.section.equalsIgnoreCase("Protection"))) return slot.amount;
        Pack source = c.all.get(template(p, pref));
        if (source == null) return slot.amount;
        for (Slot base : source.slots)
            if (base.amount == slot.amount
                    && base.section.equals(slot.section)
                    && base.choices.equals(slot.choices)) return base.amount * count;
        return slot.amount;
    }
}
