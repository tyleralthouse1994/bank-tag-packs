package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/** Renders lightweight Swing content only. No client, credentials or desktop windows. */
public class UiTest {
    private static Catalog catalog;

    @BeforeClass
    public static void load() throws IOException {
        catalog = new Catalog();
    }

    private static void session(Consumer<LibraryPanel> test) throws Exception {
        SwingUtilities.invokeAndWait(
                () -> {
                    LibraryPanel v =
                            new LibraryPanel(null, catalog, new Planner(catalog), new Gson());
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
                .filter(b -> text.equals(b.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Button unavailable: " + text));
    }

    private static boolean label(Container parent, String text) {
        return find(parent, JLabel.class).stream().anyMatch(b -> text.equals(b.getText()));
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

    private static void paint(JComponent view, String name) {
        boolean sidebar = view instanceof LibraryPanel;
        int w = sidebar ? 225 : 712;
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
                    button(v, "Use once").doClick(0);
                    assertNotNull(v.detail);
                    assertTrue(v.book.enabled.isEmpty());
                    assertTrue(label(v, "Open your bank to use this pack"));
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
                            .filter(b -> b.getText() != null && b.getText().contains("Bosses"))
                            .findFirst()
                            .orElseThrow()
                            .doClick(0);
                    find(v, JButton.class).stream()
                            .filter(b -> b.getText() != null && b.getText().startsWith("+ "))
                            .findFirst()
                            .orElseThrow()
                            .doClick(0);
                    assertTrue(button(v, "Enable recommended").isEnabled());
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
                    button(v, "Enable").doClick(0);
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
                    button(v, "Pin").doClick(0);
                    button(v, "☆ Save").doClick(0);
                    button(v, "Open").doClick(0);
                    assertTrue(v.book.pinned.contains(p.key));
                    assertTrue(v.book.recent.contains(p.key));
                    button(v, "Favorites").doClick(0);
                    assertEquals(List.of(p), v.matches());
                    button(v, "Disable").doClick(0);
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
                    assertEquals(List.of(p.key), v.book.recent);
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
                    button(v, "Enable").doClick(0);
                    button(v, "My packs").doClick(0);
                    assertEquals("private", v.matches().get(0).key);
                    v.switchPage("Other");
                    assertNull(v.detail);
                    assertTrue(v.book.custom.isEmpty());
                    assertTrue(v.book.enabled.isEmpty());
                    assertEquals(before, catalog.all.size());
                });
    }
}
