package com.banktagpacks;

import com.banktagpacks.Catalog.Pack;
import com.banktagpacks.Planner.Entry;
import com.banktagpacks.Planner.Plan;
import com.banktagpacks.Planner.Stock;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Read-only comparison of two actual loadouts, including personal choices. */
final class Comparison {
    private Comparison() {}

    static List<Pack> alternatives(Book book, List<Pack> selected) {
        Pack first = selected.get(0);
        List<Pack> choices = new ArrayList<>();
        if (selected.size() > 1) choices.addAll(selected.subList(1, selected.size()));
        else {
            for (Pack pack : book.collection.values())
                if (!pack.key.equals(first.key) && book.visible(pack)) choices.add(pack);
            choices.sort(
                    Comparator.comparing((Pack p) -> !p.activity.equals(first.activity))
                            .thenComparing(p -> !p.category.equals(first.category))
                            .thenComparing(Pack::label, String.CASE_INSENSITIVE_ORDER));
        }
        return choices;
    }

    static Map<String, String> items(Catalog c, Plan plan, Stock stock) {
        Map<String, String> rows = new LinkedHashMap<>();
        for (Entry e : plan.rows) {
            if (!e.primary) continue;
            String name = e.section + "  ·  " + c.name(e.item);
            String state =
                    !e.usable
                            ? "Restricted"
                            : Restock.stack(c, e.item)
                                    ? Restock.stackStatus(c, e.item, plan, stock)
                                    : !stock.known
                                            ? "Unknown"
                                            : e.owned >= e.target
                                                    ? "Owned"
                                                    : e.owned == 0 ? "Missing" : "Short";
            String amount = Restock.stack(c, e.item) || e.target == 1 ? "" : e.target + " × ";
            String cell = amount + state + (e.optional ? " (optional)" : "");
            rows.merge(name, cell, (a, b) -> a + ", " + b);
        }
        return rows;
    }

    private static String summary(Catalog c, Plan plan, Stock stock) {
        String status = stock.known ? plan.summary() : "Bank unknown";
        return status + (plan.inventory > 0 ? "   ·   " + plan.inventory + "/28 slots" : "");
    }

    static DefaultTableModel model(Catalog c, Plan a, Plan b, Stock stock, boolean changesOnly) {
        DefaultTableModel table =
                new DefaultTableModel(new String[] {"Section and item", "A", "B"}, 0) {
                    @Override
                    public boolean isCellEditable(int row, int col) {
                        return false;
                    }
                };
        table.addRow(new Object[] {"Loadout", summary(c, a, stock), summary(c, b, stock)});
        if (stock.known)
            table.addRow(
                    new Object[] {
                        "Trip supply",
                        new Restock(c, a, stock).tripSummary(c),
                        new Restock(c, b, stock).tripSummary(c)
                    });
        Map<String, String> left = items(c, a, stock), right = items(c, b, stock);
        Set<String> names = new LinkedHashSet<>(left.keySet());
        names.addAll(right.keySet());
        int before = table.getRowCount();
        for (String name : names) {
            String x = left.getOrDefault(name, "—"), y = right.getOrDefault(name, "—");
            if (!changesOnly || !x.equals(y)) table.addRow(new Object[] {name, x, y});
        }
        if (table.getRowCount() == before && changesOnly)
            table.addRow(new Object[] {"No item differences", "", ""});
        return table;
    }

    static void show(LibraryPanel v, List<Pack> selected) {
        if (selected.isEmpty()) return;
        Book book = v.book;
        Stock stock = v.stock;
        Pack first = selected.get(0);
        List<Pack> others = alternatives(book, selected);
        if (others.isEmpty()) {
            JOptionPane.showMessageDialog(v, "Choose a second visible layout to compare.");
            return;
        }
        JPanel body = new JPanel(new BorderLayout(0, 8));
        JPanel controls = new JPanel(new GridLayout(0, 1, 0, 4));
        controls.add(new JLabel("A   ·   " + first.label()));
        JTextField search = new JTextField();
        JPanel filter = new JPanel(new BorderLayout(6, 0));
        filter.add(new JLabel("Find a second pack"), BorderLayout.WEST);
        filter.add(search, BorderLayout.CENTER);
        controls.add(filter);
        List<Pack> matches = new ArrayList<>(others);
        JComboBox<String> other = new JComboBox<>();
        for (Pack p : matches) other.addItem("B   ·   " + p.label());
        other.setMaximumRowCount(12);
        controls.add(other);
        JCheckBox diff = new JCheckBox("Show only differences", true);
        controls.add(diff);
        body.add(controls, BorderLayout.NORTH);
        JTable table = new JTable();
        table.setRowHeight(Math.max(23, table.getFontMetrics(table.getFont()).getHeight() + 6));
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        body.add(new JScrollPane(table), BorderLayout.CENTER);
        body.add(
                new JLabel(
                        stock.open
                                ? "Bank snapshot at opening"
                                : stock.known
                                        ? "Bank snapshot from your last visit"
                                        : "Open the bank to check stock."),
                BorderLayout.SOUTH);
        Plan left = v.planner.plan(first, book, stock);
        Runnable update =
                () -> {
                    if (other.getSelectedIndex() < 0) {
                        table.setModel(
                                new DefaultTableModel(new String[] {"No matching packs"}, 0));
                        return;
                    }
                    Plan right = v.planner.plan(matches.get(other.getSelectedIndex()), book, stock);
                    table.setModel(model(v.c, left, right, stock, diff.isSelected()));
                    for (int col = 0; col < 3; col++) {
                        int width = col == 0 ? 245 : 180;
                        for (int row = 0; row < table.getRowCount(); row++)
                            width =
                                    Math.max(
                                            width,
                                            table.getFontMetrics(table.getFont())
                                                            .stringWidth(
                                                                    String.valueOf(
                                                                            table.getValueAt(
                                                                                    row, col)))
                                                    + 18);
                        table.getColumnModel().getColumn(col).setPreferredWidth(width);
                    }
                };
        LibraryPanel.watch(
                search,
                () -> {
                    String term = search.getText().strip();
                    matches.clear();
                    DefaultComboBoxModel<String> filtered = new DefaultComboBoxModel<>();
                    for (Pack p : others) {
                        if (!p.matches(term)) continue;
                        matches.add(p);
                        filtered.addElement("B   ·   " + p.label());
                    }
                    other.setModel(filtered);
                    update.run();
                });
        diff.addActionListener(e -> update.run());
        other.addActionListener(e -> update.run());
        update.run();
        body.setPreferredSize(new Dimension(680, 435));
        JOptionPane.showMessageDialog(v, body, "Compare packs", JOptionPane.PLAIN_MESSAGE);
    }
}
