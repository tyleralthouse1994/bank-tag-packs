package com.banktagpacks;

import static com.banktagpacks.Planner.*;

import com.banktagpacks.Book.Shape;
import com.banktagpacks.Catalog.Pack;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;

import javax.swing.*;

/** Dense map of the same eight-column cells installed by NativeTabs. */
final class InlineLayout {
    private InlineLayout() {}

    static JPanel grid(LibraryPanel v, Pack p, Plan plan) {
        int size =
                Math.max(
                        v.book.shape(p) == Shape.Combined ? 56 : 8,
                        ((Collections.max(plan.grid.keySet()) + 8) / 8) * 8);
        List<Cell> slots = new ArrayList<>(Collections.nCopies(size, null));
        plan.cells.forEach(
                (index, cell) -> {
                    if (index < size) slots.set(index, cell);
                });
        JPanel grid = new JPanel(new GridLayout(0, 8, 1, 1));
        grid.setBackground(v.bg);
        LibraryPanel.bound(grid, size / 8 * 22);
        boolean single = plan.rows.stream().allMatch(e -> e.primary);
        Map<Entry, GridStyle> colors = GridStyle.classify(v.c, plan);
        for (int i = 0; i < size; i++) {
            int from = i;
            Cell cell = slots.get(i);
            JLabel label = new JLabel("", SwingConstants.CENTER);
            label.setOpaque(true);
            label.setBackground(v.tile.darker());
            grid.add(label);
            if (cell == null || !cell.visible) continue;
            Entry e = cell.entry;
            GridStyle style = colors.get(e);
            label.setBackground(style == null ? v.tile : style.tile);
            if (style != null)
                label.setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, style.edge));
            label.setToolTipText(
                    v.c.name(e.item)
                            + " · "
                            + e.section
                            + (single ? " · Drag to swap" : " · Choose Best to rearrange"));
            if (v.host != null) {
                JLabel image = new JLabel();
                image.addPropertyChangeListener(
                        "icon",
                        ev -> {
                            if (image.getIcon() instanceof ImageIcon)
                                label.setIcon(
                                        new ImageIcon(
                                                ((ImageIcon) image.getIcon())
                                                        .getImage()
                                                        .getScaledInstance(
                                                                21, 18, Image.SCALE_FAST)));
                        });
                v.host.picture(image, e.item);
            }
            if (!single || v.sidebar.open()) continue;
            label.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            label.addMouseListener(
                    new MouseAdapter() {
                        @Override
                        public void mouseReleased(MouseEvent event) {
                            if (!SwingUtilities.isLeftMouseButton(event) || !grid.isShowing())
                                return;
                            Point pt = SwingUtilities.convertPoint(label, event.getPoint(), grid);
                            Component target = grid.getComponentAt(pt);
                            if (target == null) return;
                            int to = grid.getComponentZOrder(target);
                            if (to < 0 || from == to) return;
                            Collections.swap(slots, from, to);
                            v.apply(
                                    () -> {
                                        v.book.archive(p);
                                        Book.Pref f = v.book.change(p);
                                        f.shape = Shape.Custom;
                                        plan.cells.forEach(
                                                (i, item) -> f.positions.put(item.key(), i));
                                        for (int i = 0; i < slots.size(); i++)
                                            if (slots.get(i) != null)
                                                f.positions.put(slots.get(i).key(), i);
                                    });
                        }
                    });
        }
        return grid;
    }

    static void toggleRestock(LibraryPanel v) {
        v.restocking = !v.restocking;
        v.refresh();
    }

    static void restock(LibraryPanel v, JPanel list, Plan plan, Restock restock) {
        v.addRow(
                list,
                v.heading(
                        "RESTOCK · " + plan.trips + (plan.trips == 1 ? " TRIP" : " TRIPS"),
                        v.gold,
                        11));
        if (restock.supplies.isEmpty() && restock.checks.isEmpty())
            v.addRow(list, v.heading("No supplies or charges to check.", v.dim, 11));
        restock.supplies.forEach(
                (id, row) -> {
                    v.addRow(list, v.heading(v.c.name(id), v.ink, 12));
                    String line = restock.stacks.get(id);
                    if (line == null) {
                        line =
                                row.target
                                        + " per trip · "
                                        + row.carried
                                        + " carried"
                                        + (row.optional > 0
                                                ? " · " + row.optional + " optional"
                                                : "")
                                        + (row.bank == null
                                                ? ""
                                                : "\n"
                                                        + row.bank
                                                        + (plan.reserves.containsKey(id)
                                                                ? " available · "
                                                                        + plan.reserves.get(id)
                                                                        + " reserved · "
                                                                : " banked · ")
                                                        + row.take()
                                                        + " to take")
                                        + "\n"
                                        + row.target * plan.trips
                                        + " planned"
                                        + (row.bank == null
                                                ? ""
                                                : " · " + restock.shortage(id) + " short");
                    }
                    v.addRow(list, v.heading(line, v.dim, 11));
                });
        restock.checks.forEach(
                (id, note) -> {
                    v.addRow(list, v.heading(v.c.name(id), v.ink, 12));
                    v.addRow(list, v.heading(note, v.dim, 11));
                });
    }
}
