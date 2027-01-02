package com.banktagpacks;

import static org.junit.Assert.*;

import com.banktagpacks.Book.Mode;
import com.banktagpacks.Book.Shape;
import com.banktagpacks.Catalog.Pack;
import com.banktagpacks.Catalog.Slot;
import com.banktagpacks.Planner.Entry;
import com.banktagpacks.Planner.Plan;
import com.banktagpacks.Planner.Stock;
import com.google.gson.Gson;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Component;
import java.awt.Container;
import java.util.List;

import javax.swing.JTable;
import javax.swing.SwingUtilities;

public class TripPlanningTest {
    private static Catalog c;
    private Book b;
    private Planner planner;
    private Stock stock;
    private final Gson gson = new Gson();

    @BeforeClass
    public static void load() throws Exception {
        c = new Catalog();
    }

    @Before
    public void setup() {
        b = Book.read(gson, null, c);
        b.mode = Mode.Best;
        planner = new Planner(c);
        stock = new Stock();
        stock.known = stock.open = true;
    }

    private void bank(String name, int count) {
        stock.bank.put(c.id(name), count);
    }

    private Plan plan(Pack p) {
        return planner.plan(p, b, stock);
    }

    private Pack pack(String definition) {
        return c.custom("test", "Example", definition);
    }

    private Restock list(Pack p) {
        return new Restock(c, plan(p), stock);
    }

    private void provision(Pack p) {
        for (Slot row : p.slots) {
            int id = row.choices.get(0);
            stock.bank.merge(id, row.amount, Integer::sum);
        }
    }

    @Test
    public void learnerChoosesUsableInventorySwitchAndHonorsExplicitLocks() {
        Pack p = c.all.get("b-cox");
        provision(p);
        stock.levels.put("Magic", 76);
        int high = c.id("Trident of the Swamp"), low = c.id("Trident of the Seas");
        Plan restricted = plan(p);
        assertFalse(restricted.ready());
        assertFalse(restricted.grid.containsValue(high));
        stock.bank.put(low, 1);
        Plan result = plan(p);
        assertTrue(result.ready());
        assertFalse(result.grid.containsValue(high));
        Entry trident = result.rows.stream().filter(e -> e.item == low).findFirst().orElseThrow();
        assertEquals("Switches", trident.section);
        planner.baseline(p, b, stock);
        stock.levels.put("Magic", 78);
        assertTrue(plan(p).rows.stream().anyMatch(e -> e.upgrade == high));
        b.change(p).fills.put(trident.slot, high);
        stock.levels.put("Magic", 76);
        assertTrue(plan(p).grid.containsValue(low));
        b.change(p).locks.put(trident.slot, high);
        assertFalse(plan(p).ready());
        assertEquals(Integer.valueOf(high), b.pref(p).locks.get(trident.slot));
    }

    @Test
    public void specialWeaponsObserveLevelAndMembership() {
        Pack p = pack("Special=Armadyl godsword|Dragon dagger");
        provision(p);
        bank("Dragon dagger", 1);
        stock.levels.put("Attack", 60);
        assertEquals(c.id("Dragon dagger"), plan(p).rows.get(0).item);
        b.account = Book.Account.Free;
        stock.members.add(c.id("Dragon dagger"));
        assertFalse(plan(p).ready());
    }

    @Test
    public void copiedVorkathFallbackFitsOneTripWithoutChangingSavedDefinition() {
        Pack original = c.all.get("b-vorkath-xbow");
        provision(original);
        stock.bank.remove(c.id("Dizana's quiver"));
        bank("Ava's assembler", 1);
        Pack copy = Tools.saveEdit(c, b, original, pack(original.definition), false);
        for (Shape shape : List.of(Shape.Combined, Shape.Custom, Shape.Compact)) {
            b.change(copy).shape = shape;
            Plan x = plan(copy);
            assertEquals(shape.toString(), 28, x.inventory);
            assertTrue(x.ready());
            assertEquals(18, list(copy).supplies.get(c.id("Manta ray")).target);
        }
        assertEquals(original.definition, copy.definition);
        Pack edited =
                c.custom(copy.key, "Less food", copy.definition.replace("19*Manta", "12*Manta"));
        assertEquals(12, list(edited).supplies.get(c.id("Manta ray")).target);
        stock.bank.put(c.id("Dizana's quiver"), 1);
        assertEquals(19, list(copy).supplies.get(c.id("Manta ray")).target);
    }

    @Test
    public void overCapacityIsNeverReportedReadyEvenWhenCompactHidesMissingCells() {
        Pack p = pack("Gear=Abyssal whip/Kit=28*Shark;Spade");
        b.fixed = false;
        assertEquals(29, plan(p).inventory);
        provision(p);
        Plan x = plan(p);
        assertEquals(x.required, x.ready);
        assertFalse(x.ready());
        assertTrue(x.summary().contains("29/28"));
        assertFalse(x.summary().contains("ready"));
    }

    @Test
    public void repeatedRowsAndCarriedStockUseOnlyAvailableBankQuantities() {
        Pack p = pack("Supplies=19*Manta ray;Shark;3*Shark");
        bank("Manta ray", 4);
        stock.bag.put(c.id("Shark"), 1);
        bank("Shark", 2);
        Plan plan = plan(p);
        assertTrue(
                Planner.stockDetails(c, plan, stock, plan.rows.get(0))
                        .contains("4 to take · 15 short"));
        assertTrue(Planner.stockDetails(c, plan, stock, plan.rows.get(1)).contains("0 to take"));
        assertTrue(
                Planner.stockDetails(c, plan, stock, plan.rows.get(2))
                        .contains("2 to take · 1 short"));
        assertEquals(Long.valueOf(2), list(p).supplies.get(c.id("Shark")).take());
    }

    @Test
    public void multiplierAndTripBottleneckExcludeOptionalChargesAndStacks() {
        Pack p =
                pack(
                        "Gear=Trident of the Seas/Kit=19*Manta ray;3*Prayer potion(4);Extended"
                                + " super antifire(4);Divine ranging potion(4);?Anglerfish;200*Fire"
                                + " rune");
        bank("Trident of the Seas", 1);
        bank("Manta ray", 380);
        bank("Prayer potion(4)", 48);
        bank("Extended super antifire(4)", 11);
        stock.bag.put(c.id("Extended super antifire(4)"), 1);
        bank("Divine ranging potion(4)", 27);
        b.change(p).trips = 20;
        Restock r = list(p);
        assertEquals("12 trips left · limited by Extended super antifire(4)", r.tripSummary(c));
        assertEquals(Long.valueOf(8), r.shortage(c.id("Extended super antifire(4)")));
        assertEquals(Long.valueOf(19), r.supplies.get(c.id("Manta ray")).take());
        assertEquals(Long.valueOf(12), r.shortage(c.id("Prayer potion(4)")));
        assertNull(r.shortage(c.id("Fire rune")));
        assertEquals(26, plan(p).inventory);
        stock.known = false;
        assertTrue(list(p).tripSummary(c).isEmpty());
        assertNull(list(p).shortage(c.id("Prayer potion(4)")));
    }

    @Test
    public void farmPatchCountChoosesAFullAlternativeAndSurvivesDuplication() {
        Pack p = c.all.get("r-herb-runs-all-patches");
        bank("Spade", 1);
        bank("Seed dibber", 1);
        bank("Ranarr seed", 1);
        assertFalse(plan(p).ready());
        assertEquals(10, list(p).supplies.get(c.id("Ranarr seed")).target);
        bank("Snapdragon seed", 7);
        b.change(p).patches = 7;
        b.change(p).trips = 3;
        assertTrue(plan(p).ready());
        assertEquals(Long.valueOf(14), list(p).shortage(c.id("Snapdragon seed")));
        Pack copy = Tools.saveEdit(c, b, p, pack(p.definition), false);
        b = Book.read(gson, gson.toJson(b), c);
        assertEquals(Long.valueOf(14), list(copy).shortage(c.id("Snapdragon seed")));
        Pack allotments = c.all.get("r-farm-runs-allotments");
        b.change(allotments).patches = 4;
        assertEquals(12, list(allotments).supplies.get(c.id("Snape grass seed")).target);
        Pack edits =
                b.save(c, p.key, p.title, p.definition.replace("Seeds=Ranarr", "Seeds=8*Ranarr"));
        assertEquals(8, list(edits).supplies.get(c.id("Ranarr seed")).target);
    }

    @Test
    public void ownedWornUpgradesRespectRestrictionsAndLocks() {
        Pack p = pack("Gear=Abyssal whip|Dragon scimitar");
        int better = c.id("Abyssal whip"), worn = c.id("Dragon scimitar");
        stock.worn.put(worn, 1);
        stock.bank.put(better, 1);
        stock.levels.put("Attack", 69);
        assertTrue(plan(p).wornUpgrades.isEmpty());
        stock.levels.put("Attack", 70);
        assertEquals(Integer.valueOf(better), plan(p).wornUpgrades.get(worn));
        b.change(p).locks.put(0, worn);
        assertTrue(plan(p).wornUpgrades.isEmpty());
    }

    @Test
    public void stackRemindersUseThresholdsAndDoNotChangeThePlan() {
        Pack p = pack("Gear=900*Dragon arrow/Pouch=950*Death rune");
        b.ammoReminder = 10;
        b.runeReminder = 30;
        b = Book.read(gson, gson.toJson(b), c);
        int rune = c.id("Death rune"), arrow = c.id("Dragon arrow");
        stock.container.put(rune, 20);
        stock.bank.put(rune, 10);
        stock.worn.put(arrow, 11);
        assertTrue(plan(p).ready());
        assertEquals("Restock", list(p).stacks.get(rune));
        assertEquals("Carried", list(p).stacks.get(arrow));
        stock.bank.put(rune, 11);
        assertEquals("Top up", list(p).stacks.get(rune));
        stock.container.put(rune, 31);
        assertTrue(list(p).reminders(c).isEmpty());
        stock.known = false;
        assertTrue(list(p).reminders(c).isEmpty());
        b = Book.read(gson, "{\"prefs\":{\"test\":{\"note\":\"kept\"}}}", c);
        assertEquals("kept", b.pref(p).note);
        assertEquals(1, plan(p).trips);
        assertEquals(100, b.runeReminder);
        assertEquals(50, b.ammoReminder);
    }

    @Test
    public void ammoAndRuneStacksHaveNamesOnlyAcrossLayoutsAndRestock() throws Exception {
        for (String name :
                List.of(
                        "Death rune",
                        "Rune dart",
                        "Adamant arrow(p++)",
                        "Chinchompa",
                        "Ruby dragon bolts (e)",
                        "Bolt rack",
                        "Atlatl dart",
                        "Granite cannonball",
                        "Dragon knife")) assertTrue(name, Restock.stack(c, c.id(name)));
        for (String name :
                List.of(
                        "Rune crossbow",
                        "Knife",
                        "Rune pouch",
                        "Adamant arrowtips",
                        "Prayer potion(4)",
                        "Manta ray")) assertFalse(name, Restock.stack(c, c.id(name)));
        Pack p = pack("Kit=711*Death rune;333*Rune dart;4*Shark");
        bank("Death rune", 99);
        bank("Rune dart", 150);
        Plan x = plan(p);
        assertEquals("Restock", Planner.stockDetails(c, x, stock, x.rows.get(0)));
        assertEquals("Kit=Death rune;Rune dart;4*Shark", c.displayDefinition(p));
        assertEquals(
                p.definition, Tools.restoreStacks(c, p, pack(c.displayDefinition(p))).definition);
        SwingUtilities.invokeAndWait(
                () -> {
                    JTable items = table(Restock.panel(c, x, stock));
                    assertNotNull(items);
                    assertEquals("Death rune · Restock", items.getValueAt(0, 0));
                    assertEquals("Rune dart · Banked", items.getValueAt(1, 0));
                    for (int i = 1; i < items.getColumnCount(); i++) {
                        assertNull(items.getValueAt(0, i));
                        assertNull(items.getValueAt(1, i));
                    }
                    assertEquals(4L, items.getValueAt(2, 1));
                });
    }

    private static JTable table(Container container) {
        if (container instanceof JTable) return (JTable) container;
        for (Component child : container.getComponents()) {
            if (!(child instanceof Container)) continue;
            JTable found = table((Container) child);
            if (found != null) return found;
        }
        return null;
    }
}
