package com.banktagpacks;

import com.banktagpacks.Planner.Entry;
import com.banktagpacks.Planner.Plan;
import com.banktagpacks.Planner.Stock;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** Consumables for one trip. An item quantity is never a weapon's remaining charge count. */
final class Restock {
    private enum Kind {
        Ration,
        Supply,
        Check
    }

    private static final Map<String, Kind> TYPES = new HashMap<>();
    private static final Map<String, String> REFILLS = new HashMap<>();

    static {
        try (BufferedReader reader =
                new BufferedReader(
                        new InputStreamReader(
                                Objects.requireNonNull(
                                        Restock.class.getResourceAsStream("restock.tsv")),
                                StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] fields = line.split("\t", -1);
                Kind kind = Kind.valueOf(fields[0]);
                if (fields.length != (kind == Kind.Check ? 3 : 2)
                        || TYPES.putIfAbsent(fields[1], kind) != null) {
                    throw new IOException("Invalid or duplicate restock rule " + line);
                }
                if (kind == Kind.Check) REFILLS.put(fields[1], fields[2]);
            }
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    static boolean perSlot(Catalog c, int id) {
        return TYPES.get(c.name(id)) == Kind.Ration;
    }

    static final class Supply {
        long target;
        long optional;
        final long carried;
        final Long bank;

        Supply(int id, Stock stock) {
            carried = stock.carried(id);
            bank = stock.known ? (long) stock.bank(id) : null;
        }

        Long take() {
            if (bank == null) return null;
            return Math.min(bank, Math.max(0L, target - carried));
        }

        Long missing() {
            if (bank == null) return null;
            return Math.max(0L, target - carried - bank);
        }
    }

    final Map<Integer, Supply> supplies = new LinkedHashMap<>();
    final Map<Integer, String> checks = new LinkedHashMap<>();

    Restock(Catalog c, Plan plan, Stock stock) {
        // Work from logical choices, never from the expanded layout cells. Aggregate
        // repeated items before subtracting stock, including ammo already equipped.
        for (Entry e : plan.rows) {
            if (!e.primary
                    || e.section.equalsIgnoreCase("Store")
                    || e.section.equalsIgnoreCase("Loot")
                    || e.section.equalsIgnoreCase("Result")
                    || e.section.equalsIgnoreCase("Storage")) continue;
            String name = c.name(e.item);
            Kind kind = TYPES.get(name);
            if (kind == null) continue;
            if (kind == Kind.Check) {
                if (stock.owned(e.item) > 0) checks.put(e.item, REFILLS.get(name));
                continue;
            }
            Supply row = supplies.computeIfAbsent(e.item, id -> new Supply(id, stock));
            row.target += e.target;
            if (e.optional) row.optional += e.target;
        }
    }

    private static JTable table(String... columns) {
        DefaultTableModel model =
                new DefaultTableModel(columns, 0) {
                    @Override
                    public boolean isCellEditable(int row, int column) {
                        return false;
                    }

                    @Override
                    public Class<?> getColumnClass(int column) {
                        return column == 0 || columns.length == 2 ? String.class : Long.class;
                    }
                };
        JTable table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        table.setRowHeight(Math.max(19, table.getFontMetrics(table.getFont()).getHeight() + 2));
        table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(200);
        return table;
    }

    static JComponent panel(Catalog c, Plan plan, Stock stock) {
        Restock list = new Restock(c, plan, stock);
        JPanel body = new JPanel(new BorderLayout(0, 6));
        if (list.supplies.isEmpty() && list.checks.isEmpty()) {
            body.add(
                    new JLabel(
                            "No consumables or charge checks for this selection.",
                            SwingConstants.CENTER));
            return body;
        }
        JPanel captions = new JPanel(new java.awt.GridLayout(0, 1));
        if (!list.supplies.isEmpty()) {
            JTable table = table("Consumable", "Target", "Carried", "Bank", "Take", "Short");
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            list.supplies.forEach(
                    (id, row) -> {
                        String label = c.name(id);
                        if (row.optional > 0) label += " (" + row.optional + " optional)";
                        model.addRow(
                                new Object[] {
                                    label,
                                    row.target,
                                    row.carried,
                                    row.bank,
                                    row.take(),
                                    row.missing()
                                });
                    });
            body.add(new JScrollPane(table), BorderLayout.CENTER);
            captions.add(
                    new JLabel(
                            "Targets count items, including optional supplies. Carried includes"
                                    + " equipped ammo."));
            if (!stock.known)
                captions.add(
                        new JLabel("Open your bank to calculate what to take and what is short."));
            else if (!stock.open)
                captions.add(new JLabel("Bank quantities are from your last visit."));
        }
        if (!list.checks.isEmpty()) {
            JTable table = table("Check in game", "Charges or refill materials");
            table.getColumnModel().getColumn(1).setPreferredWidth(350);
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            list.checks.forEach((id, hint) -> model.addRow(new Object[] {c.name(id), hint}));
            JScrollPane pane = new JScrollPane(table);
            int height = 27 + table.getRowHeight() * Math.min(5, table.getRowCount());
            pane.setPreferredSize(new Dimension(540, height));
            body.add(pane, list.supplies.isEmpty() ? BorderLayout.CENTER : BorderLayout.SOUTH);
            captions.add(
                    new JLabel(
                            "Check remaining charges in game. The bank only reports item"
                                    + " quantities."));
        }
        body.add(captions, BorderLayout.NORTH);
        // Use the same viewport height as the seven inventory rows. Tables scroll independently.
        body.setPreferredSize(new Dimension(554, 350));
        return body;
    }
}
