package com.banktagpacks;

import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import net.runelite.api.Quest;

import org.junit.*;

import java.util.*;

public class DiscoveryTest {
    static Catalog c;
    Book book;
    Planner planner;
    Pack nex;
    Stock stock;

    @BeforeClass
    public static void load() throws Exception {
        c = new Catalog();
    }

    @Before
    public void setup() {
        book = Book.read(new Gson(), null, c);
        planner = new Planner(c);
        nex = c.all.get("b-nex");
        stock = NativeTabsTest.nexStock(nex);
    }

    @Test
    public void allGuidesHaveLayoutsAndRevisionSources() {
        assertEquals(57, c.guides.size());
        assertEquals(205, c.all.values().stream().filter(p -> Discovery.boss(c, p)).count());
        c.guides.forEach(
                (name, g) -> {
                    assertTrue(c.names.containsKey(g.gear));
                    assertTrue(g.source.startsWith("https://oldschool.runescape.wiki/w/"));
                    assertTrue(
                            c.all.values().stream()
                                    .anyMatch(
                                            p -> p.activity.equals(name) && Discovery.boss(c, p)));
                });
    }

    @Test
    public void crossListedActivitiesResolveToOriginalPacks() {
        Pack dog = c.all.get("b-cerb");
        for (String group : List.of("Slayer", "Slayer bosses", "Bosses", "Collection Log"))
            assertTrue(Discovery.category(c, dog, group));
        assertTrue(Discovery.style(c, nex, "Ranged"));
        assertTrue(nex.matches("gwd nex"));
        assertTrue(c.all.get("b-vorkath").matches("ds2"));
        assertTrue(Sidebar.tier(c.all.get("b-nex-mid"), "Budget or starter"));
    }

    @Test
    public void ranksWithinAnActivityOnlyAndRejectsUnknownBank() {
        Pack mid = c.all.get("b-nex-mid");
        assertSame(nex, Discovery.pick(List.of(mid, nex), planner, book, stock));
        assertNull(Discovery.pick(List.of(mid, nex), planner, book, new Stock()));
        assertNull(Discovery.pick(List.of(c.all.get("b-vorkath"), nex), planner, book, stock));
        Stock empty = new Stock();
        empty.known = true;
        assertNull(Discovery.pick(List.of(mid, nex), planner, book, empty));
    }

    @Test
    public void almostReadyCountsRequiredRowsAndLevels() {
        assertTrue(planner.plan(nex, book, stock).ready());
        stock.bank.remove(nex.icon());
        assertTrue(Discovery.almost(planner.plan(nex, book, stock)));
        stock.levels.put("Ranged", 1);
        assertFalse(Discovery.eligible(planner.plan(nex, book, stock)));
    }

    @Test
    public void questFilterRemovesRecommendationsForUnfinishedGates() {
        Pack a = c.all.get("b-vorkath");
        Pack b =
                c.all.values().stream()
                        .filter(
                                p ->
                                        p.activity.equals(a.activity)
                                                && p != a
                                                && p.key.startsWith("b-"))
                        .findFirst()
                        .get();
        stock.bank.put(a.icon(), 1);
        stock.unfinished.add(Quest.DRAGON_SLAYER_II);
        assertNull(Discovery.pick(List.of(a, b), planner, book, stock));
    }

    @Test
    public void preferencesRespectAvailableAmountsLocksAndExcludedChoices() {
        Pack food = book.save(c, "food", "Food", "Supplies=5*Shark|Anglerfish");
        stock.bank.put(c.id("Shark"), 10);
        book.supplies.put("Food", "Anglerfish");
        assertEquals(c.id("Anglerfish"), primary(food));
        stock.bank.put(c.id("Anglerfish"), 1);
        assertEquals(c.id("Shark"), primary(food));
        stock.bank.put(c.id("Anglerfish"), 10);
        book.change(food).locks.put(0, c.id("Shark"));
        assertEquals(c.id("Shark"), primary(food));
        book.change(food).locks.clear();
        book.change(food).excluded.add(c.id("Anglerfish"));
        assertEquals(c.id("Shark"), primary(food));
    }

    private int primary(Pack p) {
        return planner.plan(p, book, stock).rows.stream()
                .filter(e -> e.primary)
                .findFirst()
                .get()
                .item;
    }

    @Test
    public void copyChangesOnlyOneFreeSlot() {
        Discovery.Guide g = c.guides.get("Nex");
        stock.equipment.put(g.gear, 0);
        Plan plan = planner.plan(nex, book, stock);
        Entry e = Discovery.replaceable(c, nex, book, stock, plan, g);
        assertNotNull(e);
        Pack copy = Discovery.copyWith(c, book, nex, e, g);
        assertEquals(List.of(g.gear), copy.slots.get(e.slot).choices);
        assertTrue(book.custom.contains(copy.key));
        assertSame(nex, book.collection.get(nex.key));
        assertFalse(book.enabled.contains(copy.key));
        book.change(nex).locks.put(e.slot, e.item);
        assertNull(Discovery.replaceable(c, nex, book, stock, plan, g));
    }

    @Test
    public void revisionPersistsAcrossSessionsWithoutOverwritingLinks() {
        Pack a = book.save(c, "custom", "Original", "Food=3*Shark");
        Book.Pref original = book.change(a);
        original.positions.put(0, 4);
        original.locks.put(0, c.id("Shark"));
        original.fills.put(0, 3);
        original.ignored.add(2);
        original.excluded.add(c.id("Salmon"));
        original.trips = 2;
        original.note = "Original trip";
        original.mode = Book.Mode.Best;
        Gson gson = new Gson();
        String saved = gson.toJson(original);
        Pack b = book.save(c, "custom", "Edited", "Food=5*Shark");
        original.excluded.clear();
        original.note = "After editing";
        book = Book.read(gson, gson.toJson(book), c);
        book.restore(c, b, 0);
        assertEquals(saved, gson.toJson(book.pref(a)));
        assertEquals("Original", book.collection.get(a.key).title);
        assertEquals(Integer.valueOf(4), book.pref(a).positions.get(0));
        assertEquals("Edited", book.revisions.get(a.key).get(0).name);
        LibraryPanel.Links legacy =
                gson.fromJson(
                        "{\"names\":{\"b-nex\":\"raid\"},\"pending\":[]}",
                        LibraryPanel.Links.class);
        assertTrue(legacy.saved.isEmpty());
        assertEquals("raid", legacy.names.get(nex.key));
    }

    @Test
    public void noAmmunitionIsExplained() {
        stock.bank.remove(c.id("Diamond dragon bolts (e)"));
        stock.bank.remove(c.id("Ruby dragon bolts (e)"));
        assertTrue(
                Discovery.warnings(c, planner.plan(nex, book, stock), stock).stream()
                        .anyMatch(s -> s.contains("ammunition")));
    }

    @Test
    public void lockOverridesBothSuppliesAndGlobalReplacement() {
        Pack food = book.save(c, "food", "Food", "Supplies=5*Shark|Anglerfish");
        book.change(food).locks.put(0, c.id("Shark"));
        book.replacements.put(c.id("Shark"), c.id("Anglerfish"));
        book.supplies.put("Food", "Anglerfish");
        assertEquals(c.id("Shark"), primary(food));
    }
}
