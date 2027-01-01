package com.banktagpacks;

import com.google.gson.Gson;

import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.ParamID;
import net.runelite.api.ScriptID;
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
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ScheduledExecutorService;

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

    private volatile LibraryPanel panel;
    private volatile Set<Integer> gearIds = Collections.emptySet();
    private volatile int generation;
    private NavigationButton navigation;
    private volatile Map<String, String> pins = Collections.emptyMap();
    private volatile boolean showChest = true;
    private boolean dirty;
    private String tag;
    private Layout active;
    private int[] slots;
    private int[] thresholds;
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
    private boolean bankOnly;
    private final Set<Integer> filter = new HashSet<>();
    private Widget chest;
    private Planner.Stock previous = new Planner.Stock();

    @Override
    protected void startUp() {
        int epoch = ++generation;
        executor.execute(
                () -> {
                    try {
                        Catalog catalog = new Catalog();
                        Planner planner = new Planner(catalog);
                        Set<Integer> gear = new HashSet<>();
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
        LibraryPanel view = panel;
        panel = null;
        if (navigation != null) toolbar.removeNavigation(navigation);
        navigation = null;
        if (view != null) SwingUtilities.invokeLater(view::dispose);
        thread.invokeLater(
                () -> {
                    release(true);
                    removeChest();
                    previous = new Planner.Stock();
                    pins = Collections.emptyMap();
                });
    }

    private static BufferedImage icon() {
        BufferedImage image = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(0x211811));
        g.fillRoundRect(0, 2, 18, 15, 5, 5);
        g.setColor(new Color(0xebba65));
        g.fillRoundRect(1, 3, 16, 13, 4, 4);
        g.setColor(new Color(0x784326));
        g.fillRect(3, 5, 12, 9);
        g.setColor(new Color(0x35271e));
        g.fillRect(1, 8, 16, 2);
        g.setColor(new Color(0xffdc83));
        g.fillRect(7, 7, 4, 5);
        g.setColor(new Color(0x422e1e));
        g.fillRect(8, 8, 2, 2);
        g.dispose();
        return image;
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
        chest.setOriginalWidth(25).setOriginalHeight(22).setOriginalX(59).setOriginalY(3);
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
                    if (panel != null) panel.expand();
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
        Menu menu =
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
                    release(true);
                    previous = new Planner.Stock();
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
            release(true);
            removeChest();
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

    // Clear the temporary view before Bank Tags records the last tab at bank close.
    @Subscribe(priority = 10)
    public void onWidgetClosed(WidgetClosed e) {
        if (e.getGroupId() == InterfaceID.BANKMAIN && e.isUnload()) {
            release(true);
            removeChest();
            dirty = true;
        }
    }

    @Subscribe
    public void onClientTick(ClientTick e) {
        if (panel == null || client.getGameState() != GameState.LOGGED_IN) return;
        if (tag != null && service.getActiveLayout() != active) release(false);
        if (!dirty) return;
        dirty = false;
        ensureChest();
        Planner.Stock snapshot = new Planner.Stock();
        snapshot.open = atBank();
        snapshot.known = snapshot.open || previous.known;
        if (snapshot.open) {
            readContainer(snapshot, InventoryID.BANK, snapshot.bank);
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

    void closeView() {
        thread.invokeLater(() -> release(true));
    }

    private void release(boolean close) {
        if (tag == null) return;
        if (close && service.getActiveLayout() == active && tag.equals(service.getActiveTag()))
            service.closeBankTag();
        tags.unregisterTag(tag);
        filter.clear();
        tag = null;
        active = null;
        slots = null;
        thresholds = null;
    }

    // Pass an in-memory Layout to core Bank Tags. Never save another plugin's configuration.
    void open(String profile, String key, int[] grid, boolean strict, int[] minimum) {
        thread.invokeLater(
                () -> {
                    if (panel == null
                            || !Objects.equals(profile, config.getRSProfileKey())
                            || !atBank()) return;
                    if (!(service instanceof BankTagsPlugin)) return;
                    release(false);
                    String name = "btp " + key;
                    if (!tags.getItemsForTag(name).isEmpty() || layouts.loadLayout(name) != null)
                        name = "btp " + UUID.randomUUID();
                    tag = name;
                    slots = grid.clone();
                    thresholds = minimum.clone();
                    bankOnly = strict;
                    active = new Layout(tag);
                    updateLayout();
                    tags.registerTag(tag, filter::contains);
                    ((BankTagsPlugin) service)
                            .openTag(tag, active, BankTagsService.OPTION_HIDE_TAG_NAME);
                });
    }

    @Subscribe(priority = 10)
    public void onScriptPreFired(ScriptPreFired e) {
        if (active != null
                && service.getActiveLayout() == active
                && (e.getScriptId() == ScriptID.BANKMAIN_BUILD
                        || e.getScriptId() == ScriptID.BANKMAIN_FINISHBUILDING)) updateLayout();
    }

    private void updateLayout() {
        ItemContainer bank = client.getItemContainer(InventoryID.BANK);
        if (bank == null || active == null) return;
        applyLayout(active, filter, slots, bankOnly, bank.getItems(), thresholds);
    }

    static void applyLayout(
            Layout active, Set<Integer> filter, int[] slots, boolean bankOnly, Item[] bankItems) {
        applyLayout(active, filter, slots, bankOnly, bankItems, null);
    }

    static void applyLayout(
            Layout active,
            Set<Integer> filter,
            int[] slots,
            boolean bankOnly,
            Item[] bankItems,
            int[] thresholds) {
        filter.clear();
        if (active.size() != slots.length) active.resize(slots.length);
        Map<Integer, Integer> present = new HashMap<>();
        for (Item item : bankItems)
            if (item.getQuantity() > 0) present.put(item.getId(), item.getQuantity());
        for (int i = 0; i < slots.length; i++) {
            int item = slots[i];
            int need = thresholds == null ? 1 : Math.max(1, thresholds[i]);
            if (item > 0 && (!bankOnly || present.getOrDefault(item, 0) >= need)) {
                active.setItemAtPos(item, i);
                filter.add(item);
            } else active.removeItemAtPos(i);
        }
    }
}
