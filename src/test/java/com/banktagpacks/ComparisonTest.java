package com.banktagpacks;

import static org.junit.Assert.*;

import com.banktagpacks.Catalog.Pack;
import com.banktagpacks.Planner.Plan;
import com.banktagpacks.Planner.Stock;
import com.google.gson.Gson;

import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import javax.swing.table.DefaultTableModel;

public class ComparisonTest {
    private Catalog c;
    private Book b;
    private Planner planner;
    private Stock stock;
    private Pack crossbow;

    @Before
    public void setUp() throws Exception {
        c = new Catalog();
        b = Book.read(new Gson(), null, c);
        planner = new Planner(c);
        stock = new Stock();
        crossbow = c.all.get("b-vorkath-xbow");
    }

    @Test
    public void variantsComeFirstAndBulkOrderIsPreserved() {
        Pack lance = c.all.get("b-vorkath");
        Pack chambers = c.all.get("b-cox");
        b.hidden.add(lance.key);
        List<Pack> choices = Comparison.alternatives(b, List.of(crossbow));
        assertEquals(crossbow.activity, choices.get(0).activity);
        assertFalse(choices.contains(crossbow));
        assertFalse(choices.contains(lance));
        assertEquals(
                List.of(chambers, lance),
                Comparison.alternatives(b, List.of(crossbow, chambers, lance)));
    }

    @Test
    public void stacksUseOnlyStatusAndOtherSuppliesKeepTheirTargets() {
        stock.known = true;
        stock.bank.put(c.id("Ruby dragon bolts (e)"), 2);
        stock.bank.put(c.id("Chaos rune"), 400);
        Plan p = planner.plan(crossbow, b, stock);
        Map<String, String> rows = Comparison.items(c, p, stock);
        assertEquals("Restock", rows.get("Gear  ·  Ruby dragon bolts (e)"));
        assertEquals("Banked", rows.get("Pouch  ·  Chaos rune"));
        assertEquals("Out of stock", rows.get("Switches  ·  Diamond dragon bolts (e)"));
        assertTrue(rows.get("Supplies  ·  Manta ray").contains(" × "));
    }

    @Test
    public void diffHidesSharedItemsWithoutChangingPreferences() {
        String before = new Gson().toJson(b);
        Plan p = planner.plan(crossbow, b, stock);
        Plan alternative = planner.plan(c.all.get("b-vorkath"), b, stock);
        DefaultTableModel same = Comparison.model(c, p, p, stock, true);
        assertEquals("No item differences", same.getValueAt(1, 0));
        assertFalse(same.isCellEditable(0, 0));
        assertTrue(same.getValueAt(0, 1).toString().startsWith("Bank unknown"));
        DefaultTableModel diff = Comparison.model(c, p, alternative, stock, true);
        DefaultTableModel full = Comparison.model(c, p, alternative, stock, false);
        assertTrue(diff.getRowCount() > 2);
        assertTrue(diff.getRowCount() < full.getRowCount());
        assertEquals(before, new Gson().toJson(b));
    }
}
