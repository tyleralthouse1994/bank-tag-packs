package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import net.runelite.client.ui.laf.RuneLiteLAF;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

/** Renders lightweight Swing content only. No client, credentials or desktop windows. */
public class UiTest {
    private static Catalog catalog;
    private static LookAndFeel original;

    @BeforeClass
    public static void load() throws Exception {
        catalog = new Catalog();
        SwingUtilities.invokeAndWait(
                () -> {
                    original = UIManager.getLookAndFeel();
                    assertTrue(RuneLiteLAF.setup());
                });
    }

    @AfterClass
    public static void restoreTheme() throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    try {
                        UIManager.setLookAndFeel(original);
                    } catch (UnsupportedLookAndFeelException ex) {
                        throw new AssertionError(ex);
                    }
                });
    }

    private static void session(Consumer<LibraryPanel> test) throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    LibraryPanel v =
                            new LibraryPanel(null, catalog, new Planner(catalog), new Gson());
                    v.installer =
                            (panel, owner, profile, linked, label, icon, cells, done) ->
                                    done.accept(NativeTabs.title(label), "Added " + label);
                    try {
                        test.accept(v);
                    } finally {
                        v.dispose();
                    }
                });
    }

    private static <T> List<T> find(Container parent, Class<T> cls) {
        List<T> out = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            if (cls.isInstance(child)) out.add(cls.cast(child));
            if (child instanceof Container) out.addAll(find((Container) child, cls));
        }
        return out;
    }

    private static JButton button(Container parent, String text) {
        return find(parent, JButton.class).stream()
                .filter(b -> text.equals(b.getActionCommand()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Button unavailable: " + text));
    }

    private static boolean label(Container parent, String text) {
        return find(parent, JLabel.class).stream()
                .anyMatch(b -> text.equals(b.getText()) || text.equals(b.getToolTipText()));
    }

    private static void choose(Container parent, Enum<?> value) {
        for (JComboBox<?> picker : find(parent, JComboBox.class)) {
            if (value.getDeclaringClass().isInstance(picker.getSelectedItem())) {
                picker.setSelectedItem(value);
                return;
            }
        }
        fail("Missing picker for " + value);
    }

    private static void arrange(Container c) {
        c.doLayout();
        for (Component child : c.getComponents())
            if (child instanceof Container) arrange((Container) child);
    }

    private static void assertFits(JComponent control, String caption, int iconWidth) {
        if (caption == null || caption.isEmpty()) return;
        Insets insets = control.getInsets();
        int width = control.getWidth() - insets.left - insets.right - iconWidth;
        int height = control.getHeight() - insets.top - insets.bottom;
        View html = (View) control.getClientProperty(BasicHTML.propertyKey);
        if (html == null)
            assertTrue(
                    caption + " clipped at " + width,
                    control.getFontMetrics(control.getFont()).stringWidth(caption) <= width);
        else {
            assertTrue(
                    caption + " clipped at " + width, html.getPreferredSpan(View.X_AXIS) <= width);
            assertTrue(
                    caption + " clipped at " + height,
                    html.getPreferredSpan(View.Y_AXIS) <= height);
        }
    }

    private static void paint(JComponent view, String name) {
        boolean sidebar = view instanceof LibraryPanel;
        int w = 225;
        int h = sidebar ? 672 : 516;
        view.setSize(w, h);
        arrange(view);
        arrange(view);
        BufferedImage pixels = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = pixels.createGraphics();
        try {
            view.printAll(g);
        } finally {
            g.dispose();
        }
        for (JButton b : find(view, JButton.class)) assertFits(b, b.getText(), 0);
        for (JLabel l : find(view, JLabel.class)) assertFits(l, l.getText(), 0);
        assertTrue(
                name,
                find(view, JScrollPane.class).stream()
                        .anyMatch(
                                p ->
                                        p.getViewport().getWidth() > 120
                                                && p.getViewport().getHeight() > 150));
        long colors =
                java.util.Arrays.stream(pixels.getRGB(0, 0, w, h, null, 0, w)).distinct().count();
        assertTrue(name + " rendered no controls", colors > 5);
    }

    @Test
    public void sidebarFitsLongCaptionsAndQuantitiesAtRuneLiteWidth() throws Exception {
        session(
                v -> {
                    v.book.scope = Scope.Complete;
                    v.book.iconSize = 32;
                    Pack p = catalog.all.get("b-toa-expert");
                    v.book.enable(p, true);
                    v.book.recent.add(p.key);
                    v.go(0);
                    paint(v, "recent");
                    assertTrue(label(v, v.matches().size() + " layouts"));
                    JButton recent = button(v, p.label());
                    assertFits(recent, recent.getText(), v.book.iconSize + recent.getIconTextGap());
                    recent.doClick(0);
                    paint(v, "raid");
                    assertFits(
                            button(v, "Imbued Saradomin cape"),
                            button(v, "Imbued Saradomin cape").getText(),
                            0);
                    v.book.favorites.add(p.key);
                    v.go(2);
                    paint(v, "favorites");
                    v.go(1);
                    paint(v, "enabled");
                    Pack custom =
                            v.book.save(
                                    catalog,
                                    "long",
                                    "Fishing & cooking " + "W".repeat(48),
                                    "Important supplies for the fishing trip=999999999*Coins");
                    v.stock.known = true;
                    v.stock.bank.put(custom.icon(), 500000000);
                    v.inspect(custom);
                    paint(v, "long");
                    assertTrue(
                            find(v, JLabel.class).stream()
                                    .anyMatch(
                                            l -> "500000000/999999999".equals(l.getToolTipText())));
                });
    }

    @Test
    public void browseAndNavigateWithoutModifyingAPack() throws Exception {
        session(
                v -> {
                    paint(v, "browse");
                    assertTrue(label(v, "Bank Tag Packs"));
                    int before = v.matches().size();
                    choose(v, Scope.Complete);
                    assertTrue(v.matches().size() >= before);
                    v.search.setText("Vorkath");
                    v.refresh(0);
                    assertTrue(v.matches().stream().anyMatch(p -> p.key.equals("b-vorkath")));
                    paint(v, "search");
                    button(v, "Add").doClick(0);
                    assertEquals(1, v.links.pending.size());
                    assertTrue(label(v, "Queued for your next bank visit"));
                    button(v, "Cancel queued tab").doClick(0);
                    assertTrue(v.links.pending.isEmpty());
                    button(v, v.matches().get(0).label()).doClick(0);
                    assertNotNull(v.detail);
                    assertTrue(v.book.enabled.isEmpty());
                    assertTrue(button(v, "Add").isEnabled());
                    paint(v, "detail");
                    button(v, "‹ Back").doClick(0);
                    assertNull(v.detail);
                    assertEquals("Vorkath", v.search.getText());
                    button(v, "My packs").doClick(0);
                    assertTrue(v.search.getText().isEmpty());
                    assertTrue(v.matches().isEmpty());
                    button(v, "Browse all categories").doClick(0);
                    assertEquals(0, v.tab);
                });
    }

    @Test
    public void nestedCategoriesAndBulkSelectionDoNotImplicitlyEnablePacks() throws Exception {
        session(
                v -> {
                    choose(v, Scope.Complete);
                    find(v, JButton.class).stream()
                            .filter(b -> String.valueOf(b.getActionCommand()).contains("Bosses"))
                            .findFirst()
                            .orElseThrow()
                            .doClick(0);
                    find(v, JButton.class).stream()
                            .filter(b -> String.valueOf(b.getActionCommand()).startsWith("+ "))
                            .findFirst()
                            .orElseThrow()
                            .doClick(0);
                    assertTrue(button(v, "Add").isEnabled());
                    paint(v, "category");
                    v.search.setText("Vorkath");
                    v.refresh(0);
                    button(v, "Select").doClick(0);
                    button(v, "Select results").doClick(0);
                    assertFalse(v.selected.isEmpty());
                    assertEquals(v.matches().size(), v.selected.size());
                    assertTrue(v.selected.contains("b-vorkath"));
                    paint(v, "bulk");
                    button(v, "Done").doClick(0);
                    assertTrue(v.selected.isEmpty());
                    assertTrue(v.book.enabled.isEmpty());
                });
    }

    @Test
    public void paletteChangesAndPerPackSelectors() throws Exception {
        session(
                v -> {
                    Pack p = catalog.all.get("b-vorkath");
                    v.stock.known = true;
                    v.stock.open = true;
                    v.stock.bank.put(p.icon(), 1);
                    v.inspect(p);
                    button(v, "Add").doClick(0);
                    assertTrue(v.book.enabled.contains(p.key));
                    for (Palette theme : Palette.values()) {
                        v.book.palette = theme;
                        v.header();
                        v.refresh(0);
                        paint(v, "theme-" + theme);
                        assertEquals(v.bg, v.getBackground());
                    }
                    for (Mode mode : Mode.values()) {
                        choose(v, mode);
                        assertEquals(mode, v.book.mode(p));
                        paint(v, "mode-" + mode);
                    }
                    for (Shape shape : Shape.values()) {
                        choose(v, shape);
                        assertEquals(shape, v.book.pref(p).shape);
                        paint(v, "shape-" + shape);
                    }
                    button(v, "View tab").doClick(0);
                    assertEquals(1, v.links.names.size());
                    v.book.favorites.add(p.key);
                    assertTrue(v.book.recent.contains(p.key));
                    button(v, "Favorites").doClick(0);
                    assertEquals(List.of(p), v.matches());
                    v.book.enable(p, false);
                    assertTrue(v.links.names.containsKey(p.key));
                    assertFalse(v.book.enabled.contains(p.key));
                    assertFalse(v.book.pinned.contains(p.key));
                    assertEquals(List.of(p), v.matches());
                });
    }

    @Test
    public void galleryFiltersAndOpensOnlyTheChosenPack() throws Exception {
        session(
                v -> {
                    Pack p = catalog.all.get("b-vorkath");
                    v.stock.open = v.stock.known = true;
                    v.stock.bank.put(p.icon(), 1);
                    for (Pack kit : catalog.all.values())
                        if (kit.category.equals(p.category) && v.book.enabled.size() < 14)
                            v.book.enable(kit, true);
                    v.book.enable(p, true);
                    v.book.pinned.add(p.key);
                    JComponent gallery = v.gallery();
                    for (Gallery style : Gallery.values()) {
                        choose(gallery, style);
                        assertEquals(style, v.book.gallery);
                        paint(gallery, "gallery-" + style);
                    }
                    choose(gallery, Gallery.Classic);
                    JTextField query = find(gallery, JTextField.class).get(0);
                    query.setText("impossible source word 7yx");
                    assertTrue(
                            label(
                                    gallery,
                                    "No packs found. Choose Browse to explore the catalog."));
                    query.setText("vorkath");
                    JComboBox<?> source =
                            find(gallery, JComboBox.class).stream()
                                    .filter(combo -> combo.getSelectedItem() instanceof String)
                                    .findFirst()
                                    .orElseThrow();
                    source.setSelectedItem("Pinned");
                    button(gallery, p.label()).doClick(0);
                    assertEquals(p.key, v.detail);
                    assertTrue(v.book.recent.isEmpty());
                });
    }

    @Test
    public void addedRecentAndFavoritesStayAboveCategoriesWithNoDuplicateRows() throws Exception {
        session(
                v -> {
                    Pack favorite = catalog.all.get("b-vorkath-xbow");
                    Pack recent = catalog.all.get("b-cox");
                    v.stock.open = v.stock.known = true;
                    v.stock.bank.put(favorite.icon(), 1);
                    v.stock.bank.put(recent.icon(), 1);
                    v.tabClick(favorite);
                    v.book.favorites.add(favorite.key);
                    v.tabClick(recent);
                    v.go(0);
                    paint(v, "shortcuts");
                    assertEquals(2, v.links.names.size());
                    assertEquals(List.of(recent.key, favorite.key), v.book.recent);
                    List<JLabel> labels = find(v, JLabel.class);
                    List<String> headlines = new ArrayList<>();
                    labels.forEach(l -> headlines.add(l.getText()));
                    assertTrue(headlines.contains("FAVORITES"));
                    assertTrue(headlines.indexOf("FAVORITES") < headlines.indexOf("RECENT"));
                    assertTrue(headlines.indexOf("RECENT") < headlines.indexOf("CATEGORIES"));
                    assertEquals(
                            1,
                            find(v, JButton.class).stream()
                                    .filter(x -> favorite.label().equals(x.getActionCommand()))
                                    .count());
                    button(v, favorite.label()).doClick(0);
                    assertEquals(favorite.key, v.detail);
                });
    }

    @Test
    public void stackRemindersAndTripControlsFitTheSidebarWithoutQuantities() throws Exception {
        session(
                v -> {
                    Pack p =
                            v.book.save(
                                    catalog,
                                    "trip",
                                    "Outing",
                                    "Kit=713*Death rune;520*Diamond dragon bolts (e);19*Manta ray");
                    v.stock.open = v.stock.known = true;
                    v.stock.bank.put(catalog.id("Death rune"), 77);
                    v.stock.bank.put(catalog.id("Diamond dragon bolts (e)"), 200);
                    v.stock.bag.put(catalog.id("Diamond dragon bolts (e)"), 5);
                    v.stock.bank.put(catalog.id("Manta ray"), 4);
                    v.inspect(p);
                    paint(v, "reminders");
                    assertTrue(button(v, "Compare").isEnabled());
                    assertTrue(button(v, "Plan 1 trip").isEnabled());
                    String death = button(v, "Death rune").getToolTipText();
                    assertTrue(death.contains("Restock"));
                    assertFalse(death.matches(".*[0-9].*"));
                    String bolts = button(v, "Diamond dragon bolts (e)").getToolTipText();
                    assertTrue(bolts.contains("Top up"));
                    assertFalse(bolts.matches(".*[0-9].*"));
                    assertTrue(
                            button(v, "Manta ray")
                                    .getToolTipText()
                                    .contains("4 to take · 15 short"));
                    assertTrue(
                            find(v, JLabel.class).stream()
                                    .noneMatch(
                                            l ->
                                                    "77/713".equals(l.getToolTipText())
                                                            || "205/520"
                                                                    .equals(l.getToolTipText())));
                    v.inspect(catalog.all.get("r-herb-runs-all-patches"));
                    paint(v, "patch controls");
                    assertTrue(button(v, "10 patches").isEnabled());
                });
    }

    @Test
    public void importIsPrivateAndCustomNavigationIsReversible() throws Exception {
        session(
                v -> {
                    int before = catalog.all.size();
                    Pack nativePack =
                            Tools.nativePack(
                                    catalog, "banktags,1,Shark run,385,layout,0,385,9,952");
                    Pack imported = catalog.importPack("private", catalog.exportPack(nativePack));
                    assertEquals("Shark run", imported.title);
                    assertEquals(2, imported.slots.size());
                    assertThrows(
                            IllegalArgumentException.class,
                            () ->
                                    Tools.nativePack(
                                            catalog,
                                            "banktags,1,Duplicate,385,layout,1,385,1,952"));
                    assertThrows(
                            IllegalArgumentException.class,
                            () -> catalog.importPack("bad", "BTP1\tOops\tBag=Not an item"));
                    v.book.save(catalog, imported.key, imported.title, imported.definition);
                    button(v, "Custom").doClick(0);
                    assertTrue(button(v, "Import").isEnabled());
                    assertEquals(1, v.matches().size());
                    paint(v, "custom");
                    find(v, JButton.class).stream()
                            .filter(
                                    x ->
                                            (imported.category + " • " + imported.label())
                                                    .equals(x.getToolTipText()))
                            .findFirst()
                            .orElseThrow()
                            .doClick(0);
                    assertEquals("private", v.detail);
                    v.stock.open = v.stock.known = true;
                    v.stock.bank.put(imported.icon(), 1);
                    button(v, "Add").doClick(0);
                    button(v, "My packs").doClick(0);
                    assertEquals("private", v.matches().get(0).key);
                    v.switchPage("Other");
                    assertNull(v.detail);
                    assertTrue(v.book.custom.isEmpty());
                    assertTrue(v.book.enabled.isEmpty());
                    assertEquals(before, catalog.all.size());
                });
    }

    @Test
    public void queuedAddUsesNextSnapshotAndReviewStaysInsideTheSidebar() throws Exception {
        session(
                v -> {
                    Pack p = catalog.all.get("b-nex");
                    v.inspect(p);
                    button(v, "Add").doClick(0);
                    assertTrue(v.links.pending.contains(p.key));
                    Planner.Stock stock = new Planner.Stock();
                    stock.known = stock.open = true;
                    stock.bank.put(p.icon(), 1);
                    stock.bank.put(catalog.id("Prayer potion(2)"), 4);
                    v.update(null, stock);
                    assertEquals("nex crossbow mass", v.links.names.get(p.key));
                    assertTrue(v.links.pending.isEmpty());
                    button(v, "Bank review").doClick(0);
                    paint(v, "review");
                    assertTrue(label(v, "Bank review"));
                    assertTrue(
                            find(v, JLabel.class).stream()
                                    .anyMatch(
                                            l ->
                                                    String.valueOf(l.getText())
                                                            .contains("decanting")));
                    button(v, "‹ Back").doClick(0);
                    assertEquals(p.key, v.detail);
                    button(v, "Restock").doClick(0);
                    paint(v, "restock");
                    assertTrue(v.restocking);
                    assertTrue(
                            find(v, JButton.class).stream()
                                    .noneMatch(
                                            b ->
                                                    List.of(
                                                                    "Use once",
                                                                    "Enable",
                                                                    "Settings",
                                                                    "☆",
                                                                    "Open")
                                                            .contains(b.getActionCommand())));
                    stock.tabs.clear();
                    v.update(null, stock);
                    v.refresh();
                    assertTrue(v.links.names.isEmpty());
                    assertTrue(button(v, "Add").isEnabled());
                });
    }

    @Test
    public void sidebarPagesAndSavedRevisionFitAtStandardWidth() throws Exception {
        session(
                v -> {
                    Pack p = catalog.all.get("b-nex");
                    v.stock = NativeTabsTest.nexStock(p);
                    int coif = catalog.id("Karil's coif");
                    v.stock.equipment.put(coif, 0);
                    v.stock.untagged.add(p.icon());
                    v.go(0);
                    for (String screen :
                            List.of("Filters", "Tools", "Profiles", "Supplies", "Global items")) {
                        v.showPage(screen);
                        paint(v, screen);
                        v.back();
                    }
                    v.inspect(p);
                    button(v, "Add").doClick(0);
                    v.stock.bank.remove(13441);
                    v.refresh();
                    button(v, "Review tab changes").doClick(0);
                    paint(v, "update");
                    v.back();
                    button(v, "Gear idea").doClick(0);
                    paint(v, "guide");
                    button(v, "Create custom copy").doClick(0);
                    assertEquals(1, v.book.custom.size());
                    Pack copy = v.book.collection.get(v.detail);
                    v.book.save(catalog, copy.key, "My next edit", copy.definition);
                    v.refresh();
                    button(v, "Version history").doClick(0);
                    paint(v, "history");
                    button(v, "Restore this version").doClick(0);
                    assertEquals(copy.title, v.book.collection.get(copy.key).title);
                    v.bankReview();
                    paint(v, "untagged");
                });
    }

    @Test
    public void filtersApplyAndCanBeClearedWithoutClosingSearch() throws Exception {
        session(
                v -> {
                    v.stock = NativeTabsTest.nexStock(catalog.all.get("b-nex"));
                    v.search.setText("Nex");
                    v.refresh();
                    button(v, "Filters").doClick(0);
                    find(v, JComboBox.class).get(1).setSelectedItem("Ready");
                    button(v, "Apply").doClick(0);
                    assertEquals(1, v.matches().size());
                    assertEquals("b-nex", v.matches().get(0).key);
                    button(v, "Filtered").doClick(0);
                    button(v, "Clear all").doClick(0);
                    assertEquals("All", v.filter);
                    assertTrue(v.search.getText().isEmpty());
                });
    }

    @Test
    public void inlinePackOptionsAndPlanningReturnToSamePack() throws Exception {
        session(
                v -> {
                    Pack p = catalog.all.get("b-nex");
                    v.stock = NativeTabsTest.nexStock(p);
                    v.inspect(p);
                    button(v, "More").doClick(0);
                    paint(v, "options");
                    button(v, "Notes and icon").doClick(0);
                    paint(v, "notes");
                    find(v, JTextField.class).get(0).setText("Shark");
                    button(v, "Save notes and icon").doClick(0);
                    assertEquals(catalog.id("Shark"), v.book.pref(p).icon);
                    button(v, "Plan 1 trip").doClick(0);
                    paint(v, "trip");
                    find(v, JTextField.class).get(0).setText("4");
                    button(v, "Save trip plan").doClick(0);
                    assertEquals(4, v.book.pref(p).trips);
                    assertTrue(v.restocking);
                    assertEquals(p.key, v.detail);
                    button(v, "More").doClick(0);
                    button(v, "Save to Favorites").doClick(0);
                    assertTrue(v.book.favorites.contains(p.key));
                });
    }
}
