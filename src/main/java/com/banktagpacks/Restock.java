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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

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

    private static final Pattern AMMO =
            Pattern.compile(
                    "(?:.* (?:arrows?|bolts?|dart|javelin|knife|brutal|thrownaxe|cannonball)(?:"
                            + " ?\\((?:e|p\\+{0,2})\\))?|bolt rack|cannonball|toktz-xil-ul|holy"
                            + " water|(?:red |black )?chinchompa|blighted .*"
                            + " sack|(?:guam|marrentill|tarromin|harralander|irit) tar)");

    // Classify once while loading the bundled supply list. This also avoids
    // treating tools such as the Fletching knife as ammunition.
    private static final Set<String> STACKS =
            new HashSet<>(Set.of("Morrigan's javelin", "Training arrows", "Castle wars arrow"));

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
                if (kind == Kind.Supply
                        && (rune(fields[1])
                                || AMMO.matcher(fields[1].toLowerCase(Locale.ROOT)).matches()))
                    STACKS.add(fields[1]);
            }
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    static boolean rune(String name) {
        return name.endsWith(" rune") || name.endsWith(" rune (nz)");
    }

    static boolean stack(Catalog c, int id) {
        String name = c.name(id);
        return STACKS.contains(name) || name.endsWith(" rune (nz)");
    }

    static String stackStatus(Catalog c, int id, Plan plan, Stock stock) {
        if (!stock.known) return "Open bank to check";
        long have = stock.owned(id);
        if (have == 0) return "Out of stock";
        int threshold = rune(c.name(id)) ? plan.runeReminder : plan.ammoReminder;
        if (have <= threshold) return "Restock";
        if (stock.carried(id) == 0) return "Banked";
        if (stock.carried(id) <= threshold) return "Top up";
        return "Carried";
    }

    static boolean perSlot(Catalog c, int id) {
        return TYPES.get(c.name(id)) == Kind.Ration;
    }

    static final class Supply {
        long target;
        long optional;
        final long carried;
        final Long bank;

        Supply(int id, Stock stock, Plan plan) {
            carried = stock.carried(id);
            bank = stock.known ? (long) plan.bank(stock, id) : null;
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

    final int trips;
    long remaining = -1;
    int bottleneck = -1;
    final Map<Integer, String> stacks = new LinkedHashMap<>();
    final Map<Integer, Supply> supplies = new LinkedHashMap<>();
    final Map<Integer, String> checks = new LinkedHashMap<>();

    Restock(Catalog c, Plan plan, Stock stock) {
        trips = plan.trips;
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
            if (stack(c, e.item)) stacks.put(e.item, stackStatus(c, e.item, plan, stock));
            else if (kind == null) continue;
            if (kind == Kind.Check) {
                if (stock.owned(e.item) > 0) checks.put(e.item, REFILLS.get(name));
                continue;
            }
            Supply row = supplies.computeIfAbsent(e.item, id -> new Supply(id, stock, plan));
            row.target += e.target;
            if (e.optional) row.optional += e.target;
        }
        for (Map.Entry<Integer, Supply> entry : supplies.entrySet()) {
            int id = entry.getKey();
            Supply row = entry.getValue();
            if (stacks.containsKey(id) || row.bank == null || row.target == row.optional) continue;
            long available = (row.bank + row.carried) / (row.target - row.optional);
            if (remaining < 0 || available < remaining) {
                remaining = available;
                bottleneck = id;
            }
        }
    }

    String tripSummary(Catalog c) {
        if (remaining < 0) return "";
        return remaining
                + (remaining == 1 ? " trip" : " trips")
                + " left · limited by "
                + c.name(bottleneck);
    }

    String reminders(Catalog c) {
        StringJoiner low = new StringJoiner(", "), refill = new StringJoiner(", ");
        stacks.forEach(
                (id, status) -> {
                    Supply row = supplies.get(id);
                    if (row.optional == row.target) return;
                    if (status.equals("Restock") || status.equals("Out of stock"))
                        low.add(c.name(id));
                    if (status.equals("Top up")) refill.add(c.name(id));
                });
        StringJoiner lines = new StringJoiner("\n");
        if (low.length() > 0) lines.add("Restock · " + low);
        if (refill.length() > 0) lines.add("Top up · " + refill);
        return lines.toString();
    }

    // Order supplies for several outings, but withdraw only one trip at a time.
    Long shortage(int id) {
        Supply row = supplies.get(id);
        if (row == null || row.bank == null || stacks.containsKey(id)) return null;
        return Math.max(0L, row.target * trips - row.carried - row.bank);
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
            JTable table =
                    table(
                            "Consumable",
                            "Per trip",
                            "Carried",
                            "Bank",
                            "Take",
                            "Plan",
                            "Short",
                            "Trips");
            table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            table.getColumnModel().getColumn(0).setPreferredWidth(210);
            for (int i = 1; i < table.getColumnCount(); i++)
                table.getColumnModel().getColumn(i).setPreferredWidth(56);
            DefaultTableModel model = (DefaultTableModel) table.getModel();
            list.supplies.forEach(
                    (id, row) -> {
                        String label = c.name(id);
                        String status = list.stacks.get(id);
                        if (status != null) {
                            model.addRow(new Object[] {label + " · " + status});
                            return;
                        }
                        if (row.optional > 0) label += " (" + row.optional + " optional)";
                        model.addRow(
                                new Object[] {
                                    label,
                                    row.target,
                                    row.carried,
                                    row.bank,
                                    row.take(),
                                    row.target * list.trips,
                                    list.shortage(id),
                                    row.bank == null || row.target == row.optional
                                            ? null
                                            : (row.bank + row.carried) / (row.target - row.optional)
                                });
                    });
            // Long names and large saved targets remain readable via horizontal scrolling.
            for (int col = 0; col < table.getColumnCount(); col++) {
                int width = table.getColumnModel().getColumn(col).getPreferredWidth();
                for (int row = 0; row < table.getRowCount(); row++)
                    width =
                            Math.max(
                                    width,
                                    table.getFontMetrics(table.getFont())
                                                    .stringWidth(
                                                            String.valueOf(
                                                                    table.getValueAt(row, col)))
                                            + 16);
                table.getColumnModel().getColumn(col).setPreferredWidth(width);
            }
            body.add(new JScrollPane(table), BorderLayout.CENTER);
            if (list.remaining >= 0) captions.add(new JLabel(list.tripSummary(c)));
            captions.add(
                    new JLabel(
                            "Take covers one trip. Plan and Short cover "
                                    + list.trips
                                    + (list.trips == 1 ? " trip." : " trips.")));
            captions.add(
                    new JLabel("Trips exclude optional supplies, runes, ammo and charge checks."));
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
        body.setPreferredSize(new Dimension(625, 365));
        return body;
    }
}
