package com.banktagpacks;

import com.google.gson.Gson;
import com.google.inject.Provides;

import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.ParamID;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.events.*;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemEquipmentStats;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStats;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import net.runelite.client.plugins.banktags.tabs.TabManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.BiConsumer;

import javax.inject.Inject;
import javax.swing.*;

@PluginDescriptor(
        name = "Bank Tag Packs",
        description = "Curated activity layouts and supplies for Bank Tags",
        tags = {"tags", "bank", "skilling", "layouts", "gear", "slayer"})
@PluginDependency(BankTagsPlugin.class)
public final class BankTagPacksPlugin extends Plugin {
    private static final Logger LOG = LoggerFactory.getLogger(BankTagPacksPlugin.class);
    private static final String GROUP = "banktagpacks";
    @Inject private Client client;
    @Inject private ClientThread thread;
    @Inject private ClientToolbar toolbar;
    @Inject private ConfigManager config;
    @Inject private ItemManager items;
    @Inject private BankTagsService service;
    @Inject private TagManager tags;
    @Inject private LayoutManager layouts;
    @Inject private ScheduledExecutorService executor;
    @Inject private Gson gson;
    @Inject private BankTagPacksConfig preferences;
    @Inject private TabManager tabs;
    @Inject private net.runelite.client.ui.overlay.OverlayManager overlayManager;
    @Inject private PackOverlay marks;

    void markers(PackOverlay.Snapshot snapshot) {
        marks.state = snapshot;
    }

    @Provides
    BankTagPacksConfig provideConfig(ConfigManager manager) {
        return manager.getConfig(BankTagPacksConfig.class);
    }

    private volatile LibraryPanel panel;
    private volatile Set<Integer> gearIds = Collections.emptySet();
    private volatile int generation;
    private NavigationButton navigation;
    private volatile Map<String, String> pins = Collections.emptyMap();
    private volatile boolean showChest = true;
    private boolean dirty, tagsDirty;
    private static final int[] RUNE_TYPES = {
        VarbitID.RUNE_POUCH_TYPE_1,
        VarbitID.RUNE_POUCH_TYPE_2,
        VarbitID.RUNE_POUCH_TYPE_3,
        VarbitID.RUNE_POUCH_TYPE_4
    };
    private static final int[] RUNE_COUNTS = {
        VarbitID.RUNE_POUCH_QUANTITY_1,
        VarbitID.RUNE_POUCH_QUANTITY_2,
        VarbitID.RUNE_POUCH_QUANTITY_3,
        VarbitID.RUNE_POUCH_QUANTITY_4
    };
    private Widget chest;
    private Planner.Stock previous = new Planner.Stock();

    @Override
    protected void startUp() {
        overlayManager.add(marks);
        int epoch = ++generation;
        executor.execute(
                () -> {
                    try {
                        Catalog catalog = new Catalog();
                        Planner planner = new Planner(catalog);
                        Set<Integer> gear = new HashSet<>();
                        catalog.guides.values().forEach(g -> gear.add(g.gear));
                        for (Catalog.Pack pack : catalog.all.values())
                            for (Catalog.Slot slot : pack.slots)
                                if (slot.gear()) gear.addAll(slot.choices);
                        SwingUtilities.invokeLater(
                                () -> {
                                    if (generation != epoch) return;
                                    gearIds = Set.copyOf(gear);
                                    LibraryPanel view =
                                            new LibraryPanel(this, catalog, planner, gson);
                                    panel = view;
                                    navigation =
                                            NavigationButton.builder()
                                                    .tooltip("Bank Tag Packs")
                                                    .icon(icon())
                                                    .panel(view)
                                                    .priority(6)
                                                    .build();
                                    toolbar.addNavigation(navigation);
                                    view.profile(config.getRSProfileKey());
                                    view.settingsChanged();
                                    thread.invokeLater(() -> dirty = true);
                                });
                    } catch (IOException ex) {
                        LOG.error("Bank Tag Packs could not read the bundled catalog", ex);
                    }
                });
    }

    @Override
    protected void shutDown() {
        ++generation;
        overlayManager.remove(marks);
        marks.state = null;
        LibraryPanel view = panel;
        panel = null;
        if (navigation != null) toolbar.removeNavigation(navigation);
        navigation = null;
        if (view != null) SwingUtilities.invokeLater(view::dispose);
        thread.invokeLater(
                () -> {
                    removeChest();
                    previous = new Planner.Stock();
                    pins = Collections.emptyMap();
                });
    }

    static BufferedImage icon() {
        return ImageUtil.loadImageResource(BankTagPacksPlugin.class, "toolbar.png");
    }

    void settings(Book book, boolean firstLoad, boolean existing) {
        if (firstLoad) Preferences.migrate(config, book, existing);
        Preferences.load(book, preferences);
    }

    void gallery(Book.Gallery gallery) {
        config.setConfiguration(GROUP, "gallery", gallery);
    }

    void scope(Book.Scope scope) {
        config.setConfiguration(GROUP, "scope", scope);
    }

    @Subscribe
    public void onConfigChanged(ConfigChanged e) {
        if (BankTagsPlugin.CONFIG_GROUP.equals(e.getGroup())
                && (BankTagsPlugin.TAG_TABS_CONFIG.equals(e.getKey())
                        || e.getKey().startsWith("item_"))) {
            thread.invokeLater(
                    () -> {
                        dirty = true;
                        tagsDirty = true;
                    });
        }
        if (!GROUP.equals(e.getGroup()) || e.getProfile() != null || "migrated".equals(e.getKey()))
            return;
        SwingUtilities.invokeLater(
                () -> {
                    if (panel != null) panel.settingsChanged();
                });
    }

    void picture(JLabel label, int item) {
        items.getImage(item).addTo(label);
    }

    String read(String profile, String key) {
        if (profile == null) return null;
        return config.getConfiguration(GROUP, profile, key);
    }

    boolean write(String profile, String key, String json) {
        if (profile == null || !Objects.equals(config.getRSProfileKey(), profile)) return false;
        config.setConfiguration(GROUP, profile, key, json);
        return true;
    }

    void shortcuts(Map<String, String> names, boolean show) {
        pins = Collections.unmodifiableMap(new LinkedHashMap<>(names));
        showChest = show;
        thread.invokeLater(
                () -> {
                    if (panel != null) ensureChest();
                });
    }

    private boolean atBank() {
        Widget bank = client.getWidget(InterfaceID.Bankmain.ITEMS);
        return bank != null
                && !bank.isHidden()
                && client.getItemContainer(InventoryID.BANK) != null;
    }

    private void ensureChest() {
        if (!showChest || !atBank()) {
            removeChest();
            return;
        }
        Widget root = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
        if (root == null) return;
        if (chest != null && root.getChild(chest.getIndex()) == chest) return;
        chest = root.createChild(-1, WidgetType.GRAPHIC);
        chest.setOriginalWidth(20).setOriginalHeight(18).setOriginalX(42).setOriginalY(5);
        chest.setItemId(ItemID.PATTERN_FRUIT_BLAST_DUMMY).setItemQuantity(-1).setBorderType(1);
        chest.setName("Bank Tag Packs");
        chest.setAction(0, "Browse packs");
        chest.setHasListener(true);
        chest.setOnOpListener((JavaScriptCallback) event -> expanded());
        chest.revalidate();
    }

    private void removeChest() {
        if (chest != null) {
            chest.clearActions();
            chest.setOnOpListener((Object[]) null);
            chest.setHasListener(false);
            chest.setHidden(true);
            Widget root = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
            if (root != null && root.getChildren() != null) {
                Widget[] children = root.getChildren();
                int i = children.length - 1;
                if (i >= 0 && children[i] == chest) root.setChildren(Arrays.copyOf(children, i));
            }
            chest = null;
        }
    }

    private void expanded() {
        SwingUtilities.invokeLater(
                () -> {
                    if (panel != null && navigation != null) {
                        toolbar.openPanel(navigation);
                        panel.go(0);
                    }
                });
    }

    @Subscribe
    public void onMenuEntryAdded(MenuEntryAdded e) {
        if (e.getActionParam1() != InterfaceID.Bankmain.ITEMS_CONTAINER
                || !"New tag tab".equals(e.getOption())) return;
        if (showChest)
            client.getMenu()
                    .createMenuEntry(0)
                    .setOption("Browse packs")
                    .setType(MenuAction.RUNELITE)
                    .onClick(x -> expanded());
        if (pins.isEmpty()) return;
        net.runelite.api.Menu menu =
                client.getMenu()
                        .createMenuEntry(0)
                        .setOption("Pinned packs")
                        .setType(MenuAction.RUNELITE)
                        .createSubMenu();
        pins.forEach(
                (key, label) ->
                        menu.createMenuEntry(-1)
                                .setOption(label)
                                .setType(MenuAction.RUNELITE)
                                .onClick(
                                        x ->
                                                SwingUtilities.invokeLater(
                                                        () -> {
                                                            if (panel != null) panel.openKey(key);
                                                        })));
    }

    @Subscribe
    public void onRuneScapeProfileChanged(RuneScapeProfileChanged e) {
        thread.invokeLater(
                () -> {
                    previous = new Planner.Stock();
                    marks.state = null;
                    dirty = true;
                    SwingUtilities.invokeLater(
                            () -> {
                                if (panel != null) panel.profile(config.getRSProfileKey());
                            });
                });
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged e) {
        if (e.getGameState() == GameState.LOGIN_SCREEN || e.getGameState() == GameState.HOPPING) {
            removeChest();
            marks.state = null;
            previous = new Planner.Stock();
            SwingUtilities.invokeLater(
                    () -> {
                        if (panel != null) panel.profile(null);
                    });
        }
        if (e.getGameState() == GameState.LOGGED_IN) {
            dirty = true;
            SwingUtilities.invokeLater(
                    () -> {
                        if (panel != null) panel.profile(config.getRSProfileKey());
                    });
        }
    }

    @Subscribe
    public void onItemContainerChanged(ItemContainerChanged e) {
        int id = e.getContainerId();
        if (id == InventoryID.BANK || id == InventoryID.INV || id == InventoryID.WORN) dirty = true;
    }

    @Subscribe
    public void onVarbitChanged(VarbitChanged event) {
        int varp = event.getVarpId();
        if (varp == VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO
                || varp == VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO_AMOUNT) dirty = true;
        for (int i = 0; i < RUNE_TYPES.length; i++)
            if (event.getVarbitId() == RUNE_TYPES[i] || event.getVarbitId() == RUNE_COUNTS[i])
                dirty = true;
    }

    @Subscribe
    public void onWidgetLoaded(WidgetLoaded e) {
        if (e.getGroupId() == InterfaceID.BANKMAIN) dirty = true;
    }

    @Subscribe(priority = 10)
    public void onWidgetClosed(WidgetClosed e) {
        if (e.getGroupId() == InterfaceID.BANKMAIN && e.isUnload()) {
            removeChest();
            dirty = true;
        }
    }

    @Subscribe
    public void onClientTick(ClientTick e) {
        if (panel == null || client.getGameState() != GameState.LOGGED_IN) return;
        if (!dirty
                && (!previous.open
                        || java.util.Objects.equals(previous.activeTag, service.getActiveTag())))
            return;
        dirty = false;
        ensureChest();
        Planner.Stock snapshot = new Planner.Stock();
        snapshot.open = atBank();
        snapshot.known = snapshot.open || previous.known;
        if (snapshot.open) {
            snapshot.activeTag = service.getActiveTag();
            readContainer(snapshot, InventoryID.BANK, snapshot.bank);
            for (int id : snapshot.bank.keySet()) {
                boolean untagged =
                        previous.open && !tagsDirty && previous.bank.containsKey(id)
                                ? previous.untagged.contains(id)
                                : !NativeTabs.tagged(config, items.canonicalize(id));
                if (untagged) snapshot.untagged.add(id);
            }
            tagsDirty = false;
            if (!previous.open) {
                for (Quest quest : new HashSet<>(Discovery.QUESTS.values())) {
                    QuestState state = quest.getState(client);
                    if (state == QuestState.FINISHED) snapshot.completed.add(quest);
                    else if (state != null) snapshot.unfinished.add(quest);
                }
            }
            String savedTabs =
                    config.getConfiguration(
                            BankTagsPlugin.CONFIG_GROUP, BankTagsPlugin.TAG_TABS_CONFIG);
            if (savedTabs != null) {
                for (String tag : Text.fromCSV(savedTabs)) snapshot.tabs.add(Text.standardize(tag));
            }
            // Reserve correct equipment cells for missing items in a fixed layout too.
            for (int id : gearIds) {
                if (snapshot.equipment.containsKey(id)) continue;
                if (previous.equipment.containsKey(id)) {
                    snapshot.equipment.put(id, previous.equipment.get(id));
                    if (previous.twoHanded.contains(id)) snapshot.twoHanded.add(id);
                    continue;
                }
                ItemStats info = items.getItemStats(id);
                if (info == null || info.getEquipment() == null) continue;
                snapshot.equipment.put(id, info.getEquipment().getSlot());
                if (info.getEquipment().isTwoHanded()) snapshot.twoHanded.add(id);
            }
        } else {
            snapshot.bank.putAll(previous.bank);
            snapshot.equipment.putAll(previous.equipment);
            snapshot.twoHanded.addAll(previous.twoHanded);
            snapshot.members.addAll(previous.members);
            snapshot.prices.putAll(previous.prices);
            snapshot.stats.putAll(previous.stats);
            snapshot.empty.addAll(previous.empty);
            snapshot.untagged.addAll(previous.untagged);
        }
        if (!snapshot.open || previous.open) {
            snapshot.unfinished.addAll(previous.unfinished);
            snapshot.completed.addAll(previous.completed);
        }
        readContainer(snapshot, InventoryID.INV, snapshot.bag);
        readContainer(snapshot, InventoryID.WORN, snapshot.worn);
        readCarriedSupplies(snapshot);
        int skills = client.getRealSkillLevels().length;
        for (Skill skill : Skill.values())
            if (skill.ordinal() < skills)
                snapshot.levels.put(skill.getName(), client.getRealSkillLevel(skill));
        previous = snapshot;
        String profile = config.getRSProfileKey();
        SwingUtilities.invokeLater(
                () -> {
                    if (panel != null && Objects.equals(profile, config.getRSProfileKey()))
                        panel.update(profile, snapshot);
                });
    }

    // Only count container contents when that container is actually carried.
    private void readCarriedSupplies(Planner.Stock snapshot) {
        int capacity = 0;
        boolean quiver = false;
        for (int item : snapshot.bag.keySet()) {
            int base = items.canonicalize(item);
            if (base == ItemID.DIVINE_RUNE_POUCH
                    || item == ItemID.DIVINE_RUNE_POUCH
                    || item == ItemID.DIVINE_RUNE_POUCH_TROUVER) capacity = 4;
            if (base == ItemID.BH_RUNE_POUCH
                    || item == ItemID.BH_RUNE_POUCH
                    || item == ItemID.BH_RUNE_POUCH_TROUVER) capacity = Math.max(capacity, 3);
            if (items.getItemComposition(item).getIntValue(ParamID.QUIVER_AMMO_AVAILABLE) == 1)
                quiver = true;
        }
        if (capacity > 0) {
            EnumComposition mapping = client.getEnum(EnumID.RUNEPOUCH_RUNE);
            for (int i = 0; i < capacity; i++) {
                int rune = client.getVarbitValue(RUNE_TYPES[i]);
                int qty = client.getVarbitValue(RUNE_COUNTS[i]);
                if (rune > 0 && qty > 0) {
                    int id = mapping.getIntValue(rune);
                    if (id > 0) snapshot.container.put(id, qty);
                }
            }
        }
        for (int id : snapshot.worn.keySet())
            if (items.getItemComposition(id).getIntValue(ParamID.QUIVER_AMMO_AVAILABLE) == 1)
                quiver = true;
        if (quiver) {
            int ammo = client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO);
            int qty = client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO_AMOUNT);
            if (ammo > 0 && qty > 0) snapshot.container.put(ammo, qty);
        }
    }

    private void readContainer(Planner.Stock s, int type, Map<Integer, Integer> out) {
        ItemContainer container = client.getItemContainer(type);
        if (container == null) return;
        for (Item item : container.getItems()) {
            int id = item.getId();
            if (id <= 0 || id == ItemID.BANK_FILLER || id == ItemID.BLANKOBJECT) continue;
            ItemComposition def = items.getItemComposition(id);
            if (def.getPlaceholderTemplateId() != -1) {
                if (type == InventoryID.BANK) s.empty.add(def.getPlaceholderId());
                continue;
            }
            if (item.getQuantity() <= 0) continue;
            if (def.isMembers()) s.members.add(id);
            out.merge(
                    id,
                    item.getQuantity(),
                    (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
            if (previous.stats.containsKey(id) && previous.open && s.open) {
                s.prices.put(id, previous.prices.get(id));
                s.equipment.put(id, previous.equipment.get(id));
                s.stats.put(id, previous.stats.get(id));
                if (previous.twoHanded.contains(id)) s.twoHanded.add(id);
                continue;
            }
            s.prices.put(id, items.getItemPrice(id));
            ItemStats stats = items.getItemStats(id);
            if (stats != null && stats.getEquipment() != null) {
                ItemEquipmentStats eq = stats.getEquipment();
                s.equipment.put(id, eq.getSlot());
                s.stats.put(
                        id,
                        "Stab "
                                + eq.getAstab()
                                + " · Slash "
                                + eq.getAslash()
                                + " · Crush "
                                + eq.getAcrush()
                                + " · Str "
                                + eq.getStr()
                                + " · Range "
                                + eq.getArange()
                                + "/"
                                + eq.getRstr()
                                + " · Magic "
                                + eq.getAmagic()
                                + "/"
                                + eq.getMdmg()
                                + "% · Prayer "
                                + eq.getPrayer());
                if (stats.getEquipment().isTwoHanded()) s.twoHanded.add(id);
            }
        }
    }

    // Save via core Bank Tags only. Its normal tab click, drag, and close handlers take over.
    void install(
            LibraryPanel view,
            Book owner,
            String profile,
            String linked,
            String label,
            int icon,
            int[] grid,
            BiConsumer<String, String> done) {
        request(view, owner, profile, linked, label, icon, grid, null, done);
    }

    // A fill may only add required, already reserved cells. Never navigate away from the user's
    // active tab.
    void fill(
            LibraryPanel view,
            Book owner,
            String profile,
            Planner.Stock expectedStock,
            String name,
            int[] before,
            int[] after,
            BiConsumer<Boolean, String> done) {
        int epoch = generation;
        thread.invokeLater(
                () -> {
                    if (epoch != generation || view != panel || view.book != owner) return;
                    boolean ok = false;
                    String result = "Bank changed. Check My packs.";
                    if (profile != null
                            && profile.equals(config.getRSProfileKey())
                            && atBank()
                            && client.getGameState() == GameState.LOGGED_IN
                            && preferences.sync() == Book.Sync.FillEmpty
                            && expectedStock == previous
                            && before.length == after.length) {
                        try {
                            for (int i = 0; i < after.length; i++) {
                                if (before[i] == after[i]) continue;
                                if (before[i] != -1
                                        || after[i] <= 0
                                        || previous.bank(after[i]) <= 0)
                                    throw new IllegalStateException("No safe fill for this tab.");
                            }
                            NativeTabs bank = new NativeTabs(config, tabs, tags, layouts, service);
                            bank.revise(name, before, after, items);
                            ok = true;
                            result = "Filled empty cells · " + name;
                            if (name.equals(service.getActiveTag())) bank.show(name);
                        } catch (RuntimeException e) {
                            result =
                                    ok
                                            ? "Tab filled. Reopen to see changes."
                                            : "Tab unchanged · review " + name;
                            LOG.debug("Skipped automatic bank refresh", e);
                        }
                    }
                    boolean success = ok;
                    String message = result;
                    SwingUtilities.invokeLater(() -> done.accept(success, message));
                });
    }

    void request(
            LibraryPanel view,
            Book owner,
            String profile,
            String linked,
            String label,
            int icon,
            int[] grid,
            int[] expected,
            BiConsumer<String, String> done) {
        int epoch = generation;
        thread.invokeLater(
                () -> {
                    if (epoch != generation || view != panel || view.book != owner) return;
                    if (profile == null || !profile.equals(config.getRSProfileKey())) {
                        SwingUtilities.invokeLater(
                                () -> done.accept(null, "The character changed. Try again."));
                        return;
                    }
                    if (!atBank() || client.getGameState() != GameState.LOGGED_IN) {
                        SwingUtilities.invokeLater(
                                () -> done.accept(null, "Reopen your bank to add this tab."));
                        return;
                    }
                    NativeTabs bank = new NativeTabs(config, tabs, tags, layouts, service);
                    String installed = null;
                    String message;
                    try {
                        installed =
                                expected == null
                                        ? bank.install(linked, label, icon, grid)
                                        : bank.revise(linked, expected, grid, items);
                        client.setVarbit(VarbitID.BANK_CURRENTTAB, 0);
                        bank.show(installed);
                        message =
                                (expected != null
                                                ? "Updated "
                                                : installed.equals(linked) ? "Viewing " : "Added ")
                                        + installed;
                    } catch (RuntimeException ex) {
                        LOG.warn("Could not complete bank tab request", ex);
                        message =
                                installed != null
                                        ? "Tab saved. Reopen your bank to view it."
                                        : ex instanceof IllegalStateException
                                                ? ex.getMessage()
                                                : "Could not add the tab. Reopen the bank and try"
                                                        + " again.";
                    }
                    String name = installed;
                    String result = message;
                    SwingUtilities.invokeLater(() -> done.accept(name, result));
                });
    }
}
