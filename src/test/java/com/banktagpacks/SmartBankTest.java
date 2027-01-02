package com.banktagpacks;

import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import com.google.gson.Gson;

import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.tabs.Layout;

import org.junit.*;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.BiConsumer;

import javax.swing.SwingUtilities;

public class SmartBankTest {
    static Catalog c;
    Book b;
    Stock s;
    Planner planner;

    @BeforeClass
    public static void load() throws Exception {
        c = new Catalog();
    }

    @Before
    public void reset() {
        b = Book.read(new Gson(), null, c);
        s = new Stock();
        s.known = s.open = true;
        planner = new Planner(c);
    }

    int id(String item) {
        return c.id(item);
    }

    int add(String name, int count) {
        int id = id(name);
        s.bank.put(id, count);
        return id;
    }

    Plan plan(Pack p) {
        return planner.plan(p, b, s);
    }

    Pack custom(String data) {
        return b.save(c, "mine", "Trip", data);
    }

    void stock(Pack p) {
        for (Slot slot : p.slots) s.bank.put(slot.choices.get(0), slot.amount);
    }

    @Test
    public void starterAndMaxAreDirectChoicesInEssential() {
        Pack low = c.all.get("b-barrows-iron"), max = c.all.get("b-barrows-max");
        b.scope = Book.Scope.Essential;
        assertTrue(b.visible(low) && b.visible(max));
        assertTrue(low.matches("barrows ironman"));
        assertTrue(max.matches("barrows bis"));
        stock(low);
        b.account = Book.Account.Ironman;
        add("Mystic robe top", 1);
        add("Blue wizard robe", 1);
        s.levels.put("Magic", 25);
        s.levels.put("Defence", 10);
        add("Green d'hide chaps", 1);
        s.levels.put("Ranged", 40);
        assertTrue(plan(low).grid.containsValue(id("Blue wizard robe")));
        assertFalse(plan(low).grid.containsValue(id("Mystic robe top")));
        assertEquals(28, plan(low).inventory);
        assertSame(low, Discovery.pick(List.of(max, low), planner, b, s));
        s.levels.clear();
        stock(max);
        b.account = Book.Account.Main;
        assertTrue(plan(max).ready());
        assertEquals(28, plan(max).inventory);
        assertSame(max, Discovery.pick(List.of(low, max), planner, b, s));
        assertTrue(max.slots.stream().allMatch(x -> x.choices.size() == 1));
        assertEquals(0, plan(max).upgrades);
    }

    @Test
    public void fillOnlyReservedRequiredCellsAndOnlyUpToStock() {
        Pack p = custom("Gear=Abyssal whip/Supplies=4*Shark;?Lobster");
        add("Abyssal whip", 1);
        add("Shark", 1);
        Plan old = plan(p);
        int[] saved = NativeTabs.positions(old), goals = SmartBank.targets(old);
        assertNull(SmartBank.fill(saved, goals, old, s));
        add("Shark", 3);
        add("Lobster", 1);
        int[] result = SmartBank.fill(saved, goals, plan(p), s);
        assertNotNull(result);
        assertEquals(3, Arrays.stream(result).filter(v -> v == id("Shark")).count());
        assertFalse(Arrays.stream(result).anyMatch(v -> v == id("Lobster")));
        for (int i = 0; i < saved.length; i++) if (saved[i] > 0) assertEquals(saved[i], result[i]);
        assertNull(SmartBank.fill(result, goals, plan(p), s));
        s.open = false;
        assertNull(SmartBank.fill(saved, goals, plan(p), s));
    }

    @Test
    public void upgradesNeverOverwriteSlotsOrAutoFillASpare() {
        Pack p = custom("Gear=Zaryte crossbow|Armadyl crossbow/Supplies=Shark");
        b.enable(p, true);
        add("Armadyl crossbow", 1);
        planner.baseline(p, b, s);
        Plan original = plan(p);
        int[] saved = NativeTabs.positions(original);
        add("Zaryte crossbow", 1);
        Plan next = plan(p);
        assertEquals(1, next.upgrades);
        assertEquals(
                id("Armadyl crossbow"),
                next.rows.stream().filter(e -> e.primary).findFirst().get().item);
        assertNull(SmartBank.fill(saved, SmartBank.targets(original), next, s));
        assertNull(SmartBank.fill(saved, null, next, s));
        b.change(p).fills.put(0, id("Zaryte crossbow"));
        assertEquals(0, plan(p).upgrades);
    }

    @Test
    public void suppliesRetainOneTripAndProtectReserve() {
        Pack p = custom("Gear=Abyssal whip/Supplies=26*Shark;2*Prayer potion(4)");
        add("Shark", 29);
        add("Prayer potion(4)", 5);
        add("Prayer potion(3)", 2);
        add("Cooked karambwan", 1);
        add("Stamina potion(4)", 1);
        b.supplies.put(SupplyPolicy.COMBO, "Cooked karambwan");
        b.supplies.put(SupplyPolicy.STAMINA, "Bring one");
        b.supplies.put(SupplyPolicy.DOSE, "3 doses");
        b.reserves = SupplyPolicy.parse(c, "Shark = 7");
        Plan plan = plan(p);
        assertEquals(28, plan.inventory);
        assertEquals(22, Collections.frequency(plan.grid.values(), id("Shark")));
        assertTrue(plan.grid.containsValue(id("Cooked karambwan")));
        assertTrue(plan.grid.containsValue(id("Stamina potion(4)")));
        assertTrue(plan.grid.containsValue(id("Prayer potion(3)")));
        assertEquals(Long.valueOf(2), new Restock(c, plan, s).shortage(id("Shark")));
        assertEquals(29, s.bank(id("Shark")));
        b.change(p).locks.put(1, id("Shark"));
        assertFalse(plan(p).grid.containsValue(id("Cooked karambwan")));
        assertThrows(IllegalArgumentException.class, () -> SupplyPolicy.parse(c, "Shark = -1"));
    }

    @Test
    public void choosesBudgetFoodEscapeAndWornGear() {
        Pack p =
                b.save(
                        c,
                        "early",
                        "Budget run",
                        "Gear=Zaryte crossbow|Armadyl crossbow/Escape=Teleport to"
                            + " house/Supplies=5*Shark");
        add("Zaryte crossbow", 1);
        s.worn.put(id("Armadyl crossbow"), 1);
        add("Lobster", 10);
        add("Varrock teleport", 2);
        add("Shark", 10);
        b.mode = Book.Mode.Best;
        b.supplies.put(SupplyPolicy.BUDGET, "Lobster");
        b.supplies.put(SupplyPolicy.WORN, "Prefer worn");
        b.supplies.put(SupplyPolicy.ESCAPE, "Varrock teleport");
        Plan result = plan(p);
        assertTrue(result.ready());
        assertEquals(id("Armadyl crossbow"), result.rows.get(0).item);
        assertEquals(id("Lobster"), result.rows.get(2).item);
        assertTrue(result.grid.containsValue(id("Varrock teleport")));
    }

    @Test
    public void shortlistAvoidsHiddenMutedAndDuplicateActivities() {
        Pack p = c.all.get("b-nex");
        stock(p);
        LibraryPanel.Links links = new LibraryPanel.Links();
        List<SmartBank.Match> picks = SmartBank.shortlist(c, planner, b, s, links);
        assertTrue(picks.stream().anyMatch(m -> m.pack == p));
        assertEquals(1, picks.stream().filter(m -> m.pack.activity.equals("Nex")).count());
        b.hidden.add(p.key);
        assertFalse(
                SmartBank.shortlist(c, planner, b, s, links).stream().anyMatch(m -> m.pack == p));
        b.hidden.clear();
        b.muted.add(p.category);
        assertFalse(
                SmartBank.shortlist(c, planner, b, s, links).stream().anyMatch(m -> m.pack == p));
        b.personalized = false;
        assertTrue(SmartBank.shortlist(c, planner, b, s, links).isEmpty());
    }

    @Test
    public void indicatorsFollowActiveTabAndStopAfterBankEdits() {
        Pack p = custom("Gear=Abyssal whip/Supplies=3*Shark");
        add("Abyssal whip", 1);
        add("Shark", 2);
        s.activeTag = "trip";
        b.markReady = true;
        b.change(p).locks.put(0, id("Abyssal whip"));
        Plan plan = plan(p);
        int[] saved = NativeTabs.positions(plan);
        PackOverlay.Snapshot view =
                PackOverlay.snapshot(
                        "trip", saved, SmartBank.targets(plan), plan, b, b.pref(p), s, c);
        assertEquals(PackOverlay.LOW, view.flags[4]);
        assertEquals(PackOverlay.MISSING, view.flags[6]);
        assertEquals(PackOverlay.READY | PackOverlay.LOCK, view.flags[16]);
        Client client = mock(Client.class);
        BankTagsService service = mock(BankTagsService.class);
        Widget layer = mock(Widget.class);
        when(client.getWidget(InterfaceID.Bankmain.ITEMS)).thenReturn(layer);
        when(layer.getBounds()).thenReturn(new Rectangle(0, 0, 500, 300));
        when(service.getActiveTag()).thenReturn("trip");
        when(service.getActiveLayout()).thenReturn(new Layout("trip", saved));
        PackOverlay overlay = new PackOverlay(client, service);
        overlay.state = view;
        BufferedImage frame = new BufferedImage(500, 300, BufferedImage.TYPE_INT_ARGB);
        overlay.render(frame.createGraphics());
        assertTrue(Arrays.stream(frame.getRGB(0, 0, 500, 300, null, 0, 500)).anyMatch(v -> v != 0));
        when(service.getActiveLayout()).thenReturn(new Layout("trip", new int[] {385}));
        BufferedImage blank = new BufferedImage(500, 300, BufferedImage.TYPE_INT_ARGB);
        overlay.render(blank.createGraphics());
        assertFalse(
                Arrays.stream(blank.getRGB(0, 0, 500, 300, null, 0, 500)).anyMatch(v -> v != 0));
        b.indicators = false;
        assertNull(PackOverlay.snapshot("trip", saved, null, plan, b, b.pref(p), s, c));
    }

    @Test
    public void allThreeSyncSettingsAndRemovalAreRespected() throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    BankTagPacksPlugin host = mock(BankTagPacksPlugin.class);
                    LibraryPanel view = new LibraryPanel(host, c, planner, new Gson());
                    view.profile("test");
                    Pack p = custom("Gear=Abyssal whip/Supplies=3*Shark");
                    view.book = b;
                    b.enable(p, true);
                    add("Abyssal whip", 1);
                    s.tabs.add("trip");
                    view.links.names.put(p.key, "trip");
                    view.links.saved.put(p.key, NativeTabs.positions(plan(p)));
                    view.links.targets.put(p.key, SmartBank.targets(plan(p)));
                    add("Shark", 2);
                    b.sync = Book.Sync.Manual;
                    view.update("test", s);
                    b.sync = Book.Sync.Notify;
                    view.update("test", s);
                    verify(host, never())
                            .fill(any(), any(), any(), any(), any(), any(), any(), any());
                    doAnswer(
                                    call -> {
                                        BiConsumer<Boolean, String> done = call.getArgument(7);
                                        done.accept(true, "Filled");
                                        return null;
                                    })
                            .when(host)
                            .fill(any(), any(), any(), any(), any(), any(), any(), any());
                    b.sync = Book.Sync.FillEmpty;
                    view.update("test", s);
                    view.update("test", s);
                    verify(host, times(1))
                            .fill(any(), any(), any(), any(), any(), any(), any(), any());
                    assertEquals(
                            2,
                            Arrays.stream(view.links.saved.get(p.key))
                                    .filter(i -> i == id("Shark"))
                                    .count());
                    s.tabs.clear();
                    view.update("test", s);
                    assertFalse(view.links.names.containsKey(p.key));
                    assertTrue(view.links.targets.isEmpty());
                    verify(host, never())
                            .install(any(), any(), any(), any(), any(), anyInt(), any(), any());
                    view.dispose();
                });
    }
}
