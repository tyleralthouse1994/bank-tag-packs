package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Exercises the bundled data, profile and layout planner without a running client. */
public class PacksTest {
    private static Catalog c;
    private static final Gson GSON = new Gson();
    private Book book;
    private Planner planner;
    private Stock stock;
    private int whip, scim, shark, spade;

    @BeforeClass
    public static void load() throws IOException {
        c = new Catalog();
    }

    @Before
    public void setup() {
        book = Book.read(GSON, null, c);
        stock = new Stock();
        planner = new Planner(c);
        whip = c.id("Abyssal whip");
        scim = c.id("Dragon scimitar");
        shark = c.id("Shark");
        spade = c.id("Spade");
    }

    private Pack sample(String text) {
        return c.custom("sample", "Sample", text);
    }

    private Plan plan(Pack p) {
        return planner.plan(p, book, stock);
    }

    @Test
    public void catalogEntriesRoundTripAndRender() {
        assertFalse(c.all.isEmpty());
        book.mode = Mode.Complete;
        for (Pack p : c.all.values()) {
            assertTrue(p.key, p.scope >= 1 && p.scope <= 3);
            assertTrue(p.key, !p.slots.isEmpty() && p.slots.size() <= LIMIT);
            assertTrue(p.key, c.names.containsKey(p.icon()));
            Pack copy = c.importPack("copy", c.exportPack(p));
            assertEquals(p.key, p.title, copy.title);
            assertEquals(p.key, p.definition, copy.definition);
            assertEquals(p.key, c.serialize(p.slots), c.serialize(copy.slots));
            Plan full = plan(p);
            assertFalse(p.key, full.grid.isEmpty());
            assertTrue(p.key, full.grid.size() <= 800);
            assertEquals(p.key, full.cells.size(), full.grid.size());
            assertEquals(
                    p.key,
                    full.rows.size(),
                    full.cells.values().stream().map(cell -> cell.entry).distinct().count());
        }
    }

    @Test
    public void keywordsNamesAndAlternativeItemsAreSearchable() {
        Pack p = c.all.get("b-vorkath");
        assertNotNull(p);
        assertTrue(p.matches("  ds2   LaNcE   Vork "));
        assertTrue(p.matches("undead anti-venom"));
        assertFalse(p.matches("vorkath bananas"));
        assertTrue(sample("Kit=Shark|Monkfish").matches("monkfish"));
        assertEquals(c.id("Ava's assembler"), c.id(" AVA’S  ASSEMBLER  "));
    }

    @Test
    public void parserPreservesOrderAmountsAndSectionTypes() {
        Pack p = sample("Gear=Abyssal whip|Dragon scimitar|Abyssal whip/Bag=?4*Shark/Loot=Spade");
        assertEquals(List.of(whip, scim), p.slots.get(0).choices);
        assertTrue(p.slots.get(0).gear());
        assertTrue(p.slots.get(1).optional);
        assertEquals(4, p.slots.get(1).amount);
        assertTrue(p.slots.get(2).store());
        assertThrows(UnsupportedOperationException.class, () -> p.slots.clear());
        assertThrows(UnsupportedOperationException.class, () -> p.slots.get(0).choices.clear());
    }

    @Test
    public void badImportsAndUnboundedDefinitionsAreRejected() {
        for (String s :
                List.of(
                        "",
                        "Bag",
                        "=Shark",
                        "Gear=No such object",
                        "A=Shark;",
                        "A=Shark|",
                        "A=Shark/",
                        "A=Shark//B=Spade",
                        "A=0*Shark",
                        "A=1000000000*Shark",
                        "A=-3*Shark",
                        "<html>=Shark",
                        "A=Shark/\t=Shark",
                        "A=" + "x".repeat(MAX_LENGTH))) {
            assertThrows(
                    s.substring(0, Math.min(20, s.length())),
                    IllegalArgumentException.class,
                    () -> sample(s));
        }
        assertThrows(IllegalArgumentException.class, () -> c.importPack("new", null));
        assertThrows(
                IllegalArgumentException.class, () -> c.importPack("new", "BTP2\tKit\tBag=Shark"));
        assertThrows(
                IllegalArgumentException.class,
                () -> c.importPack("new", "BTP1\tKit\tBag=Shark\tUnexpected"));
        assertThrows(IllegalArgumentException.class, () -> c.custom("bad", "<html>", "Kit=Shark"));
        assertThrows(
                IllegalArgumentException.class,
                () -> sample("Kit=" + "Shark;".repeat(LIMIT) + "Shark"));
        assertEquals(LIMIT, sample("Kit=" + "Shark;".repeat(LIMIT - 1) + "Shark").slots.size());
    }

    @Test
    public void combineKeepsHigherQuantitiesAndRequiredStatus() {
        Pack a = sample("Food=?6*Shark;?Spade");
        Pack b = sample("Bag=2*Shark;Coins");
        Pack out = sample(c.combine(List.of(a, b)));
        assertEquals(3, out.slots.size());
        assertEquals(6, out.slots.get(0).amount);
        assertFalse(out.slots.get(0).optional);
        assertTrue(out.slots.get(1).optional);
    }

    @Test
    public void bankedOnlyExcludesEmptySlotsCarriedAndWorn() {
        Pack p = sample("Gear=Abyssal whip/Kit=Spade;Shark;Coins");
        stock.worn.put(whip, 1);
        stock.bag.put(spade, 1);
        stock.bank.put(shark, 0);
        stock.bank.put(c.id("Coins"), 12);
        book.mode = Mode.Banked;
        assertEquals(1, plan(p).grid.size());
        assertTrue(plan(p).grid.containsValue(c.id("Coins")));
        book.mode = Mode.Owned;
        Plan owned = plan(p);
        assertEquals(3, owned.grid.size());
        assertFalse(owned.grid.containsValue(shark));
        assertEquals(
                1, java.util.Arrays.stream(owned.layout(false, stock)).filter(i -> i > 0).count());
        book.mode = Mode.Complete;
        assertEquals(4, plan(p).grid.size());
        assertEquals(3, plan(p).ready);
    }

    @Test
    public void fixedPositionsDoNotMoveAfterWithdrawal() {
        Pack p = sample("Bag=Spade;Shark");
        stock.bank.put(spade, 1);
        stock.bank.put(shark, 4);
        int first = plan(p).rows.get(1).pos;
        stock.bank.remove(spade);
        stock.bag.put(spade, 1);
        assertEquals(first, plan(p).rows.get(1).pos);
        assertEquals(-1, plan(p).layout(false, stock)[0]);
        book.shape = Shape.Compact;
        assertEquals(0, plan(p).rows.get(1).pos);
    }

    @Test
    public void duplicateQuantitiesCannotReuseStockAndCostsUseLongs() {
        Pack p = sample("Food=4*Shark;4*Shark;?Spade/Store=Coins");
        stock.bag.put(shark, 3);
        stock.bank.put(shark, 4);
        stock.prices.put(shark, 1_000_000_000L);
        Plan x = plan(p);
        assertEquals(2, x.required);
        assertEquals(1, x.ready);
        assertEquals(1, x.rows.get(0).need);
        assertEquals(4, x.rows.get(1).need);
        assertEquals(3, x.rows.get(1).owned);
        assertEquals(8_000_000_000L, x.price);
        assertFalse(x.incompletePrice);
        stock.bank.put(shark, 5);
        assertEquals(2, plan(p).ready);
        stock.prices.clear();
        assertTrue(plan(p).incompletePrice);
    }

    @Test
    public void levelAndAccountFiltersChooseEligibleAlternatives() {
        Pack p = sample("Gear=Abyssal whip|Dragon scimitar");
        book.mode = Mode.Best;
        stock.bank.put(whip, 1);
        stock.bank.put(scim, 1);
        stock.levels.put("Attack", 62);
        assertEquals(scim, plan(p).rows.get(0).item);
        stock.levels.put("Attack", 70);
        assertEquals(whip, plan(p).rows.get(0).item);
        book.account = Account.Pure;
        assertFalse(planner.allowed(c.id("Dragon boots"), stock, book));
        book.account = Account.Skiller;
        assertFalse(planner.allowed(whip, stock, book));
        book.account = Account.Free;
        stock.members.add(whip);
        book.levelCheck = false;
        assertFalse(planner.allowed(whip, stock, book));
    }

    @Test
    public void betterItemsAreSuggestedWithoutChangingSavedGear() {
        Pack p = sample("Gear=Abyssal whip|Dragon scimitar");
        book.mode = Mode.Personal;
        stock.bank.put(scim, 1);
        planner.baseline(p, book, stock);
        assertTrue(book.pref(p).fills.isEmpty());
        stock.known = true;
        planner.baseline(p, book, stock);
        stock.bank.put(whip, 1);
        planner.baseline(p, book, stock);
        assertEquals(scim, plan(p).rows.get(0).item);
        assertEquals(whip, plan(p).rows.get(0).upgrade);
        assertEquals(1, plan(p).upgrades);
        book.change(p).ignored.add(0);
        assertEquals(0, plan(p).upgrades);
        book.change(p).locks.put(0, whip);
        assertEquals(whip, plan(p).rows.get(0).item);
    }

    @Test
    public void replacementExclusionAndGlobalItemsRespectPrecedence() {
        Pack p = sample("Gear=Abyssal whip/Kit=Shark");
        book.mode = Mode.Complete;
        book.replacements.put(whip, scim);
        book.always.add(spade);
        book.always.add(shark);
        assertEquals(3, plan(p).rows.size());
        assertTrue(plan(p).grid.containsValue(scim));
        assertFalse(plan(p).grid.containsValue(whip));
        book.change(p).excluded.add(scim);
        assertFalse(plan(p).grid.containsValue(scim));
        book.block.add(spade);
        assertEquals(1, plan(p).grid.size());
    }

    @Test
    public void jewelleryChoosesRemainingChargesAndHonoursBlocks() {
        Pack p = sample("Travel=Games necklace(8)");
        int one = c.id("Games necklace(1)");
        int six = c.id("Games necklace(6)");
        stock.bank.put(one, 1);
        stock.bank.put(six, 1);
        book.lowCharges = true;
        assertEquals(one, plan(p).rows.get(0).item);
        book.lowCharges = false;
        assertEquals(six, plan(p).rows.get(0).item);
        book.block.add(six);
        assertEquals(one, plan(p).rows.get(0).item);
    }

    @Test
    public void twoHandedWeaponLeavesShieldSlotFree() {
        Pack p = sample("Gear=Twisted bow;Dragon defender");
        int bow = c.id("Twisted bow");
        int def = c.id("Dragon defender");
        stock.bank.put(bow, 1);
        stock.bank.put(def, 1);
        stock.equipment.put(bow, 3);
        stock.twoHanded.add(bow);
        stock.equipment.put(def, 5);
        book.mode = Mode.Best;
        assertEquals(1, plan(p).required);
        assertEquals(Integer.valueOf(bow), plan(p).grid.get(16));
    }

    @Test
    public void allShapesAndCustomPositionsResolveCollisions() {
        Pack p = sample("Gear=Abyssal whip/Bag=Spade;Shark;Coins;Rune arrow;Steel arrow");
        stock.equipment.put(whip, 3);
        book.mode = Mode.Complete;
        assertEquals(Shape.Combined, book.shape(p));
        assertEquals(Shape.Categorized, book.shape(sample("Bag=Spade")));
        for (Shape shape : Shape.values()) {
            book.shape = shape;
            Plan x = plan(p);
            assertEquals(shape.toString(), 6, x.grid.size());
            assertEquals(6, new HashSet<>(x.grid.values()).size());
        }
        book.shape = Shape.Combined;
        assertEquals(16, plan(p).rows.get(0).pos);
        assertEquals(4, plan(p).rows.get(1).pos);
        assertEquals(10, plan(p).rows.get(4).pos);
        assertEquals(7, plan(p).rows.get(5).pos);
        book.shape = Shape.Inventory;
        assertEquals(8, plan(p).rows.get(4).pos);
        book.shape = Shape.Zigzag;
        assertEquals(8, plan(p).rows.get(1).pos);
        assertEquals(1, plan(p).rows.get(2).pos);
        book.shape = Shape.Custom;
        book.change(p).positions.put(0, 7);
        book.change(p).positions.put(1, 7);
        assertEquals(Integer.valueOf(whip), plan(p).grid.get(7));
        assertEquals(Integer.valueOf(spade), plan(p).grid.get(8));
    }

    @Test
    public void preferencesScopeAndSubscriptionsWorkTogether() {
        Pack w = c.all.get("b-scorpia");
        assertNotNull(w);
        book.scope = Scope.Essential;
        assertFalse(book.visible(w));
        book.scope = Scope.Complete;
        assertTrue(book.visible(w));
        book.hideWild = true;
        assertFalse(book.visible(w));
        book.subscriptions.add(w.category);
        book.hidden.add(w.key);
        book.index(c);
        assertFalse(book.enabled.contains(w.key));
        book.enable(w, true);
        assertTrue(book.active(w));
        assertTrue(book.visible(w));
        book.change(w).folder = "My bosses";
        assertEquals("My bosses", book.folder(w));
        book.muted.add("My bosses");
        assertFalse(book.active(w));
        book.folders = Folders.Automatic;
        assertTrue(book.active(w));
        assertEquals(w.category, book.folder(w));
        book.pinned.add(w.key);
        book.enable(w, false);
        assertFalse(book.pinned.contains(w.key));
        assertFalse(book.active(w));
    }

    @Test
    public void editsRestoreWithoutModifyingOriginalOrLeakingNotes() {
        Pack orig = c.all.get("b-vorkath");
        Pack mine = book.save(c, orig.key, "My trip", "Gear=Dragon scimitar/Kit=Shark");
        book.change(mine).note = "Private note";
        book.change(mine).mode = Mode.Personal;
        book.change(mine).shape = Shape.Inventory;
        book.change(mine).positions.put(0, 7);
        book.enable(mine, true);
        assertEquals(orig.category, mine.category);
        assertEquals(orig.activity, mine.activity);
        assertFalse(c.exportPack(mine).contains("Private note"));
        assertNotEquals(orig.definition, mine.definition);
        String data = GSON.toJson(book);
        assertFalse(data.contains("\"collection\""));
        Book restored = Book.read(GSON, data, c);
        Pack local = restored.collection.get(mine.key);
        assertEquals(Mode.Personal, restored.mode(local));
        assertEquals(Shape.Inventory, restored.shape(local));
        assertEquals(Integer.valueOf(7), restored.pref(local).positions.get(0));
        assertTrue(restored.active(local));
        restored.reset(c, local);
        assertEquals(orig.definition, restored.collection.get(orig.key).definition);
        assertEquals(mine.definition, book.collection.get(orig.key).definition);
        assertSame(orig, c.all.get(orig.key));
    }

    @Test
    public void invalidDraftIsIsolatedAndCustomRemovalCleansUp() {
        Pack original = c.all.get("b-vorkath");
        book.change(original).edit = "Bad=Invalid item name";
        book.index(c);
        assertTrue(book.broken.containsKey(original.key));
        assertEquals(original.definition, book.collection.get(original.key).definition);
        Pack p = book.save(c, "custom-1", "Custom", "Kit=Spade");
        book.enable(p, true);
        book.pinned.add(p.key);
        book.favorites.add(p.key);
        Book.remember(book.recent, p.key, 3);
        assertThrows(
                IllegalArgumentException.class,
                () -> book.save(c, p.key, "Custom", "Kit=Invalid item name"));
        assertEquals(p.definition, book.collection.get(p.key).definition);
        book.reset(c, p);
        assertFalse(book.collection.containsKey(p.key));
        assertFalse(book.enabled.contains(p.key));
        assertFalse(book.pinned.contains(p.key));
        assertFalse(book.favorites.contains(p.key));
        assertFalse(book.recent.contains(p.key));
    }

    @Test
    public void recentHistoryIsUniqueAndBounded() {
        List<String> history = new ArrayList<>();
        for (String x : List.of("A", "B", "C", "B", "D")) Book.remember(history, x, 3);
        assertEquals(List.of("D", "B", "C"), history);
    }

    @Test
    public void allLayoutShapesKeepOwnedContentWithGapsAndEmptyBanks() {
        Pack p = sample("Gear=Abyssal whip;Fire cape/Kit=Spade;Shark;Coins");
        stock.equipment.put(whip, 3);
        stock.equipment.put(c.id("Fire cape"), 1);
        for (Mode m : Mode.values()) {
            book.mode = m;
            for (Shape shape : Shape.values()) {
                book.shape = shape;
                stock.bank.clear();
                stock.bag.clear();
                stock.worn.clear();
                Plan empty = plan(p);
                assertEquals(0, empty.ready);
                assertTrue(
                        java.util.Arrays.stream(empty.layout(false, stock)).noneMatch(i -> i > 0));
                stock.bank.put(shark, 1);
                stock.bank.put(whip, 1);
                stock.worn.put(c.id("Fire cape"), 1);
                stock.bag.put(spade, 1);
                Plan observed = plan(p);
                assertEquals(4, observed.ready);
                assertEquals(5, observed.required);
                assertEquals(
                        2L,
                        java.util.Arrays.stream(observed.layout(false, stock))
                                .filter(i -> i > 0)
                                .count());
                assertTrue(observed.grid.containsValue(whip));
                assertTrue(observed.grid.containsValue(shark));
            }
        }
    }

    @Test
    public void locksAndPositionsResetWhenSlotDefinitionsChange() {
        Pack original = book.save(c, "user-a", "First", "Gear=Abyssal whip|Dragon scimitar");
        Pref pref = book.change(original);
        pref.locks.put(0, whip);
        pref.positions.put(0, 14);
        pref.ignored.add(0);
        pref.fills.put(0, scim);
        pref.note = "Keep this";
        Pack edited = book.save(c, original.key, "Called again", "Gear=Rune crossbow");
        Pref updated = book.pref(edited);
        assertTrue(updated.locks.isEmpty());
        assertTrue(updated.positions.isEmpty());
        assertTrue(updated.ignored.isEmpty());
        assertTrue(updated.fills.isEmpty());
        assertEquals("Keep this", updated.note);
        assertEquals(1, book.custom.size());
    }

    @Test
    public void importedPackContainsOnlyItsTitleAndDefinition() {
        Pack p = book.save(c, "user-a", "Reusable", "Kit=5*Shark;?Spade");
        book.enable(p, true);
        book.pinned.add(p.key);
        book.change(p).folder = "Private folder";
        book.change(p).note = "Never share";
        book.change(p).locks.put(0, shark);
        String text = c.exportPack(p);
        assertEquals("BTP1\tReusable\tKit=5*Shark;?Spade", text);
        Pack copy = c.importPack("user-b", text);
        Book other = Book.read(GSON, "", c);
        assertFalse(other.collection.containsKey(p.key));
        assertFalse(other.collection.containsKey(copy.key));
        other.save(c, copy.key, copy.title, copy.definition);
        assertFalse(other.active(copy));
        assertTrue(other.pref(copy).locks.isEmpty());
        assertTrue(other.pref(copy).folder.isEmpty());
        assertTrue(other.pref(copy).note.isEmpty());
        assertFalse(book.collection.containsKey(copy.key));
    }

    @Test
    public void distinctVariationIDsResolveFromBankWithoutCreatingExtraRequirements() {
        int base = c.id("Slayer helmet (i)");
        int version =
                c.variants.get(base).stream().filter(id -> id != base).findFirst().orElseThrow();
        stock.bank.put(version, 1);
        Pack p = sample("Gear=Slayer helmet (i)|Black mask (i)");
        book.mode = Mode.Best;
        Plan result = plan(p);
        assertEquals(1, result.ready);
        assertEquals(1, result.required);
        assertEquals(version, result.rows.get(0).item);
        assertEquals(base, result.rows.get(0).base);
        assertTrue(result.grid.containsValue(version));
    }
}
