package com.banktagpacks;

import static org.junit.Assert.*;

import com.banktagpacks.Book.Mode;
import com.banktagpacks.Book.Shape;
import com.banktagpacks.Catalog.Pack;
import com.banktagpacks.Planner.Plan;
import com.banktagpacks.Planner.Stock;
import com.google.gson.Gson;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

public class RestockTest {
    private static Catalog catalog;
    private Planner planner;
    private Book book;
    private Stock stock;

    @BeforeClass
    public static void load() throws IOException {
        catalog = new Catalog();
    }

    @Before
    public void reset() {
        planner = new Planner(catalog);
        book = Book.read(new Gson(), null, catalog);
        stock = new Stock();
        stock.known = stock.open = true;
    }

    private static int id(String name) {
        return catalog.id(name);
    }

    private Plan plan(String definition) {
        Pack pack = catalog.custom("trip", "Trip", definition);
        return planner.plan(pack, book, stock);
    }

    private Restock restock(String definition) {
        return new Restock(catalog, plan(definition), stock);
    }

    @Test
    public void everySupplyNameIsResolvableAndOnlyRationsRepeat() throws IOException {
        try (BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(
                                Objects.requireNonNull(
                                        Restock.class.getResourceAsStream("restock.tsv")),
                                StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] fields = line.split("\t", -1);
                int id = id(fields[1]);
                assertEquals(line, fields[1], catalog.name(id));
                assertEquals(line, fields[0].equals("Ration"), Restock.perSlot(catalog, id));
                if (fields[0].equals("Check")) assertFalse(fields[2].isBlank());
            }
        }
        for (String name :
                List.of(
                        "Shark",
                        "Cooked karambwan",
                        "Prayer potion(4)",
                        "Saradomin brew(1)",
                        "Blighted manta ray",
                        "Divine super combat potion(3)"))
            assertTrue(name, Restock.perSlot(catalog, id(name)));
        for (String name :
                List.of(
                        "Fire rune",
                        "Dragon arrow",
                        "Purple sweets",
                        "Teleport to house",
                        "Shark lure",
                        "Ring of dueling(4)",
                        "Rada's blessing 4",
                        "Knife")) assertFalse(name, Restock.perSlot(catalog, id(name)));
    }

    @Test
    public void consumableAmmoCountsEquippedAndContainerStockOnce() {
        int arrow = id("Dragon arrow");
        int rune = id("Soul rune");
        stock.worn.put(arrow, 35);
        stock.bank.put(arrow, 40);
        stock.container.put(rune, 30);
        stock.bag.put(rune, 20);
        stock.bank.put(rune, 800);
        Restock r =
                restock(
                        "Gear=Twisted bow;100*Dragon arrow;Holy blessing/Kit=75*Soul rune;Rune"
                                + " pouch;Spade");
        assertEquals(Set.of(arrow, rune), r.supplies.keySet());
        assertEquals(40L, r.supplies.get(arrow).take().longValue());
        assertEquals(25L, r.supplies.get(arrow).missing().longValue());
        assertEquals(25L, r.supplies.get(rune).take().longValue());
        assertEquals(0L, r.supplies.get(rune).missing().longValue());
        assertTrue(r.checks.isEmpty());
    }

    @Test
    public void primaryChoicesAndRepeatedFoodDoNotMultiplyTheTarget() {
        book.mode = Mode.Complete;
        book.shape = Shape.Inventory;
        int food = id("Manta ray");
        stock.bank.put(food, 7);
        stock.bag.put(food, 2);
        Restock r =
                restock(
                        "Kit=8*Shark|Manta ray;?2*Manta ray;4*Prayer potion(4)/Store=Fire"
                                + " rune/Loot=Dragon arrow");
        assertEquals(Set.of(food, id("Prayer potion(4)")), r.supplies.keySet());
        Restock.Supply row = r.supplies.get(food);
        assertEquals(10L, row.target);
        assertEquals(2L, row.optional);
        assertEquals(7L, row.take().longValue());
        assertEquals(1L, row.missing().longValue());
        assertEquals(4L, r.supplies.get(id("Prayer potion(4)")).target);
    }

    @Test
    public void checksAreForOwnedGearAndNeverReportedAsQuantities() {
        String definition =
                "Gear=Toxic blowpipe;Trident of the Swamp;Tumeken's shadow;Crystal body;Bow of"
                        + " Faerdhinen (c);Amulet of fury;Serpentine helm/Kit=200*Zulrah's"
                        + " scales;20*Rune dart";
        stock.worn.put(id("Toxic blowpipe"), 1);
        stock.bank.put(id("Trident of the Swamp"), 3);
        stock.bag.put(id("Tumeken's shadow"), 1);
        stock.bank.put(id("Crystal body"), 1);
        stock.bank.put(id("Bow of Faerdhinen (c)"), 1);
        stock.bank.put(id("Amulet of fury"), 1);
        Restock r = restock(definition);
        assertEquals(Set.of(id("Zulrah's scales"), id("Rune dart")), r.supplies.keySet());
        assertEquals(4, r.checks.size());
        assertTrue(r.checks.get(id("Toxic blowpipe")).contains("darts"));
        assertTrue(r.checks.get(id("Trident of the Swamp")).contains("scales"));
        assertTrue(r.checks.get(id("Tumeken's shadow")).contains("chaos"));
        assertTrue(r.checks.get(id("Crystal body")).contains("shards"));
    }

    @Test
    public void quantitiesStayUnknownUntilABankHasBeenSeen() {
        stock.known = stock.open = false;
        Restock r =
                restock(
                        "Travel=Teleport to house;Royal seed pod/Materials=Oak"
                                + " plank;Hammer;Saw;Ranarr seed");
        assertEquals(
                Set.of(id("Teleport to house"), id("Oak plank"), id("Ranarr seed")),
                r.supplies.keySet());
        for (Restock.Supply s : r.supplies.values()) {
            assertNull(s.bank);
            assertNull(s.take());
            assertNull(s.missing());
        }
    }

    private static int layout(Container c) {
        c.doLayout();
        int tables = 0;
        if (c instanceof JTable) {
            JTable table = (JTable) c;
            assertFalse(table.isCellEditable(0, 0));
            assertTrue(table.getWidth() > 300);
            tables++;
        }
        for (Component child : c.getComponents())
            if (child instanceof Container) tables += layout((Container) child);
        return tables;
    }

    @Test
    public void restockAndManualChecksRenderInSeparateTables() throws Exception {
        stock.bank.put(id("Trident of the Seas"), 1);
        Plan plan = plan("Gear=Trident of the Seas/Supplies=8*Shark;2*Prayer potion(4)");
        SwingUtilities.invokeAndWait(
                () -> {
                    JComponent body = Restock.panel(catalog, plan, stock);
                    body.setSize(554, 374);
                    assertEquals(2, layout(body));
                    Graphics2D g =
                            new BufferedImage(554, 374, BufferedImage.TYPE_INT_RGB)
                                    .createGraphics();
                    try {
                        body.printAll(g);
                    } finally {
                        g.dispose();
                    }
                });
    }
}
