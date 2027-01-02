package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.GridStyle.*;
import static com.banktagpacks.Planner.*;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import org.junit.*;

import java.util.*;

public class RaidAndStyleTest {
    private static Catalog c;
    private static Planner planner;
    private Book book;
    private Stock stock;

    @BeforeClass
    public static void catalog() throws Exception {
        c = new Catalog();
        planner = new Planner(c);
    }

    @Before
    public void setup() {
        book = Book.read(new Gson(), null, c);
        stock = new Stock();
        book.mode = Mode.Complete;
    }

    @Test
    public void fightGearAndEveryAlternativeHaveExplicitColors() {
        int count = 0;
        for (Pack p : c.all.values()) {
            if (!p.key.startsWith("b-")
                    && !p.category.equals("Slayer")
                    && !p.category.equals("Combat")) continue;
            Plan plan = planner.plan(p, book, stock);
            Map<Entry, GridStyle> styles = GridStyle.classify(c, plan);
            for (Entry e : plan.rows) {
                if (!Set.of("Gear", "Switches", "Special").contains(e.section)) continue;
                String message = p.key + " " + c.name(e.item);
                assertTrue(message, c.combatStyles.containsKey(e.item));
                assertNotNull(message, styles.get(e));
                count++;
            }
        }
        assertTrue(count > 5000);
    }

    @Test
    public void faceguardAndStyleSpecificSwitchesKeepTheirColor() {
        Pack p =
                c.custom(
                        "test",
                        "Roles",
                        "Gear=Twisted bow;Neitiznot faceguard;Barrows gloves;Dragon"
                            + " arrow/Switches=Osmumten's fang;Amulet of fury;Sanguine Scythe of"
                            + " Vitur;Blue Moon tassets;Elite void robe;Tumeken's shadow;Avernic"
                            + " treads (max)/Special=Armadyl godsword;Rune thrownaxe;Soulflame"
                            + " horn");
        Plan x = planner.plan(p, book, stock);
        Map<Entry, GridStyle> map = classify(c, x);
        assertEquals(
                List.of(
                        Ranged, Melee, Ranged, Ranged, Melee, Melee, Melee, Magic, Melee, Magic,
                        Magic, Melee, Ranged, Magic),
                x.rows.stream().map(map::get).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    public void selectedWeaponDrivesSharedGearEvenWithAlternativesDisplayed() {
        Pack p =
                c.custom(
                        "test",
                        "Roles",
                        "Gear=Abyssal whip|Twisted bow|Kodai wand;Slayer helmet (i);Barrows"
                                + " gloves;Lightbearer;Neitiznot faceguard");
        for (String name : List.of("Abyssal whip", "Twisted bow", "Kodai wand")) {
            stock.bank.clear();
            stock.bank.put(c.id(name), 1);
            Plan x = planner.plan(p, book, stock);
            Map<Entry, GridStyle> map = classify(c, x);
            GridStyle expected =
                    name.equals("Abyssal whip")
                            ? Melee
                            : name.equals("Twisted bow") ? Ranged : Magic;
            for (Entry e : x.rows)
                if (e.slot > 0)
                    assertEquals(c.name(e.item), e.slot == 4 ? Melee : expected, map.get(e));
        }
    }

    @Test
    public void teamsAndRolesAreDiscoverableInEachMode() {
        String[][] examples = {
            {"b-cox-312-hybrid", "cox 3+12 hybrid"},
            {"b-cox-cm5-chin", "cox cm 5s chins"},
            {"b-cox-cm-prep", "cox challenge mode trio prep"},
            {"b-cox-solo", "cox solo thralls"},
            {"b-tob-trio-freeze", "tob trios freeze"},
            {"b-tob-mdps", "tob normal 4s mdps"},
            {"b-tob-hmt5-north", "hmt 5 man north"},
            {"b-tob-hmt4-range", "tob hard mode 4s potshare"},
            {"b-tob-hmt3-south", "hmt trio mage freeze"}
        };
        for (String[] row : examples) assertTrue(row[1], c.all.get(row[0]).matches(row[1]));
    }

    @Test
    public void allRoleKitsHaveRoomToFreeAndCorrectPouchContents() {
        int cox = 0, tob = 0;
        for (Pack p : c.all.values()) {
            if (p.key.startsWith("b-cox")) cox++;
            else if (p.key.startsWith("b-tob")) tob++;
            else continue;
            assertTrue(
                    p.key,
                    p.slots.stream()
                            .anyMatch(
                                    slot ->
                                            slot.optional
                                                    && slot.choices.contains(c.id("Anglerfish"))));
            assertTrue(p.key, p.definition.contains("Divine rune pouch"));
            Plan plan = planner.plan(p, book, stock);
            assertEquals(p.key, 28, plan.inventory);
            long runes =
                    plan.rows.stream().filter(e -> e.primary && e.section.equals("Pouch")).count();
            assertTrue(p.key, runes >= 3 && runes <= 4);
            if (runes == 4) assertFalse(p.key, p.definition.contains("|Rune pouch"));
            if (p.key.startsWith("b-tob-hmt"))
                assertTrue(p.key, p.definition.contains("Sanfew serum(4)"));
            if (p.title.toLowerCase(Locale.ROOT).contains("freezer") && p.key.startsWith("b-tob")) {
                for (String r : List.of("Water rune", "Death rune", "Blood rune"))
                    assertTrue(p.key, p.definition.contains(r));
            }
            if (p.key.startsWith("b-cox-cm")) assertTrue(p.key, p.definition.contains("pickaxe"));
        }
        assertTrue(cox >= 26 && tob >= 29);
    }
}
