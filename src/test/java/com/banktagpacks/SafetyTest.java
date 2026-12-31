package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import static org.junit.Assert.*;

import net.runelite.api.Skill;

import org.junit.*;

import java.io.IOException;
import java.util.*;

public class SafetyTest {
    private static Catalog catalog;
    private static Planner planner;
    private Book book;
    private Stock stock;

    @BeforeClass
    public static void init() throws IOException {
        catalog = new Catalog();
        planner = new Planner(catalog);
    }

    @Before
    public void setUp() {
        book = new Book();
        book.index(catalog);
        stock = new Stock();
        stock.known = stock.open = true;
    }

    private Pack custom(String text) {
        return catalog.custom("sample", "Test", text);
    }

    private Plan plan(String text) {
        return planner.plan(custom(text), book, stock);
    }

    private int add(String name, int amount) {
        int id = catalog.id(name);
        stock.bank.put(id, amount);
        return id;
    }

    @Test
    public void allSkillRulesUseRealSkillNames() {
        Set<String> skills = new HashSet<>();
        for (Skill skill : Skill.values()) skills.add(skill.getName());
        assertTrue(catalog.requirements.size() >= 402);
        for (Map<String, Integer> r : catalog.requirements.values())
            assertTrue(skills.containsAll(r.keySet()));
    }

    @Test
    public void intactAndWornFormsIncludeTheSameLevelRequirements() {
        int worn = add("Ahrim's robetop 50", 1);
        add("Ahrim's robetop 0", 1);
        assertTrue(plan("Gear=Ahrim's robetop").grid.containsValue(worn));
        stock.levels.put("Magic", 69);
        assertEquals(0, plan("Gear=Ahrim's robetop").ready);
        stock.levels.put("Magic", 70);
        assertEquals(1, plan("Gear=Ahrim's robetop").ready);
        stock.bank.remove(worn);
        assertTrue(plan("Gear=Ahrim's robetop").grid.isEmpty());
    }

    @Test
    public void cosmeticMatchesCannotUpgradeAnUnqualifiedCharacter() {
        int axe = add("Dragon scimitar (or)", 1);
        book.mode = Mode.Best;
        stock.levels.put("Attack", 60);
        Pack p = custom("Gear=Osmumten's fang|Dragon scimitar");
        planner.baseline(p, book, stock);
        add("Osmumten's fang (or)", 1);
        assertEquals(0, planner.plan(p, book, stock).upgrades);
        stock.levels.put("Attack", 82);
        Plan result = planner.plan(p, book, stock);
        assertEquals(1, result.upgrades);
        assertTrue(result.grid.containsValue(axe));
    }

    @Test
    public void explicitChargesStayDistinctAndSingleChargeSlotsHaveAPreference() {
        int low = add("Games necklace(1)", 1);
        int high = add("Games necklace(8)", 1);
        String both = "Travel=Games necklace(8)|Games necklace(1)";
        assertEquals(Set.of(low, high), new HashSet<>(plan(both).grid.values()));
        book.mode = Mode.Best;
        assertEquals(low, plan(both).rows.get(0).item);
        book.lowCharges = false;
        assertEquals(high, plan(both).rows.get(0).item);
    }

    @Test
    public void fullQuantityBeatsAHighPriorityPartialStack() {
        book.mode = Mode.Best;
        add("Redwood logs", 3);
        int first = add("Magic logs", 4);
        int second = add("Yew logs", 4);
        Plan p = plan("Materials=4*Redwood logs|Magic logs|Yew logs;4*Magic logs|Yew logs");
        assertEquals(first, p.rows.get(0).item);
        assertEquals(second, p.rows.get(1).item);
        assertEquals(2, p.ready);
    }

    @Test
    public void organizingARequiredMaterialStillCountsItOnce() {
        String merged = catalog.combine(List.of(custom("Store=Shark"), custom("Food=4*Shark")));
        assertEquals("Food=4*Shark", merged);
        assertEquals(1, plan(merged).required);
    }

    @Test
    public void exportedBankLayoutsRoundTripIncludingEmptyPositions() {
        Map<Integer, Integer> cells = Map.of(0, 385, 13, 952, 28, 385);
        Tools.NativeTab imported =
                Tools.parseNative(catalog, Tools.nativeExport(catalog, "Trip", 952, cells));
        assertEquals(952, imported.icon);
        assertEquals(0, imported.loose);
        assertEquals(Map.of(0, 0, 1, 13, 2, 28), imported.positions);
        assertEquals(3, imported.pack.slots.size());
        assertThrows(
                IllegalArgumentException.class,
                () -> Tools.parseNative(catalog, "banktags,1,NA,385,layout,800,385"));
        assertThrows(
                IllegalArgumentException.class,
                () -> Tools.parseNative(catalog, "banktags,1,<html>,385,layout,0,385"));
    }

    @Test
    public void nativeItemsOutsideTheGridSurviveImport() {
        Tools.NativeTab placed =
                Tools.parseNative(catalog, "banktags,1,Tools,385,952,layout,0,385");
        assertEquals(1, placed.loose);
        assertEquals(2, placed.pack.slots.size());
        assertEquals(Integer.valueOf(1), placed.positions.get(1));
        assertEquals(2, Tools.parseNative(catalog, "banktags,1,Tools,385,952,385").loose);
    }

    @Test
    public void rackLeavesInventoryAndShieldSpaceFree() {
        int w = add("Abyssal whip", 1),
                s = add("Dragon scimitar", 1),
                d = add("Dragon defender", 1),
                i = add("Shark", 5);
        stock.equipment.put(w, 3);
        stock.equipment.put(s, 3);
        stock.equipment.put(d, 5);
        Plan p = plan("Gear=Abyssal whip|Dragon scimitar;Dragon defender/Bag=5*Shark");
        assertEquals(Integer.valueOf(w), p.grid.get(16));
        assertEquals(Integer.valueOf(s), p.grid.get(56));
        assertEquals(Integer.valueOf(d), p.grid.get(18));
        assertEquals(Integer.valueOf(i), p.grid.get(4));
    }

    @Test
    public void allBundledPacksHaveDistinctDefinitionsAndWorkingModes() {
        Set<String> unique = new HashSet<>();
        int[] scopes = new int[3];
        for (Pack pack : catalog.all.values()) {
            assertTrue(pack.key, unique.add(pack.definition));
            scopes[pack.scope - 1]++;
            for (Mode mode : Mode.values()) {
                book.mode = mode;
                Plan x = planner.plan(pack, book, stock);
                if (mode != Mode.Complete) assertTrue(pack.key, x.grid.isEmpty());
                assertFalse(x.rows.isEmpty());
            }
        }
        assertTrue(scopes[0] >= 130);
        assertTrue(scopes[0] + scopes[1] >= 476);
        assertTrue(unique.size() >= 1211);
    }

    @Test
    public void legacyLayoutsPreserveTheIconAndThePlacedItems() {
        Tools.NativeTab tab =
                Tools.parseNative(
                        catalog,
                        "banktaglayoutsplugin:Trip,385:9,952:5,banktag:Trip,385,385,952,995");
        assertEquals(385, tab.icon);
        assertEquals(3, tab.pack.slots.size());
        assertEquals(Map.of(0, 0, 1, 5, 2, 9), tab.positions);
        assertEquals(1, tab.loose);
        assertThrows(
                IllegalArgumentException.class,
                () -> Tools.parseNative(catalog, "banktaglayoutsplugin:Trip,385:9"));
    }

    @Test
    public void liveLayoutAndFilterStayInSyncOnWithdrawAndRedeposit() {
        net.runelite.client.plugins.banktags.tabs.Layout layout =
                new net.runelite.client.plugins.banktags.tabs.Layout("test");
        int[] cells = {385, -1, 952, 385};
        Set<Integer> filter = new HashSet<>();
        net.runelite.api.Item[] full = {
            new net.runelite.api.Item(385, 2),
            new net.runelite.api.Item(952, 1),
            new net.runelite.api.Item(995, 5)
        };
        net.runelite.api.Item[] partial = {
            new net.runelite.api.Item(385, 0), new net.runelite.api.Item(952, 1)
        };
        BankTagPacksPlugin.applyLayout(layout, filter, cells, true, full);
        assertArrayEquals(cells, layout.getLayout());
        assertEquals(Set.of(385, 952), filter);
        BankTagPacksPlugin.applyLayout(layout, filter, cells, true, partial);
        assertArrayEquals(new int[] {-1, -1, 952, -1}, layout.getLayout());
        assertEquals(Set.of(952), filter);
        BankTagPacksPlugin.applyLayout(layout, filter, cells, true, full);
        assertArrayEquals(cells, layout.getLayout());
        BankTagPacksPlugin.applyLayout(layout, filter, cells, false, partial);
        assertArrayEquals(cells, layout.getLayout());
        assertEquals(Set.of(385, 952), filter);
    }

    @Test
    public void catalogUpdateDoesNotUndoPersonalAmountsOrDeletedSlots() {
        Pack old = custom("Bag=Shark;Spade;Prayer potion(4)");
        Pack local = custom("Bag=4*Shark;Prayer potion(4)");
        Pack latest = custom("Bag=2*Shark;Spade;3*Prayer potion(4);Coins");
        Pack merged = Tools.merge(catalog, local, old, latest);
        assertEquals("Bag=4*Shark;3*Prayer potion(4);Coins", merged.definition);
        book.save(catalog, local.key, local.title, local.definition);
        book.change(local).positions.put(1, 9);
        book.change(local).note = "My plan";
        Tools.saveEdit(catalog, book, local, merged, false);
        assertEquals(Integer.valueOf(9), book.pref(merged).positions.get(1));
        assertEquals("My plan", book.pref(merged).note);
    }

    @Test
    public void unusableEquipmentIsARequirementButIsNotSuggestedInBest() {
        book.mode = Mode.Best;
        add("Osmumten's fang", 1);
        stock.levels.put("Attack", 70);
        Plan p = plan("Gear=Osmumten's fang");
        assertEquals(1, p.required);
        assertEquals(0, p.ready);
        assertTrue(p.grid.isEmpty());
        assertFalse(Arrays.stream(p.layout(true, stock)).anyMatch(n -> n > 0));
    }
}
