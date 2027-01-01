package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import net.runelite.api.Item;
import net.runelite.client.plugins.banktags.tabs.Layout;

import org.junit.*;

import java.util.*;

public class InventoryTest {
    private static Catalog c;
    private Planner planner;
    private Book book;
    private Stock stock;

    @BeforeClass
    public static void load() throws Exception {
        c = new Catalog();
    }

    @Before
    public void setup() {
        planner = new Planner(c);
        book = Book.read(new Gson(), null, c);
        stock = new Stock();
        stock.known = stock.open = true;
        book.mode = Mode.Best;
    }

    private Plan stockPack(Pack p, boolean fallback) {
        stock = new Stock();
        stock.known = stock.open = true;
        for (Slot row : p.slots) {
            int id = row.choices.get(fallback ? row.choices.size() - 1 : 0);
            stock.bank.merge(id, row.amount, Integer::sum);
            String name = c.name(id);
            if (row.gear()
                    && (name.contains("blessing")
                            || name.contains("bolts")
                            || name.endsWith(" arrow"))) stock.equipment.put(id, 13);
        }
        return planner.plan(p, book, stock);
    }

    @Test
    public void preferredAndFallbackCombatInventoriesFitFourBySeven() {
        for (boolean fallback : new boolean[] {false, true}) {
            int full = 0;
            for (Pack p : c.all.values()) {
                if (!p.key.startsWith("b-")) continue;
                Plan x = stockPack(p, fallback);
                assertTrue(p.key, x.inventory <= 28);
                if (x.inventory == 28) full++;
                if (!(p.category.equals("Raids") || p.key.startsWith("b-vorkath"))) continue;
                assertEquals(p.key, 28, x.inventory);
                for (int i = 0; i < 28; i++)
                    assertTrue(p.key, x.grid.containsKey(4 + 8 * (i / 4) + i % 4));
                assertTrue(
                        p.key,
                        x.grid.containsValue(
                                c.id(
                                        !fallback || !p.definition.contains("|Rune pouch")
                                                ? "Divine rune pouch"
                                                : "Rune pouch")));
                for (Entry e : x.rows)
                    if (e.section.equals("Pouch")) {
                        assertTrue(p.key, e.pos >= 40 && e.pos < 44);
                    }
            }
            assertTrue(full + " complete inventories", full >= 282);
        }
    }

    @Test
    public void raidSearchAndSuppliesMatchTeamAndInvocation() {
        assertTrue(c.all.get("b-toa").matches("toa solo 300s"));
        assertTrue(c.all.get("b-toa-void").matches("toa duo ancients ice barrage"));
        assertTrue(c.all.get("b-toa-dehy").matches("toa duo 500s"));
        for (String key : List.of("b-toa-high", "b-toa-swarm")) {
            Pack p = c.all.get(key);
            assertTrue(p.matches("toa 8 man 350s no keris"));
            assertFalse(p.definition.contains("Keris"));
        }
        int count = 0;
        for (Pack p : c.all.values())
            if (p.key.startsWith("b-toa")) {
                count++;
                assertFalse(p.definition.contains("pickaxe"));
                assertFalse(p.matches("frost"));
                if (p.title.contains("Dehydration")) {
                    assertFalse(p.definition.contains("brew"));
                    assertTrue(p.definition.contains("Keris partisan of the sun"));
                }
            }
        assertTrue(count >= 13);
        Plan duo = stockPack(c.all.get("b-toa-dehy"), false);
        assertEquals(Integer.valueOf(c.id("Dragon arrow")), duo.grid.get(10));
        assertEquals(4, Collections.frequency(duo.grid.values(), c.id("Super restore(4)")));
        assertEquals(300, new Restock(c, duo, stock).supplies.get(c.id("Dragon arrow")).target);
    }

    @Test
    public void quiverFreesOneSlotAndRestockTracksTheChange() {
        Pack p = c.all.get("b-vorkath-xbow");
        int diamond = c.id("Diamond dragon bolts (e)"), food = c.id("Manta ray");
        Plan first = stockPack(p, false);
        assertEquals(Integer.valueOf(diamond), first.grid.get(2));
        assertEquals(19, Collections.frequency(first.grid.values(), food));
        stock.bank.remove(c.id("Dizana's quiver"));
        stock.bank.put(c.id("Ava's assembler"), 1);
        Plan second = planner.plan(p, book, stock);
        assertEquals(Integer.valueOf(diamond), second.grid.get(4));
        assertEquals(18, Collections.frequency(second.grid.values(), food));
        assertEquals(18, new Restock(c, second, stock).supplies.get(food).target);
        assertEquals(28, second.inventory);
    }

    @Test
    public void runeStacksRespectPouchCapacityAndCarriedQuantities() {
        Pack p =
                c.custom(
                        "example",
                        "Example",
                        "Gear=Abyssal whip/Kit=Divine rune pouch|Rune pouch/Pouch=300*Water"
                                + " rune;400*Death rune;300*Blood rune;50*Soul rune");
        Plan full = stockPack(p, false);
        assertEquals(1, full.inventory);
        assertEquals(Integer.valueOf(c.id("Soul rune")), full.grid.get(43));
        stock.bank.remove(c.id("Divine rune pouch"));
        stock.bank.put(c.id("Rune pouch"), 1);
        stock.container.put(c.id("Water rune"), 50);
        Plan small = planner.plan(p, book, stock);
        assertEquals(2, small.inventory);
        assertEquals(Integer.valueOf(c.id("Soul rune")), small.grid.get(5));
        assertEquals(
                Long.valueOf(250),
                new Restock(c, small, stock).supplies.get(c.id("Water rune")).take());
    }

    @Test
    public void duplicateIconsTrackBankQuantityThroughCoreLayout() {
        Pack p =
                c.custom(
                        "example",
                        "Example",
                        "Gear=Abyssal whip/Supplies=3*Shark;Shark;200*Fire rune");
        int shark = c.id("Shark");
        stock.bank.put(shark, 2);
        Plan x = planner.plan(p, book, stock);
        assertEquals(2, Collections.frequency(x.grid.values(), shark));
        assertEquals(5, x.inventory);
        Layout layout = new Layout("test");
        for (int amount : new int[] {4, 2, 0, 3}) {
            BankTagPacksPlugin.applyLayout(
                    layout,
                    new HashSet<>(),
                    x.layout(true, stock),
                    true,
                    new Item[] {new Item(shark, amount)},
                    x.bankThresholds());
            assertEquals(
                    amount, Arrays.stream(layout.getLayout()).filter(id -> id == shark).count());
        }
        book.shape = Shape.Custom;
        book.change(p).positions.put(positionKey(1, 1), 17);
        Plan moved = planner.plan(p, book, stock);
        assertEquals(Integer.valueOf(shark), moved.grid.get(17));
        assertEquals(2, Collections.frequency(moved.grid.values(), shark));
    }
}
