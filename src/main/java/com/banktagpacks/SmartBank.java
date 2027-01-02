package com.banktagpacks;

import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import java.util.*;

/**
 * Decisions made on snapshots, without writing to the client or guessing what belongs in a blank.
 */
final class SmartBank {
    static int[] targets(Plan plan) {
        int[] result = NativeTabs.positions(plan);
        plan.cells.forEach(
                (i, cell) -> {
                    if (result[i] <= 0 && cell.entry.primary && !cell.entry.optional)
                        result[i] = cell.entry.item;
                });
        return result;
    }

    static int[] fill(int[] saved, int[] targets, Plan plan, Stock stock) {
        if (saved == null
                || targets == null
                || saved.length != targets.length
                || !stock.open
                || !plan.fits()) return null;
        int[] next = saved.clone();
        boolean changed = false;
        Map<Integer, Integer> used = new HashMap<>();
        for (int id : saved) if (id > 0) used.merge(id, 1, Integer::sum);
        for (int i = 0; i < saved.length; i++) {
            if (saved[i] > 0 || targets[i] <= 0) continue;
            Cell cell = plan.cells.get(i);
            if (cell == null
                    || !cell.visible
                    || !cell.entry.usable
                    || !cell.entry.primary
                    || cell.entry.optional
                    || cell.entry.item != targets[i]
                    || cell.entry.upgrade > 0) continue;
            int id = targets[i];
            if (plan.bank(stock, id) <= used.getOrDefault(id, 0)) continue;
            next[i] = id;
            used.merge(id, 1, Integer::sum);
            changed = true;
        }
        return changed ? next : null;
    }

    static boolean newlyAvailable(int[] saved, Plan plan) {
        if (saved == null) return false;
        for (Map.Entry<Integer, Integer> item : plan.grid.entrySet()) {
            int pos = item.getKey();
            if (pos >= saved.length || saved[pos] != item.getValue()) return true;
        }
        return false;
    }

    static final class Match {
        final Pack pack;
        final String caption;
        final int score;

        Match(Pack p, String reason, int score) {
            this.pack = p;
            this.caption = reason;
            this.score = score;
        }
    }

    static boolean iron(Book b) {
        return b.account == Book.Account.Ironman
                || b.account == Book.Account.Group
                || b.account == Book.Account.Hardcore
                || b.account == Book.Account.Ultimate;
    }

    static int preference(Pack p, Book b, Plan plan) {
        if (!plan.ready()) return 0;
        if (p.key.equals("b-barrows-max") && !iron(b)) return 3;
        if (p.key.equals("b-barrows-iron") && iron(b)) return 3;
        if (iron(b) && Sidebar.tier(p, "Budget or starter")) return 1;
        return 0;
    }

    static List<Match> shortlist(
            Catalog c, Planner planner, Book b, Stock s, LibraryPanel.Links links) {
        if (!b.personalized || !s.known) return List.of();
        Map<String, Match> choices = new LinkedHashMap<>();
        for (Pack p : b.collection.values()) {
            boolean saved = b.active(p);
            if (!b.visible(p)
                    || b.muted.contains(b.folder(p))
                    || links.pending.contains(p.key)
                    || b.enabled.contains(p.key) && !saved
                    || b.hideWild && p.category.equals("Wilderness")
                    || s.unfinished.contains(Discovery.QUESTS.get(p.activity))) continue;
            if (b.favorites.contains(p.key) || b.recent.contains(p.key)) continue;
            if (!saved && !Discovery.boss(c, p) && !p.category.equals("Raids")) continue;
            Plan plan = planner.plan(p, b, s);
            if (!plan.fits() || plan.required == 0 || !Discovery.eligible(plan)) continue;
            int score;
            String reason;
            long remaining = saved ? new Restock(c, plan, s).remaining : -1;
            if (saved && b.notifications && (plan.upgrades > 0 || !plan.wornUpgrades.isEmpty())) {
                reason = "Upgrade to review";
                score = 640;
            } else if (saved
                    && b.sync != Book.Sync.Manual
                    && newlyAvailable(links.saved.get(p.key), plan)) {
                reason = "Tab update available";
                score = 570;
            } else if (saved && remaining >= 0 && remaining < plan.trips) {
                reason = "Check supplies";
                score = 520;
            } else if (plan.ready() && !plan.grid.isEmpty()) {
                reason = saved ? "Ready again" : "Ready to add";
                score = 400 + preference(p, b, plan) * 15;
            } else if (Discovery.almost(plan) && plan.required - plan.ready <= 2) {
                reason = (plan.required - plan.ready) + " short of ready";
                score = 310 - (plan.required - plan.ready) * 5;
            } else continue;

            score += Math.min(20, b.visits.getOrDefault(p.key, 0));
            String key = p.category.equals("Custom") ? p.key : p.activity;
            Match before = choices.get(key);
            if (before == null || before.score < score)
                choices.put(key, new Match(p, reason, score));
        }
        List<Match> result = new ArrayList<>(choices.values());
        result.sort(Comparator.comparingInt((Match m) -> m.score).reversed());
        return result.subList(0, Math.min(3, result.size()));
    }
}
