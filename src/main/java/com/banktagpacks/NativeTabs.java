package com.banktagpacks;

import static net.runelite.client.plugins.banktags.BankTagsPlugin.*;

import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.banktags.*;
import net.runelite.client.plugins.banktags.tabs.*;
import net.runelite.client.util.Text;

import java.util.*;
import java.util.stream.Collectors;

/** Only called on the client thread with an open personal bank. */
final class NativeTabs {
    private final ConfigManager config;
    private final TabManager tabs;
    private final TagManager tags;
    private final LayoutManager layouts;
    private final BankTagsService service;

    NativeTabs(
            ConfigManager config,
            TabManager tabs,
            TagManager tags,
            LayoutManager layouts,
            BankTagsService service) {
        this.config = config;
        this.tabs = tabs;
        this.tags = tags;
        this.layouts = layouts;
        this.service = service;
    }

    static String title(String label) {
        String title =
                Text.standardize(label.replaceAll("[^A-Za-z0-9 '()+_-]", " "))
                        .replaceAll(" +", " ")
                        .trim();
        if (title.isEmpty() || title.equals("tagtabs")) title = "bank pack";
        return title.substring(0, Math.min(50, title.length())).trim();
    }

    static int[] positions(Planner.Plan plan) {
        int[] cells = new int[plan.cells.isEmpty() ? 0 : plan.cells.lastKey() + 1];
        Arrays.fill(cells, -1);
        // Keep holes, duplicate food, individual doses and saved drag positions.
        plan.grid.forEach((pos, item) -> cells[pos] = item);
        return cells;
    }

    private String availableName(String base) {
        // Bank Tags uses prefix searches. Avoid silently mixing two sets of items.
        Set<String> names = new HashSet<>();
        for (TagTab t : tabs.getTabs()) names.add(t.getTag());
        for (String key : config.getConfigurationKeys(CONFIG_GROUP + ".item_")) {
            String value =
                    config.getConfiguration(CONFIG_GROUP, key.substring(CONFIG_GROUP.length() + 1));
            if (value != null)
                for (String name : Text.fromCSV(value)) names.add(Text.standardize(name));
        }
        for (int i = 1; i <= 1000; i++) {
            String candidate = i == 1 ? base : i + " - " + base;
            boolean conflict =
                    names.stream()
                            .anyMatch(
                                    n ->
                                            !n.isEmpty()
                                                    && (candidate.startsWith(n)
                                                            || n.startsWith(candidate)));
            if (!conflict
                    && !tags.isHidden(candidate)
                    && config.getConfiguration(CONFIG_GROUP, TAG_ICON_PREFIX + candidate) == null
                    && config.getConfiguration(CONFIG_GROUP, TAG_LAYOUT_PREFIX + candidate) == null)
                return candidate;
        }
        throw new IllegalStateException("No free tag name. Change the pack title.");
    }

    void checkReady() {
        if (Boolean.FALSE.equals(config.getConfiguration(CONFIG_GROUP, "useTabs", Boolean.class)))
            throw new IllegalStateException("Turn on Use tag tabs in Bank Tags.");
        String csv = config.getConfiguration(CONFIG_GROUP, TAG_TABS_CONFIG);
        List<String> persisted =
                Text.fromCSV(csv == null ? "" : csv).stream()
                        .map(Text::standardize)
                        .distinct()
                        .collect(Collectors.toList());
        List<String> loaded =
                tabs.getTabs().stream().map(TagTab::getTag).collect(Collectors.toList());
        // TabManager.save serializes the entire list. Never save a partial list.
        if (!persisted.equals(loaded))
            throw new IllegalStateException(
                    "Bank Tags is still loading. Reopen the bank and try again.");
    }

    String install(String linked, String label, int icon, int[] cells) {
        checkReady();
        if (linked != null && tabs.find(linked) != null) return linked;
        Set<Integer> items =
                Arrays.stream(cells)
                        .filter(id -> id > 0)
                        .boxed()
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        if (items.isEmpty())
            throw new IllegalStateException("No matching bank items for this pack.");
        String name = availableName(title(label));
        TagTab tab = new TagTab();
        tab.setIconItemId(icon);
        tab.setTag(name);
        List<TagTab> current = tabs.getTabs();
        Integer offset = config.getConfiguration(CONFIG_GROUP, "position", Integer.class);
        int insert = Math.min(current.size(), Math.max(0, offset == null ? 0 : offset));
        try {
            for (int id : items) tags.addTag(id, name, false);
            layouts.saveLayout(new Layout(name, cells.clone()));
            tabs.add(tab);
            // Place the new tab at the visible scroll position without reordering older tabs.
            Collections.rotate(current.subList(insert, current.size()), 1);
            tabs.save();
            return name;
        } catch (RuntimeException ex) {
            // The name was unclaimed before this operation. Roll back only these new records.
            if (tabs.find(name) == tab) {
                tabs.remove(name);
                tabs.save();
            }
            layouts.removeLayout(name);
            for (int id : items) tags.removeTag(id, name);
            throw ex;
        }
    }

    static boolean tagged(ConfigManager config, int canonical) {
        int family = net.runelite.client.game.ItemVariationMapping.map(canonical);
        for (int id : new int[] {canonical, -family}) {
            String csv = config.getConfiguration(CONFIG_GROUP, "item_" + id);
            if (csv != null && !csv.isBlank()) return true;
        }
        return false;
    }

    private static Set<Integer> ids(int[] cells, net.runelite.client.game.ItemManager items) {
        return Arrays.stream(cells)
                .filter(v -> v > 0)
                .map(items::canonicalize)
                .boxed()
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Called only after review. Compare the live layout AND exact tag membership before writing.
     */
    String revise(
            String name,
            int[] expected,
            int[] proposed,
            net.runelite.client.game.ItemManager items) {
        checkReady();
        Layout actual = layouts.loadLayout(name);
        if (tabs.find(name) == null
                || actual == null
                || expected == null
                || !Arrays.equals(actual.getLayout(), expected))
            throw new IllegalStateException(
                    "Bank layout changed. Kept your edits. Add a copy instead.");
        Set<Integer> before = ids(expected, items), after = ids(proposed, items);
        if (after.isEmpty() || before.isEmpty())
            throw new IllegalStateException("Kept the original tab. No matching items.");
        Set<Integer> live = new HashSet<>();
        for (String key : config.getConfigurationKeys(CONFIG_GROUP + ".item_")) {
            String shortKey = key.substring(CONFIG_GROUP.length() + 1);
            String value = config.getConfiguration(CONFIG_GROUP, shortKey);
            if (value == null) continue;
            for (String tag : Text.fromCSV(value)) {
                String other = Text.standardize(tag);
                if (other.equals(name)) live.add(Integer.parseInt(shortKey.substring(5)));
                else if (other.startsWith(name))
                    throw new IllegalStateException("Overlapping bank tags. Kept your tab.");
            }
        }
        if (!live.equals(before))
            throw new IllegalStateException(
                    "Bank tags changed. Kept your edits. Add a copy instead.");
        Set<Integer> add = new LinkedHashSet<>(after), remove = new LinkedHashSet<>(before);
        add.removeAll(before);
        remove.removeAll(after);
        try {
            for (int id : add) tags.addTag(id, name, false);
            for (int id : remove) tags.removeTag(id, name);
            layouts.saveLayout(new Layout(name, proposed.clone()));
            return name;
        } catch (RuntimeException ex) {
            for (int id : add) tags.removeTag(id, name);
            for (int id : remove) tags.addTag(id, name, false);
            layouts.saveLayout(actual);
            throw ex;
        }
    }

    void show(String name) {
        service.openBankTag(
                name,
                BankTagsService.OPTION_ALLOW_MODIFICATIONS
                        | BankTagsService.OPTION_ITEMS_NOT_IN_LAYOUT_AT_BOTTOM);
    }
}
