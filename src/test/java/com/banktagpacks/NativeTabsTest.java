package com.banktagpacks;

import static net.runelite.client.plugins.banktags.BankTagsPlugin.*;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.google.inject.Guice;
import com.google.inject.Injector;

import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.ScriptID;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.chatbox.ChatboxPanelManager;
import net.runelite.client.plugins.bank.BankSearch;
import net.runelite.client.plugins.banktags.*;
import net.runelite.client.plugins.banktags.tabs.*;

import org.junit.*;

import java.util.*;
import java.util.stream.Collectors;

/** Real RuneLite managers, two plugin injectors and an isolated in-memory configuration. */
public class NativeTabsTest {
    final Map<String, String> store = new HashMap<>();
    final Client client = mock(Client.class);
    final BankTagsPlugin core = mock(BankTagsPlugin.class);
    final ItemManager items = mock(ItemManager.class);
    ConfigManager config;
    TabManager tabs;
    TagManager tags;
    LayoutManager layouts;
    NativeTabs bank;

    @Before
    public void setup() {
        config =
                mock(
                        ConfigManager.class,
                        call -> {
                            Object[] args = call.getArguments();
                            String key = args.length < 2 ? "" : args[0] + "." + args[1];
                            if (args.length >= 3
                                    && "banktagpacks".equals(args[0])
                                    && "fixture".equals(args[1])) key += "." + args[2];
                            switch (call.getMethod().getName()) {
                                case "getConfigurationKeys":
                                    return store.keySet().stream()
                                            .filter(k -> k.startsWith((String) args[0]))
                                            .collect(Collectors.toList());
                                case "getConfiguration":
                                    String value = store.get(key);
                                    if (args.length == 3 && value != null) {
                                        if (args[2] == Integer.class) return Integer.valueOf(value);
                                        if (args[2] == Boolean.class) return Boolean.valueOf(value);
                                    }
                                    return value;
                                case "setConfiguration":
                                    store.put(key, args[args.length - 1].toString());
                                    return null;
                                case "unsetConfiguration":
                                    store.remove(key);
                                    return null;
                                default:
                                    return RETURNS_DEFAULTS.answer(call);
                            }
                        });
        when(items.canonicalize(anyInt())).thenAnswer(call -> call.getArgument(0));
        Injector parent =
                Guice.createInjector(
                        b -> {
                            b.bind(ConfigManager.class).toProvider(() -> config);
                            b.bind(ItemManager.class).toProvider(() -> items);
                            b.bind(Client.class).toProvider(() -> client);
                            b.bind(BankSearch.class).toProvider(() -> mock(BankSearch.class));
                            b.bind(ChatboxPanelManager.class)
                                    .toProvider(() -> mock(ChatboxPanelManager.class));
                            b.bind(ChatMessageManager.class)
                                    .toProvider(() -> mock(ChatMessageManager.class));
                            b.bind(EventBus.class).toProvider(() -> mock(EventBus.class));
                        });
        Injector bankPlugin =
                parent.createChildInjector(
                        b -> {
                            b.bind(BankTagsPlugin.class).toProvider(() -> core);
                            b.bind(TagManager.class);
                        });
        tabs = bankPlugin.getInstance(TabManager.class);
        tags = bankPlugin.getInstance(TagManager.class);
        layouts = bankPlugin.getInstance(LayoutManager.class);
        TabManager shared = parent.createChildInjector().getInstance(TabManager.class);
        assertSame("The live manager must be shared across plugins", tabs, shared);
        bank = new NativeTabs(config, shared, tags, layouts, core);
    }

    @Test
    public void savesOneTabAndReopensWithoutReplacingPlayerEdits() {
        String name =
                bank.install(
                        null, "Nex · Crossbow mass", 26374, new int[] {-1, 26374, -1, 385, 385});
        assertEquals("nex crossbow mass", name);
        assertEquals(name, store.get(CONFIG_GROUP + "." + TAG_TABS_CONFIG));
        assertEquals("26374", store.get(CONFIG_GROUP + "." + TAG_ICON_PREFIX + name));
        assertEquals(Set.of(385, 26374), new HashSet<>(tags.getItemsForTag(name)));
        assertArrayEquals(
                new int[] {-1, 26374, -1, 385, 385}, layouts.loadLayout(name).getLayout());
        layouts.saveLayout(new Layout(name, new int[] {385, -1, 26374}));
        assertEquals(name, bank.install(name, name, 385, new int[0]));
        assertEquals(1, tabs.getTabs().size());
        assertArrayEquals(new int[] {385, -1, 26374}, layouts.loadLayout(name).getLayout());
        bank.show(name);
        verify(core)
                .openBankTag(
                        name,
                        BankTagsService.OPTION_ALLOW_MODIFICATIONS
                                | BankTagsService.OPTION_ITEMS_NOT_IN_LAYOUT_AT_BOTTOM);
    }

    @Test
    public void existingNamesOrPrefixesAndTagOnlyRecordsArePreserved() {
        String first = bank.install(null, "Nex", 385, new int[] {385});
        tags.addTag(385, "fishing gear", false);
        String second = bank.install(null, "Nex · Crossbow mass", 952, new int[] {952});
        String third = bank.install(null, "Fishing", 952, new int[] {952});
        assertFalse(second.startsWith(first));
        assertFalse("fishing gear".startsWith(third));
        assertEquals(List.of(385), tags.getItemsForTag("fishing gear"));
        assertEquals(List.of(385), tags.getItemsForTag(first));
        assertEquals(List.of(952), tags.getItemsForTag(second));
        assertEquals(
                String.join(",", third, second, first),
                store.get(CONFIG_GROUP + "." + TAG_TABS_CONFIG));
        assertArrayEquals(new int[] {385}, layouts.loadLayout(first).getLayout());
    }

    @Test
    public void refusesUnloadedTabsDisabledTabsAndEmptyLayoutsWithoutChanges() {
        assertThrows(
                IllegalStateException.class, () -> bank.install(null, "Fish", 385, new int[] {-1}));
        assertTrue(store.isEmpty());
        store.put("banktags.useTabs", "false");
        assertThrows(
                IllegalStateException.class,
                () -> bank.install(null, "Fish", 385, new int[] {385}));
        assertEquals(1, store.size());
        store.put("banktags.useTabs", "true");
        store.put("banktags.tagtabs", "mine");
        Map<String, String> before = new HashMap<>(store);
        assertThrows(
                IllegalStateException.class,
                () -> bank.install(null, "Fish", 385, new int[] {385}));
        assertEquals(before, store);
    }

    @Test
    public void namesRejectMarkupReservedTagsAndSeparators() {
        assertEquals("bank pack", NativeTabs.title("tagtabs"));
        assertEquals("bank pack", NativeTabs.title("☃"));
        assertEquals("a b c d e", NativeTabs.title("A/B:C,D<>E*"));
        assertEquals(50, NativeTabs.title("n".repeat(60)).length());
    }

    static Planner.Stock nexStock(Catalog.Pack pack) {
        Planner.Stock s = new Planner.Stock();
        s.open = s.known = true;
        int[] equipment = {3, 0, 1, 2, 13, 4, 5, 7, 9, 10, 12};
        int i = 0;
        for (Catalog.Slot slot : pack.slots) {
            if (slot.store()) continue;
            int id = slot.choices.get(0);
            s.bank.put(id, slot.amount);
            if (slot.gear()) s.equipment.put(id, equipment[i++]);
        }
        return s;
    }

    /** Run core's finish-building script handler against deliberately unordered bank widgets. */
    int[][] render(Planner.Stock stock, String name) {
        Layout saved = layouts.loadLayout(name);
        when(core.getActiveLayout()).thenReturn(saved);
        when(core.getActiveBankTag()).thenReturn(id -> true);
        ItemContainer container = mock(ItemContainer.class);
        when(client.getItemContainer(InventoryID.BANK)).thenReturn(container);
        when(container.count(anyInt())).thenAnswer(c -> stock.bank(c.getArgument(0)));
        Widget layer = mock(Widget.class);
        when(client.getWidget(InterfaceID.Bankmain.ITEMS)).thenReturn(layer);
        ItemComposition def = mock(ItemComposition.class);
        when(def.getPlaceholderId()).thenReturn(-1);
        when(def.getPlaceholderTemplateId()).thenReturn(-1);
        when(client.getItemDefinition(anyInt())).thenReturn(def);
        when(items.getItemComposition(anyInt())).thenReturn(def);
        List<Integer> unordered = tags.getItemsForTag(name);
        Collections.sort(unordered);
        Widget[] children = new Widget[Math.max(100, saved.size())];
        int[][] drawn = new int[children.length][3];
        for (int i = 0; i < children.length; i++) {
            int[] cell = drawn[i];
            cell[0] = i < unordered.size() ? unordered.get(i) : -1;
            children[i] =
                    mock(
                            Widget.class,
                            call -> {
                                switch (call.getMethod().getName()) {
                                    case "getItemId":
                                        return cell[0];
                                    case "getOriginalWidth":
                                        return BANK_ITEM_WIDTH;
                                    case "getOriginalHeight":
                                        return BANK_ITEM_HEIGHT;
                                    case "setItemId":
                                        cell[0] = call.getArgument(0);
                                        break;
                                    case "setOriginalX":
                                        cell[1] = call.getArgument(0);
                                        break;
                                    case "setOriginalY":
                                        cell[2] = call.getArgument(0);
                                        break;
                                }
                                return RETURNS_SELF.answer(call);
                            });
        }
        when(container.size()).thenReturn(children.length);
        when(layer.getChildren()).thenReturn(children);
        when(layer.getChild(anyInt()))
                .thenAnswer(
                        c -> {
                            int i = c.getArgument(0);
                            return i < children.length ? children[i] : null;
                        });
        layouts.onScriptPreFired(new ScriptPreFired(ScriptID.BANKMAIN_FINISHBUILDING));
        return drawn;
    }

    @Test
    public void coreRebuildRestoresNexWornGearAndFourBySevenBag() throws Exception {
        Catalog c = new Catalog();
        Catalog.Pack p = c.all.get("b-nex");
        Book b = new Book();
        b.index(c);
        Planner.Stock stock = nexStock(p);
        Planner.Plan plan = new Planner(c).plan(p, b, stock);
        assertEquals(28, plan.inventory);
        String name = bank.install(null, p.label(), p.icon(), NativeTabs.positions(plan));
        int[][] drawn = render(stock, name);
        assertEquals(26374, drawn[16][0]);
        assertEquals(27235, drawn[1][0]);
        assertEquals(21000, drawn[18][0]);
        assertEquals(21946, drawn[2][0]);
        for (int i = 0; i < 56; ++i) {
            if (i % 8 >= 4) assertTrue("Empty inventory cell " + i, drawn[i][0] > 0);
            assertEquals(plan.grid.getOrDefault(i, -1).intValue(), drawn[i][0]);
            assertEquals(BANK_ITEM_START_X + 48 * (i % 8), drawn[i][1]);
            assertEquals(36 * (i / 8), drawn[i][2]);
        }
    }

    @Test
    public void insertionUsesTheVisibleScrollOffsetAndKeepsExistingOrder() {
        String first = bank.install(null, "Fishing", 385, new int[] {385});
        String second = bank.install(null, "Clues", 952, new int[] {952});
        store.put("banktags.position", "1");
        String third = bank.install(null, "Nex", 26374, new int[] {26374});
        assertEquals(String.join(",", second, third, first), store.get("banktags.tagtabs"));
        assertEquals(26374, tabs.getTabs().get(1).getIconItemId());
        assertEquals(List.of(952), tags.getItemsForTag(second));
    }

    @Test
    public void rollbackRemovesOnlyNewRecordsOnFailure() {
        bank.install(null, "Fishing", 385, new int[] {385});
        Map<String, String> before = new HashMap<>(store);
        LayoutManager faulty = spy(layouts);
        doThrow(new IllegalStateException("Cannot save")).when(faulty).saveLayout(any());
        NativeTabs failing = new NativeTabs(config, tabs, tags, faulty, core);
        assertThrows(
                IllegalStateException.class,
                () -> failing.install(null, "Supplies", 952, new int[] {385, 952}));
        assertEquals(before, store);
        assertEquals(1, tabs.getTabs().size());
    }

    @Test
    public void nativeDefaultsRespectPackOverridesAndTheOldProfileMigratesOnce() throws Exception {
        Book b = new Book();
        b.iconSize = 32;
        b.mode = Book.Mode.Personal;
        Preferences.migrate(config, b, true);
        assertEquals("32", store.get("banktagpacks.iconSize"));
        b.iconSize = 16;
        Preferences.migrate(config, b, true);
        assertEquals("32", store.get("banktagpacks.iconSize"));
        Catalog.Pack p = new Catalog().all.get("b-nex");
        b.change(p).mode = Book.Mode.Best;
        Preferences.load(
                b,
                new BankTagPacksConfig() {
                    @Override
                    public Book.Mode mode() {
                        return Book.Mode.Owned;
                    }

                    @Override
                    public boolean showReady() {
                        return false;
                    }
                });
        assertFalse(b.showReady);
        assertEquals(Book.Mode.Owned, b.mode);
        assertEquals(Book.Mode.Best, b.mode(p));
    }

    @Test
    public void approvedUpdatePreservesOtherTagsAndIcon() {
        int[] a = {385, -1, 26374, 385}, b = {26374, -1, 13441, 13441};
        String name = bank.install(null, "Crossbow", 26374, a);
        tags.addTag(385, "fishing", false);
        bank.revise(name, a, b, items);
        assertArrayEquals(b, layouts.loadLayout(name).getLayout());
        assertEquals(List.of(385), tags.getItemsForTag("fishing"));
        assertEquals(Set.of(26374, 13441), new HashSet<>(tags.getItemsForTag(name)));
        assertEquals(1, tabs.getTabs().size());
        assertEquals(26374, tabs.find(name).getIconItemId());
    }

    @Test
    public void rejectPlayerLayoutOrMembershipChangeAndOlderLinks() {
        int[] a = {385, 26374}, b = {26374, 13441};
        String name = bank.install(null, "Crossbow", 26374, a);
        assertThrows(IllegalStateException.class, () -> bank.revise(name, null, b, items));
        tags.addTag(4151, name, false);
        Map<String, String> edited = new HashMap<>(store);
        assertThrows(IllegalStateException.class, () -> bank.revise(name, a, b, items));
        assertEquals(edited, store);
        tags.removeTag(4151, name);
        layouts.saveLayout(new Layout(name, new int[] {26374, 385}));
        Map<String, String> moved = new HashMap<>(store);
        assertThrows(IllegalStateException.class, () -> bank.revise(name, a, b, items));
        assertEquals(moved, store);
    }

    @Test
    public void reviewRespectsBothExactAndVariationTags() {
        assertFalse(NativeTabs.tagged(config, 385));
        tags.addTag(385, "fish", false);
        assertTrue(NativeTabs.tagged(config, 385));
        tags.addTag(139, "potion", true);
        assertTrue(NativeTabs.tagged(config, 139));
    }

    @Test
    public void failureWhileSavingRevisedLayoutRestoresItemTags() {
        int[] prior = {385, 26374};
        String tag = bank.install(null, "Morning trip", 385, prior);
        Map<String, String> backup = new HashMap<>(store);
        LayoutManager faulty = spy(layouts);
        doThrow(new IllegalStateException("failed"))
                .doCallRealMethod()
                .when(faulty)
                .saveLayout(any());
        NativeTabs failure = new NativeTabs(config, tabs, tags, faulty, core);
        assertThrows(
                IllegalStateException.class,
                () -> failure.revise(tag, prior, new int[] {26374, 4151}, items));
        assertEquals(backup, store);
    }

    @Test
    public void coreRebuildRestoresVorkathAndRaidWidgets() throws Exception {
        Catalog c = new Catalog();
        Book b = new Book();
        b.index(c);
        for (String key : List.of("b-vorkath", "b-toa")) {
            Catalog.Pack p = c.all.get(key);
            Planner.Stock s = new Planner.Stock();
            s.known = s.open = true;
            int[] slots =
                    key.equals("b-toa")
                            ? new int[] {3, 0, 1, 2, 13, 4, 7, 9, 10, 12}
                            : new int[] {3, 0, 1, 2, 4, 5, 7, 9, 10, 12};
            int i = 0;
            for (Catalog.Slot slot : p.slots) {
                if (slot.store()) continue;
                int id = slot.choices.get(0);
                s.bank.put(id, slot.amount);
                if (slot.gear()) s.equipment.put(id, slots[i++]);
            }
            Planner.Plan plan = new Planner(c).plan(p, b, s);
            assertEquals(28, plan.inventory);
            String name = bank.install(null, p.label(), p.icon(), NativeTabs.positions(plan));
            int[][] drawn = render(s, name);
            for (int pos = 0; pos < 56; pos++) {
                assertEquals(
                        key + " at " + pos,
                        plan.grid.getOrDefault(pos, -1).intValue(),
                        drawn[pos][0]);
                if (pos % 8 >= 4) assertTrue(drawn[pos][0] > 0);
                assertEquals(BANK_ITEM_START_X + 48 * (pos % 8), drawn[pos][1]);
                assertEquals(36 * (pos / 8), drawn[pos][2]);
            }
        }
    }
}
