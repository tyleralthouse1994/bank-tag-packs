package com.banktagpacks;

import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.LibraryPanel.*;
import static com.banktagpacks.Planner.*;

import net.runelite.client.util.LinkBrowser;

import java.util.*;

import javax.swing.*;

/**
 * Secondary pages share the normal navigation and always return to the current layout or search.
 */
final class Sidebar {
    private final LibraryPanel v;
    String screen = "";
    private JPanel list;

    Sidebar(LibraryPanel v) {
        this.v = v;
    }

    boolean open() {
        return !screen.isEmpty();
    }

    boolean editing() {
        return Set.of(
                        "Filters",
                        "Supplies",
                        "Profiles",
                        "Global items",
                        "Notes",
                        "Trip plan",
                        "Restock")
                .contains(screen);
    }

    void clear() {
        screen = "";
        list = null;
    }

    void draw(JPanel container) {
        list = container;
        Pack p = v.book.collection.get(v.detail);
        switch (screen) {
            case "Filters":
                filters();
                break;
            case "Trip plan":
                if (p != null) trip(p);
                break;
            case "Options":
                if (p != null) options(p);
                break;
            case "Notes":
                if (p != null) notes(p);
                break;
            case "Restock":
                restock();
                break;
            case "Tools":
                tools();
                break;
            case "Profiles":
                profiles();
                break;
            case "Global items":
                global();
                break;
            case "Supplies":
                supplies();
                break;
            case "Gear idea":
                if (p != null) guide(p);
                break;
            case "Worn gear":
            case "Upgrades":
                if (p != null) upgrades(p);
                else inbox();
                break;
            case "Tab update":
                if (p != null) update(p);
                break;
            case "Suggested":
                if (p != null) suggested(p);
                break;
            case "History":
                if (p != null) history(p);
                break;
        }
    }

    private void row(JComponent component) {
        v.addRow(list, component);
    }

    private void title(String name) {
        row(v.heading(name, v.gold, 13));
    }

    private void caption(String name) {
        row(v.heading(name, v.dim, 11));
    }

    private void section(String name) {
        row(v.heading(name, v.accent, 10));
    }

    private JComboBox<String> pick(String label, String[] options, String current) {
        if (!label.isEmpty()) caption(label);
        JComboBox<String> box = v.select(options, current, ignored -> {});
        row(box);
        return box;
    }

    private JTextField input(String name, String value) {
        caption(name);
        JTextField text = new JTextField(value);
        bound(text, 26);
        row(text);
        return text;
    }

    static boolean tier(Pack p, String tier) {
        String text = (p.title + " " + p.keywords).toLowerCase(Locale.ROOT);
        switch (tier) {
            case "Budget or starter":
                return text.matches(
                        ".*\\b(budget|entry|starter|beginner|easy|low|early|basic|cheap|f2p)\\b.*");
            case "Mid tier":
                return text.matches(".*\\b(mid|medium|standard|intermediate|normal)\\b.*");
            case "Advanced":
                return text.matches(
                        ".*\\b(hard|expert|advanced|elite|max|master|grandmaster|endgame|high|inferno)\\b.*");
            default:
                return false;
        }
    }

    private void filters() {
        Set<String> groups = new TreeSet<>(List.of("Bank organization", "Community"));
        v.book.collection.values().forEach(p -> groups.add(p.category));
        List<String> options = new ArrayList<>(List.of("All"));
        options.addAll(groups);
        section("DISCOVERY");
        JComboBox<String> group = pick("Category", options.toArray(new String[0]), v.category);
        JComboBox<String> filter =
                pick(
                        "Availability and library",
                        new String[] {
                            "All",
                            "Ready",
                            "Almost ready",
                            "Owned items",
                            "Boss guides",
                            "Tab changes",
                            "Upgrades",
                            "In My packs",
                            "Outside My packs",
                            "Pinned",
                            "Favorites",
                            "Recent",
                            "Hidden",
                            "Updated"
                        },
                        v.filter);
        JComboBox<String> style =
                pick(
                        "Weapon style",
                        new String[] {"Any style", "Melee", "Ranged", "Magic", "Hybrid"},
                        v.style);
        JComboBox<String> tier =
                pick(
                        "Setup keywords",
                        new String[] {"All tiers", "Budget or starter", "Mid tier", "Advanced"},
                        v.tier);
        JComboBox<String> access =
                pick(
                        "Account checks",
                        new String[] {
                            "Any access",
                            "Levels and account",
                            "Free items owned",
                            "Quest completed",
                            "Quest unfinished"
                        },
                        v.access);
        JTextField word = input("Method or item", v.keyword);
        JTextField cost = input("Max known value in GP", v.budget > 0 ? "" + v.budget : "");
        List<String> searches = new ArrayList<>(List.of("Keep search"));
        for (String s : v.book.history) if (!s.contains("<")) searches.add(s);
        JComboBox<String> history =
                pick("Recent searches", searches.toArray(new String[0]), "Keep search");
        row(
                line(
                        26,
                        v.button(
                                "Clear all",
                                () -> {
                                    v.resetFilters();
                                    v.back();
                                    v.refresh(0);
                                }),
                        v.primary(
                                "Apply",
                                () -> {
                                    if (!cost.getText().matches("[0-9]{0,15}")) {
                                        v.message("Enter a whole GP amount.");
                                        return;
                                    }
                                    v.budget =
                                            cost.getText().isEmpty()
                                                    ? 0
                                                    : Long.parseLong(cost.getText());
                                    v.filter = (String) filter.getSelectedItem();
                                    v.category = (String) group.getSelectedItem();
                                    v.keyword = word.getText().trim();
                                    v.style = (String) style.getSelectedItem();
                                    v.tier = (String) tier.getSelectedItem();
                                    v.access = (String) access.getSelectedItem();
                                    if (history.getSelectedIndex() > 0)
                                        v.search.setText((String) history.getSelectedItem());
                                    v.back();
                                    v.refresh(0);
                                })));
        caption(
                "Almost ready means up to three unmet requirements. Value limits exclude incomplete"
                        + " prices. Quest checks cover mapped activities only.");
    }

    private void inbox() {
        Map<Integer, List<Pack>> groups = v.upgradeList();
        if (groups.isEmpty()) {
            caption(
                    v.stock.known
                            ? "No upgrades in saved packs."
                            : "Visit your bank to compare saved packs.");
            return;
        }
        title("Gear upgrades");
        caption("Review each pack before changing gear. Back leaves suggestions for later.");
        groups.forEach(
                (id, packs) -> {
                    item(id);
                    section(
                            packs.size() == 1
                                    ? "1 AFFECTED PACK"
                                    : packs.size() + " AFFECTED PACKS");
                    for (Pack p : packs) {
                        JButton pick =
                                v.button(
                                        p.label(),
                                        () -> {
                                            v.inspect(p);
                                            v.showPage(
                                                    v.planner.plan(p, v.book, v.stock).rows.stream()
                                                                    .anyMatch(e -> e.upgrade == id)
                                                            ? "Upgrades"
                                                            : "Worn gear");
                                        });
                        fit(pick, p.label(), v.listWidth(), 27);
                        row(pick);
                    }
                });
    }

    private void tools() {
        section("YOUR BANK");
        row(v.button("Bank review", v::bankReview));
        row(
                v.button(
                        "Review tab changes",
                        () -> {
                            v.go(1);
                            v.filter = "Tab changes";
                            v.header();
                            v.refresh(0);
                        }));
        row(v.button("Equipment upgrades", () -> v.showPage("Upgrades")));
        row(v.button("Restock", () -> v.showPage("Restock")));
        section("YOUR DEFAULTS");
        row(v.primary("Supply preferences", () -> v.showPage("Supplies")));
        row(v.button("Global items", () -> v.showPage("Global items")));
        row(v.button("Manage profiles", () -> v.showPage("Profiles")));
        row(v.button("Undo last change", () -> Tools.menu(v, "Undo last change")));
        section("LIBRARY");
        row(
                v.button(
                        "Boss gear ideas",
                        () -> {
                            v.go(0);
                            v.filter = "Boss guides";
                            v.header();
                            v.refresh(0);
                        }));
        row(v.button("Community guidelines", () -> Tools.menu(v, "Community guidelines")));
        caption("Change themes, layout defaults and reminders in RuneLite settings.");
    }

    private void profiles() {
        section("THIS CHARACTER");
        JComboBox<String> page = pick("Switch profile", v.pages.toArray(new String[0]), v.page);
        JTextField create = input("Or create a new profile", "");
        row(
                v.primary(
                        "Open profile",
                        () -> {
                            if (v.savingTab()) {
                                v.message("Finish saving your tab first.");
                                return;
                            }
                            String name =
                                    create.getText().isBlank()
                                            ? (String) page.getSelectedItem()
                                            : create.getText().trim();
                            if (name == null
                                    || !name.matches("[\\p{L}0-9 _-]{1,22}")
                                    || (!v.pages.contains(name) && v.pages.size() >= 16)) {
                                v.message("Use 1–22 letters or numbers. Maximum 16 profiles.");
                                return;
                            }
                            v.switchPage(name);
                        }));
        caption(
                "Each profile has a separate library. Changing profiles leaves your bank tabs"
                        + " intact.");
    }

    private JTextArea lines(String label, String content) {
        caption(label);
        JTextArea area = new JTextArea(content);
        area.setFont(font(11, false));
        JScrollPane pane = new JScrollPane(area);
        bound(pane, 76);
        row(pane);
        return area;
    }

    private void global() {
        Book b = v.book;
        section("ONE ITEM PER LINE");
        JTextArea fixed = lines("Pin to every layout", Tools.names(v, b.always));
        JTextArea hidden = lines("Exclude everywhere", Tools.names(v, b.block));
        StringJoiner replacements = new StringJoiner("\n");
        b.replacements.forEach((a, to) -> replacements.add(v.c.name(a) + " = " + v.c.name(to)));
        JTextArea swaps = lines("Replace, e.g. Shark = Manta ray", replacements.toString());
        row(v.primary("Review changes", () -> Tools.global(v, fixed, hidden, swaps)));
        caption("Your existing bank tabs stay as saved until you approve an update.");
    }

    private void supplies() {
        section("PROFILE  /  " + v.page.toUpperCase(Locale.ROOT));
        title("Preferred supplies");
        caption(
                "Locks take priority. Budget food applies to starter kits. Combo food and stamina"
                    + " replace one food each when room allows.");
        Map<String, String> draft = new LinkedHashMap<>(v.book.supplies);
        Discovery.SUPPLIES.forEach(
                (key, values) -> {
                    List<String> items = new ArrayList<>(List.of(Discovery.DEFAULT));
                    for (String value : values)
                        if (SupplyPolicy.setting(key) || v.c.primary.containsKey(normalize(value)))
                            items.add(value);
                    caption(key);
                    row(
                            v.select(
                                    items.toArray(new String[0]),
                                    draft.getOrDefault(key, Discovery.DEFAULT),
                                    value -> {
                                        if (value.equals(Discovery.DEFAULT)) draft.remove(key);
                                        else draft.put(key, value);
                                    }));
                });
        caption(
                "Doses keep the same vial count. Check total doses before you leave. An escape"
                    + " teleport can replace a food slot outside Wilderness packs. Required travel"
                    + " items stay in place.");
        StringJoiner saved = new StringJoiner("\n");
        v.book.reserves.forEach((item, n) -> saved.add(item + " = " + n));
        JTextArea reserves = lines("Keep in bank, e.g. Shark = 10", saved.toString());
        caption("One supply per line. Reserves reduce planned quantities only.");
        row(
                v.primary(
                        "Save preferences",
                        () -> {
                            Map<String, Integer> minimum;
                            try {
                                minimum = SupplyPolicy.parse(v.c, reserves.getText());
                            } catch (IllegalArgumentException ex) {
                                v.message(ex.getMessage());
                                return;
                            }
                            v.mark();
                            v.book.reserves = minimum;
                            v.book.supplies = draft;
                            v.save();
                            v.notice = "Preferences saved for " + v.page;
                            v.back();
                        }));
        caption("Use Global items for exact replacements. Check saved tabs in My packs.");
    }

    private void item(int id) {
        JPanel box = new JPanel(new java.awt.BorderLayout(4, 0));
        box.setOpaque(true);
        box.setBackground(v.tile);
        JLabel sprite = new JLabel();
        sprite.setPreferredSize(new java.awt.Dimension(38, 32));
        if (v.host != null) v.host.picture(sprite, id);
        box.add(sprite, java.awt.BorderLayout.WEST);
        JLabel item = v.label(v.c.name(id), v.ink, 12);
        fit(item, item.getText(), v.listWidth() - 46, 35);
        box.add(item);
        bound(box, item.getPreferredSize().height);
        row(box);
    }

    private void options(Pack p) {
        title(p.label());
        String[] actions = Tools.options(v, p);
        int[] order = {0, 1, 2, 12, 13, 7, 5, 3, 4, 8, 6, 10, 11, 9};
        for (int index : order) {
            if (index == 0) section("PERSONALIZE");
            if (index == 3) section("SHARE AND RESEARCH");
            if (index == 6) section("RESTORE");
            JButton action =
                    v.button(
                            actions[index],
                            () -> {
                                if (index == 0) {
                                    v.showPage("Notes");
                                    return;
                                }
                                v.back();
                                Tools.packAction(v, p, index);
                            });
            fit(action, actions[index], v.listWidth(), 25);
            row(action);
        }
    }

    private void notes(Pack p) {
        title(p.label());
        Book.Pref pref = v.book.pref(p);
        JTextField icon = input("Item name for the icon", pref.icon > 0 ? v.c.name(pref.icon) : "");
        JTextArea notes = lines("Personal trip notes", pref.note);
        notes.setLineWrap(true);
        notes.setWrapStyleWord(true);
        caption("The icon applies to this pack and new tabs. Notes stay in this profile.");
        row(
                v.primary(
                        "Save notes and icon",
                        () -> {
                            try {
                                int id = icon.getText().isBlank() ? 0 : v.c.id(icon.getText());
                                require(
                                        notes.getText().length() <= 1024,
                                        "Keep notes under 1,024 characters.");
                                v.mark();
                                v.book.change(p).note = notes.getText();
                                v.book.change(p).icon = id;
                                v.save();
                                v.back();
                            } catch (IllegalArgumentException ex) {
                                v.message(ex.getMessage());
                            }
                        }));
    }

    private void restock() {
        List<Pack> packs = v.matches();
        if (packs.isEmpty()) {
            caption("Clear your filters or browse a category first.");
            return;
        }
        String[] choices = packs.stream().map(Pack::label).toArray(String[]::new);
        JComboBox<String> picker = pick("Choose a layout", choices, choices[0]);
        row(
                v.primary(
                        "Show restock",
                        () -> {
                            v.inspect(packs.get(picker.getSelectedIndex()));
                            InlineLayout.toggleRestock(v);
                        }));
    }

    private void trip(Pack p) {
        title(p.label());
        int count = Farming.patches(p, v.book.pref(p));
        JTextField trips =
                input("Trips to prepare (1–999)", "" + v.planner.plan(p, v.book, v.stock).trips);
        JTextField patches = count > 0 ? input("Patches per run (1–28)", "" + count) : null;
        caption("Your bank layout shows one trip. Restock totals cover every trip you plan.");
        if (count > 0) caption("Choose your route. Custom quantities stay in place.");
        row(
                v.primary(
                        "Save trip plan",
                        () -> {
                            if (!trips.getText().matches("[1-9][0-9]{0,2}")
                                    || patches != null
                                            && (!patches.getText().matches("[1-9][0-9]?")
                                                    || Integer.parseInt(patches.getText()) > 28)) {
                                v.message("Choose a number in the range shown.");
                                return;
                            }
                            v.mark();
                            Book.Pref f = v.book.change(p);
                            f.trips = Integer.parseInt(trips.getText());
                            if (patches != null) f.patches = Integer.parseInt(patches.getText());
                            v.save();
                            v.restocking = true;
                            v.back();
                        }));
    }

    private void stats(int id) {
        item(id);
        String s = Tools.gearSummary(v, id);
        int split = s.indexOf("   ·   ");
        if (split > 0) row(v.heading(s.substring(split + 7), v.dim, 11));
    }

    private void upgrades(Pack p) {
        Plan plan = v.planner.plan(p, v.book, v.stock);
        title(p.label());
        caption("Ranked by the pack creator. Compare stats and set bonuses before choosing.");
        if (screen.equals("Worn gear")) {
            plan.wornUpgrades.forEach(
                    (from, to) -> {
                        section("WORN");
                        stats(from);
                        section("BANKED");
                        stats(to);
                    });
            caption("You decide which items to equip.");
            return;
        }
        if (plan.upgrades == 0) caption("No remaining upgrades for this layout.");
        for (Entry e : plan.rows) {
            if (e.upgrade <= 0) continue;
            section("CURRENT");
            stats(e.item);
            section("SUGGESTED");
            stats(e.upgrade);
            List<String> other = new ArrayList<>();
            for (String key : v.book.enabled) {
                Pack candidate = v.book.collection.get(key);
                if (candidate != null
                        && candidate != p
                        && candidate.slots.stream()
                                .anyMatch(
                                        s ->
                                                s.choices.contains(e.upgrade)
                                                        && s.choices.contains(e.base)))
                    other.add(candidate.label());
            }
            caption(
                    other.isEmpty()
                            ? "Approval changes this pack only."
                            : "Also listed in "
                                    + String.join(", ", other)
                                    + ". Approval changes this pack only.");
            row(
                    line(
                            26,
                            v.button(
                                    "Ignore slot",
                                    () -> v.apply(() -> v.book.change(p).ignored.add(e.slot))),
                            v.primary(
                                    "Accept",
                                    () -> {
                                        boolean current =
                                                v.planner.plan(p, v.book, v.stock).rows.stream()
                                                        .anyMatch(
                                                                now ->
                                                                        now.slot == e.slot
                                                                                && now.base
                                                                                        == e.base
                                                                                && now.upgrade
                                                                                        == e.upgrade);
                                        if (!current) {
                                            v.message("Gear changed. Review again.");
                                            return;
                                        }
                                        v.apply(
                                                () -> {
                                                    v.book.archive(p);
                                                    v.book.change(p).fills.put(e.slot, e.upgrade);
                                                });
                                    })));
        }
        row(v.button("Return to pack", v::back));
    }

    private void guide(Pack p) {
        Discovery.Guide g = v.c.guides.get(p.activity);
        if (g == null) return;
        Plan plan = v.planner.plan(p, v.book, v.stock);
        section(p.activity.toUpperCase(Locale.ROOT) + "  /  GEAR IDEA");
        title(v.c.name(g.gear));
        row(v.heading(g.note, v.ink, 12));
        boolean allowed = v.planner.allowed(g.gear, v.stock, v.book);
        long have = v.stock.owned(g.gear);
        row(
                v.heading(
                        !v.stock.known
                                ? "Visit the bank to check this item"
                                : have == 0
                                        ? "Not found in your items"
                                        : have
                                                + " owned"
                                                + (allowed ? "" : " · requirements unmet"),
                        have > 0 && allowed ? v.accent : v.gold,
                        11));
        Entry current = Discovery.replaceable(v.c, p, v.book, v.stock, plan, g);
        if (current != null) {
            section("TRY A PERSONAL COPY");
            caption("Current slot");
            item(current.item);
            if (v.stock.stats.containsKey(current.item)) caption(v.stock.stats.get(current.item));
            caption("Proposed slot");
            item(g.gear);
            if (v.stock.stats.containsKey(g.gear)) caption(v.stock.stats.get(g.gear));
            caption(
                    "Check set bonuses and combat style. Your original pack and bank tab stay"
                            + " intact.");
            JButton copy =
                    v.primary(
                            "Create custom copy",
                            () -> {
                                try {
                                    v.mark();
                                    Pack result = Discovery.copyWith(v.c, v.book, p, current, g);
                                    v.save();
                                    v.go(3);
                                    v.inspect(result);
                                    v.message("Saved in Custom");
                                } catch (IllegalArgumentException ex) {
                                    v.message(ex.getMessage());
                                }
                            });
            copy.setEnabled(!v.readOnly && allowed);
            row(copy);
        } else
            caption(
                    "Review this idea alongside your loadout. Only unlocked, matching armour slots"
                            + " support a direct copy.");
        row(v.button("Read OSRS Wiki guide", () -> LinkBrowser.browse(g.source)));
        caption("Based on wiki revision " + g.revision);
    }

    private void update(Pack p) {
        Plan plan = v.planner.plan(p, v.book, v.stock);
        int[] before = v.links.saved.get(p.key), after = NativeTabs.positions(plan);
        title(p.label());
        if (before == null || !v.differs(p, plan)) {
            caption("No applicable changes. Your existing bank tab is safe.");
            return;
        }
        List<String> changes = new ArrayList<>();
        int added = 0, removed = 0;
        for (int i = 0; i < Math.max(before.length, after.length); i++) {
            int a = i < before.length ? before[i] : -1, b = i < after.length ? after[i] : -1;
            if (a == b) continue;
            if (a > 0) removed++;
            if (b > 0) added++;
            changes.add(
                    "R"
                            + (i / 8 + 1)
                            + "  C"
                            + (i % 8 + 1)
                            + "    "
                            + (a <= 0 ? "" : v.c.name(a) + " → ")
                            + (b <= 0 ? "empty" : v.c.name(b)));
        }
        section("PROPOSED BANK LAYOUT");
        row(InlineLayout.grid(v, p, plan));
        row(v.heading(added + " cells filled · " + removed + " cleared", v.gold, 12));
        caption(
                "Only this tab changes. If you edited its tags or layout in the bank, the update"
                        + " stops.");
        JButton approve =
                v.primary(
                        v.stock.open ? "Update bank tab" : "Open bank to update",
                        () -> v.approveChange(p, before, after));
        approve.setEnabled(v.stock.open && !v.readOnly && !v.savingTab());
        row(approve);
        row(
                line(
                        25,
                        v.button("Keep tab", v::back),
                        v.button("Make copy", () -> Tools.editor(v, p, true))));
        section("CELL CHANGES");
        for (String item : changes) row(v.heading(item, v.ink, 11));
    }

    private void suggested(Pack p) {
        title(p.label());
        caption("These are the suggested items for the layout. No bank tab has been added.");
        Book preview = Book.read(v.gson, v.gson.toJson(v.book), v.c);
        preview.change(p).mode = Book.Mode.Complete;
        Plan plan = v.planner.plan(p, preview, v.stock);
        if (!plan.grid.isEmpty()) row(InlineLayout.grid(v, p, plan));
        String group = "";
        for (Entry e : plan.rows)
            if (e.primary) {
                if (!e.section.equals(group)) {
                    group = e.section;
                    section(group.toUpperCase(Locale.ROOT));
                }
                row(v.heading(v.c.name(e.item), v.ink, 11));
            }
    }

    private void history(Pack p) {
        title(p.label());
        caption("Restore a saved edit for this profile. Bank tabs are updated separately.");
        List<Book.Pref> versions = v.book.revisions.getOrDefault(p.key, List.of());
        for (int i = 0; i < versions.size(); i++) {
            int version = i;
            Book.Pref old = versions.get(i);
            section(i == 0 ? "PREVIOUS VERSION" : (i + 1) + " EDITS AGO");
            row(v.heading(old.name.isBlank() ? "Original layout" : old.name, v.ink, 12));
            String data = old.edit.isBlank() ? v.c.all.get(p.key).definition : old.edit;
            Pack snapshot = v.c.custom(p.key, "History", data);
            caption(
                    snapshot.slots.size()
                            + " slots · "
                            + v.c.name(snapshot.icon())
                            + " · "
                            + old.locks.size()
                            + " locks");
            row(
                    v.button(
                            "Restore this version",
                            () -> {
                                v.mark();
                                v.book.restore(v.c, p, version);
                                v.save();
                                v.notice = "Layout restored";
                                v.back();
                            }));
        }
    }
}
