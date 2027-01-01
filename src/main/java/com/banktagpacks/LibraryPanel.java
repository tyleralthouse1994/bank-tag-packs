package com.banktagpacks;

import static com.banktagpacks.Book.*;
import static com.banktagpacks.Catalog.*;
import static com.banktagpacks.Planner.*;

import com.banktagpacks.Book.Shape;
import com.google.gson.Gson;

import net.runelite.client.ui.PluginPanel;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.View;

final class LibraryPanel extends PluginPanel {
    private static final String[] TABS = {"Browse", "My packs", "Favorites", "Custom"};
    private static final int GALLERY_WIDTH = 624;
    final BankTagPacksPlugin host;
    final Catalog c;
    final Planner planner;
    final Gson gson;
    final JTextField search = new JTextField();
    private final JPanel list = column();
    private final JPanel top = column();
    private final JScrollPane scroll = new JScrollPane(list);
    private final JLabel status = new JLabel();
    private final Set<String> folded = new HashSet<>(), unfolded = new HashSet<>();
    final Deque<String> undo = new ArrayDeque<>();
    private final Map<Integer, Integer> scrolls = new HashMap<>();
    final Set<String> selected = new LinkedHashSet<>();
    String profile, page = "Main";
    List<String> pages = new ArrayList<>(List.of("Main"));
    Book book;
    Stock stock = new Stock();
    Color bg, tile, gold, ink, dim, accent;
    int tab;
    String filter = "All", category = "All", keyword = "";
    boolean readOnly;
    long budget;
    private int shown = 32;
    String detail;
    private int detailScroll;
    private final javax.swing.Timer typing;
    private JDialog popup;
    boolean bulk;
    String notice = "";

    LibraryPanel(BankTagPacksPlugin host, Catalog c, Planner planner, Gson gson) {
        super(false);
        this.host = host;
        this.c = c;
        this.planner = planner;
        this.gson = gson;
        book = Book.read(gson, null, c);
        setLayout(new BorderLayout());
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        status.setBorder(BorderFactory.createEmptyBorder(6, 8, 7, 5));
        typing =
                new javax.swing.Timer(
                        160,
                        e -> {
                            shown = 32;
                            refresh(0);
                        });
        typing.setRepeats(false);
        watch(search, typing::restart);
        search.addActionListener(
                e -> {
                    String term = search.getText().trim();
                    if (!term.isEmpty() && term.length() < 65) {
                        remember(book.history, term, 8);
                        save();
                    }
                });
        header();
        refresh(0);
    }

    static void watch(JTextField text, Runnable action) {
        text.getDocument()
                .addDocumentListener(
                        new DocumentListener() {
                            public void changedUpdate(DocumentEvent e) {
                                action.run();
                            }

                            public void removeUpdate(DocumentEvent e) {
                                action.run();
                            }

                            public void insertUpdate(DocumentEvent e) {
                                action.run();
                            }
                        });
    }

    void profile(String key) {
        if (Objects.equals(profile, key)) return;
        dispose();
        profile = key;
        stock = new Stock();
        pages = new ArrayList<>(List.of("Main"));
        if (host != null && key != null) {
            String names = host.read(profile, "pages");
            if (names != null && names.length() < 500)
                pages.addAll(
                        Arrays.stream(names.split("\\|"))
                                .filter(x -> !x.isBlank())
                                .collect(Collectors.toList()));
        }
        switchPage("Main");
    }

    void switchPage(String name) {
        page = name;
        if (!pages.contains(page)) pages.add(page);
        if (host != null) {
            host.closeView();
            host.write(profile, "pages", String.join("|", pages.subList(1, pages.size())));
        }
        readOnly = false;
        try {
            book =
                    Book.read(
                            gson,
                            host == null ? null : host.read(profile, "book" + pages.indexOf(page)),
                            c);
        } catch (RuntimeException ex) {
            book = Book.read(gson, null, c);
            readOnly = true;
        }
        undo.clear();
        folded.clear();
        unfolded.clear();
        scrolls.clear();
        selected.clear();
        bulk = false;
        notice = "";
        tab = 0;
        detail = null;
        resetFilters();
        shortcuts();
        header();
        refresh(0);
    }

    void update(String key, Stock data) {
        profile(key);
        boolean visit = !stock.open && data.open;
        boolean first = !stock.known && data.known;
        stock = data;
        if (first || data.open) {
            int suggestions = 0;
            int before = book.prefs.values().stream().mapToInt(f -> f.fills.size()).sum();
            for (String id : book.enabled) {
                Pack p = book.collection.get(id);
                if (p == null) continue;
                planner.baseline(p, book, data);
                if (visit && book.notifications && book.active(p)) {
                    Plan plan = planner.plan(p, book, data);
                    suggestions += plan.upgrades + plan.wornUpgrades.size();
                }
            }
            if (suggestions > 0) notice = suggestions + " gear upgrades · see Tools";
            if (before != book.prefs.values().stream().mapToInt(f -> f.fills.size()).sum()) save();
        }
        if (!data.open && popup != null && popup.isShowing()) popup.dispose();
        if (isShowing() || first) refresh();
    }

    @Override
    public void onActivate() {
        refresh();
    }

    void dispose() {
        typing.stop();
        if (popup != null) popup.dispose();
        popup = null;
    }

    void mark() {
        undo.addFirst(gson.toJson(book));
        while (undo.size() > 12) undo.removeLast();
    }

    void apply(Runnable change) {
        mark();
        change.run();
        save();
        refresh();
    }

    void save() {
        shortcuts();
        if (host != null && !readOnly && profile != null)
            host.write(profile, "book" + pages.indexOf(page), gson.toJson(book));
    }

    private void shortcuts() {
        if (host == null) return;
        Map<String, String> shortcuts = new LinkedHashMap<>();
        if (book.pins)
            for (String key : book.pinned) {
                Pack p = book.collection.get(key);
                if (p != null && book.active(p) && shortcuts.size() < 50)
                    shortcuts.put(key, p.label());
            }
        host.shortcuts(shortcuts, book.expanded);
    }

    void palette() {
        int[] rgb;
        switch (book.palette) {
            case Classic:
                rgb = new int[] {0x2c241d, 0x44382b, 0xffbc45, 0xffedbe, 0xc7b696, 0xa4d270};
                break;
            case RuneLite:
                rgb = new int[] {0x252525, 0x353535, 0xff981f, 0xf2f2f2, 0xb9b9b9, 0x7ac5ea};
                break;
            case Modern:
                rgb = new int[] {0x101922, 0x1e2a39, 0x93c5ff, 0xf1f6ff, 0xa8bbcf, 0x64e6c3};
                break;
            case Compact:
                rgb = new int[] {0x191b1e, 0x292c30, 0xe9c785, 0xeeeeee, 0xb3b9c1, 0x83d4ac};
                break;
            default:
                rgb = new int[] {0x1d2026, 0x2d3139, 0xf6c36a, 0xf6f3eb, 0xb2bdca, 0x89dfb6};
        }
        bg = new Color(rgb[0]);
        tile = new Color(rgb[1]);
        gold = new Color(rgb[2]);
        ink = new Color(rgb[3]);
        dim = new Color(rgb[4]);
        accent = new Color(rgb[5]);
        setBackground(bg);
        scroll.getViewport().setBackground(bg);
        status.setForeground(dim);
        status.setFont(font(11, false));
    }

    static Font font(int n, boolean bold) {
        return new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, n);
    }

    static JPanel column() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setAlignmentX(LEFT_ALIGNMENT);
        return p;
    }

    JPanel box() {
        JPanel p = column();
        p.setOpaque(true);
        p.setBackground(tile);
        int v = book.palette == Palette.Compact ? 3 : 7;
        p.setBorder(BorderFactory.createEmptyBorder(v, 7, v, 7));
        return p;
    }

    static JPanel line(int height, Component... components) {
        JPanel p = new JPanel(new GridLayout(1, components.length, 4, 0));
        p.setOpaque(false);
        for (Component x : components) p.add(x);
        bound(p, height);
        return p;
    }

    static void bound(JComponent el, int h) {
        el.setAlignmentX(LEFT_ALIGNMENT);
        el.setMinimumSize(new Dimension(0, h));
        el.setPreferredSize(new Dimension(160, h));
        el.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
    }

    private int listWidth() {
        // Include the scrollbar even when the list is short, so filtering cannot clip a row.
        return PANEL_WIDTH - 16 - scroll.getVerticalScrollBar().getPreferredSize().width;
    }

    /** Wrap by measured width and use Swing's actual HTML height, including LAF line spacing. */
    private static void fit(JComponent target, String text, int width, int minHeight) {
        Insets padding = target.getInsets();
        int room = width - padding.left - padding.right - 3;
        FontMetrics metrics = target.getFontMetrics(target.getFont());
        String caption = text;
        if (text.contains("\n") || metrics.stringWidth(text) > room) {
            StringJoiner lines = new StringJoiner("<br>", "<html>", "</html>");
            for (String paragraph : text.split("\n")) {
                if (metrics.stringWidth(paragraph) <= room) lines.add(Tools.escape(paragraph));
                else for (String part : paragraph.split(" · ")) wrap(lines, part, metrics, room);
            }
            caption = lines.toString();
        }
        if (target instanceof JButton) {
            JButton button = (JButton) target;
            button.setActionCommand(text);
            button.setText(caption);
        } else ((JLabel) target).setText(caption);
        View html = (View) target.getClientProperty(BasicHTML.propertyKey);
        int height =
                html == null
                        ? metrics.getHeight()
                        : (int) Math.ceil(html.getPreferredSpan(View.Y_AXIS));
        bound(target, Math.max(minHeight, height + padding.top + padding.bottom));
    }

    private static void wrap(StringJoiner lines, String text, FontMetrics metrics, int room) {
        while (metrics.stringWidth(text) > room) {
            int end = text.length();
            while (end > 0 && metrics.stringWidth(text.substring(0, end)) > room)
                end = text.offsetByCodePoints(end, -1);
            if (end == 0) break;
            int space = text.lastIndexOf(' ', end);
            if (space > 0) end = space;
            lines.add(Tools.escape(text.substring(0, end)));
            text = text.substring(end).stripLeading();
        }
        lines.add(Tools.escape(text));
    }

    private JLabel heading(String text, Color color, int size) {
        JLabel l = label(text, color, size);
        fit(l, text, listWidth(), size + 7);
        return l;
    }

    void addRow(JPanel p, JComponent child) {
        child.setAlignmentX(LEFT_ALIGNMENT);
        p.add(child);
        p.add(Box.createVerticalStrut(book.palette == Palette.Compact ? 2 : 4));
    }

    JLabel label(String value, Color color, int size) {
        JLabel l = new JLabel(value);
        l.setFont(font(size, color.equals(gold)));
        l.setToolTipText(value);
        l.setForeground(color);
        bound(l, size + 7);
        return l;
    }

    JButton button(String text, Runnable action) {
        JButton btn = new JButton(text);
        btn.setFont(font(11, false));
        btn.setFocusPainted(false);
        btn.setForeground(ink);
        btn.setBackground(tile.brighter());
        btn.setToolTipText(text);
        btn.setBorder(BorderFactory.createEmptyBorder(3, 1, 3, 1));
        btn.addActionListener(e -> action.run());
        bound(btn, 25);
        return btn;
    }

    JButton primary(String text, Runnable action) {
        JButton btn = button(text, action);
        btn.setForeground(bg);
        btn.setBackground(gold);
        btn.setFont(font(text.length() > 7 ? 10 : 11, true));
        return btn;
    }

    <T> JComboBox<T> select(T[] entries, T current, Consumer<T> action) {
        JComboBox<T> combo = new JComboBox<>(entries);
        combo.setSelectedItem(current);
        combo.setFont(font(11, false));
        bound(combo, 26);
        combo.addActionListener(
                e -> {
                    if (combo.getSelectedIndex() >= 0)
                        action.accept(combo.getItemAt(combo.getSelectedIndex()));
                });
        return combo;
    }

    void header() {
        palette();
        top.removeAll();
        top.setBorder(BorderFactory.createEmptyBorder(8, 8, 2, 8));
        JPanel title = new JPanel(new BorderLayout(6, 0));
        title.setOpaque(false);
        title.add(label("Bank Tag Packs", gold, 16));
        JButton settings = button("Settings", () -> Tools.settings(this));
        settings.setPreferredSize(new Dimension(58, 25));
        title.add(settings, BorderLayout.EAST);
        bound(title, 28);
        addRow(top, title);
        JPanel tabs = new JPanel(new GridBagLayout());
        tabs.setOpaque(false);
        GridBagConstraints cell = new GridBagConstraints();
        cell.fill = GridBagConstraints.BOTH;
        cell.weightx = cell.weighty = 1;
        for (int i = 0; i < TABS.length; i++) {
            int n = i;
            JButton btn = tab == i ? primary(TABS[i], () -> go(n)) : button(TABS[i], () -> go(n));
            btn.setFont(font(10, tab == i));
            btn.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
            // Reserve the bold width on every tab to keep the buttons still when switching.
            int width = btn.getFontMetrics(font(10, true)).stringWidth(TABS[i]);
            btn.setPreferredSize(new Dimension(width + 2, 27));
            cell.insets = new Insets(0, i == 0 ? 0 : 3, 0, 0);
            tabs.add(btn, cell);
        }
        bound(tabs, 27);
        addRow(top, tabs);
        if (detail == null) {
            JPanel find = new JPanel(new BorderLayout(3, 0));
            find.setOpaque(false);
            bound(find, 28);
            search.putClientProperty("JTextField.placeholderText", "Activities, items, aliases");
            search.setToolTipText("Search by activity, item, alias or method");
            search.setFont(font(12, false));
            find.add(search);
            JButton filters =
                    button(
                            filter.equals("All")
                                            && category.equals("All")
                                            && keyword.isEmpty()
                                            && budget == 0
                                    ? "Filters"
                                    : "Filtered",
                            () -> Tools.filters(this));
            filters.setPreferredSize(new Dimension(54, 26));
            find.add(filters, BorderLayout.EAST);
            addRow(top, find);
            if (tab == 0)
                addRow(
                        top,
                        line(
                                26,
                                select(
                                        Scope.values(),
                                        book.scope,
                                        s -> apply(() -> book.scope = s)),
                                button("Open gallery", this::expand)));
            else if (tab == 3)
                addRow(
                        top,
                        line(
                                26,
                                primary("New layout", () -> Tools.editor(this, null, false)),
                                button("Import", () -> Tools.importPack(this))));
            else
                addRow(
                        top,
                        line(
                                26,
                                button("Open gallery", this::expand),
                                button("Bank review", () -> Tools.cleanup(this))));
        } else
            addRow(
                    top,
                    line(
                            26,
                            button("‹ Back", this::back),
                            button(
                                    "Close tag",
                                    () -> {
                                        if (host != null) host.closeView();
                                    })));
        top.revalidate();
        top.repaint();
    }

    void resetFilters() {
        filter = category = "All";
        keyword = "";
        budget = 0;
        search.setText("");
        typing.stop();
        shown = 32;
    }

    void go(int i) {
        if (detail == null) scrolls.put(tab, scroll.getVerticalScrollBar().getValue());
        tab = i;
        detail = null;
        selected.clear();
        bulk = false;
        resetFilters();
        header();
        refresh(scrolls.getOrDefault(tab, 0));
    }

    void back() {
        detail = null;
        header();
        refresh(detailScroll);
    }

    void inspect(Pack p) {
        if (detail == null) detailScroll = scroll.getVerticalScrollBar().getValue();
        detail = p.key;
        header();
        refresh(0);
    }

    void message(String text) {
        notice = text;
        fit(status, text, PANEL_WIDTH, 30);
        status.setToolTipText(text);
    }

    void refresh() {
        refresh(scroll.getVerticalScrollBar().getValue());
    }

    void refresh(int value) {
        list.removeAll();
        list.setBorder(BorderFactory.createEmptyBorder(2, 8, 5, 8));
        if (readOnly) addRow(list, label("Profile error · read only", Color.ORANGE, 11));
        if (!book.broken.isEmpty())
            addRow(list, label("Check saved layout names", Color.ORANGE, 11));
        if (detail != null && book.collection.containsKey(detail))
            showDetail(book.collection.get(detail));
        else renderList();
        String line =
                book.enabled.size()
                        + " enabled  ·  "
                        + (stock.open
                                ? "Bank open"
                                : stock.known ? "Last bank visit" : "Visit a bank");
        message(
                profile == null && host != null
                        ? "Log in to save your packs"
                        : notice.isEmpty() ? line : notice);
        notice = "";
        list.revalidate();
        list.repaint();
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(value));
    }

    List<Pack> matches() {
        List<Pack> result = new ArrayList<>();
        String term = search.getText().trim();
        for (Pack p : book.collection.values()) {
            if (tab == 0
                    && (filter.equals("Hidden") ? !book.hidden.contains(p.key) : !book.visible(p)))
                continue;
            if (tab == 1 && !book.enabled.contains(p.key)) continue;
            if (tab == 2 && !book.favorites.contains(p.key)) continue;
            if (tab == 3 && !book.custom.contains(p.key) && book.pref(p).edit.isEmpty()) continue;
            if (!category.equals("All") && !p.category.equals(category)) continue;
            if (!term.isEmpty() && !p.matches(term) || !keyword.isEmpty() && !p.matches(keyword))
                continue;
            if (filter.equals("Disabled") && book.enabled.contains(p.key)
                    || filter.equals("Enabled") && !book.enabled.contains(p.key)) continue;
            if (filter.equals("Pinned") && !book.pinned.contains(p.key)) continue;
            if (filter.equals("Favorites") && !book.favorites.contains(p.key)) continue;
            if (filter.equals("Recent") && !book.recent.contains(p.key)) continue;
            if (filter.equals("Updated") && !changed(p)) continue;
            if (filter.equals("Ready") || filter.equals("Upgrades") || budget > 0) {
                if (!stock.known) continue;
                Plan plan = planner.plan(p, book, stock);
                if (filter.equals("Ready") && !plan.ready()) continue;
                if (filter.equals("Upgrades") && plan.upgrades == 0 && plan.wornUpgrades.isEmpty())
                    continue;
                if (budget > 0 && (plan.incompletePrice || plan.price > budget)) continue;
            }
            result.add(p);
        }
        if (filter.equals("Recent"))
            result.sort(Comparator.comparingInt(p -> book.recent.indexOf(p.key)));
        else if (tab != 1)
            result.sort(
                    Comparator.comparingInt(
                                    (Pack p) -> {
                                        String query = term.toLowerCase(Locale.ROOT);
                                        if (term.isEmpty() || p.activity.equalsIgnoreCase(term))
                                            return 0;
                                        if (p.label().toLowerCase(Locale.ROOT).contains(query))
                                            return 1;
                                        if (p.keywords.toLowerCase(Locale.ROOT).contains(query))
                                            return 2;
                                        return 3;
                                    })
                            .thenComparing(Pack::label, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    boolean changed(Pack p) {
        return c.all.containsKey(p.key)
                && !book.pref(p).edit.isEmpty()
                && !c.all.get(p.key).definition.equals(book.pref(p).base);
    }

    private void renderList() {
        List<Pack> packs = matches();
        boolean compact = book.palette == Palette.Compact;
        if (bulk) {
            addRow(
                    list,
                    line(
                            25,
                            button(
                                    "Select results",
                                    () -> {
                                        packs.forEach(p -> selected.add(p.key));
                                        refresh();
                                    }),
                            button(
                                    "Done",
                                    () -> {
                                        bulk = false;
                                        selected.clear();
                                        refresh();
                                    })));
            addRow(list, primary("Actions (" + selected.size() + ")", () -> Tools.bulk(this)));
        } else {
            JPanel toolbar = new JPanel(new BorderLayout(4, 0));
            toolbar.setOpaque(false);
            toolbar.add(label(packs.size() == 1 ? "1 layout" : packs.size() + " layouts", dim, 11));
            JPanel actions =
                    line(
                            23,
                            button(
                                    "Select",
                                    () -> {
                                        bulk = true;
                                        refresh();
                                    }),
                            button("Tools", () -> Tools.menu(this)));
            actions.setPreferredSize(new Dimension(104, 23));
            toolbar.add(actions, BorderLayout.EAST);
            bound(toolbar, 23);
            addRow(list, toolbar);
        }
        if (packs.isEmpty()) {
            addRow(
                    list,
                    heading(
                            filter.equals("Ready") && !stock.known
                                    ? "Open a bank to check supplies."
                                    : "No matching layouts",
                            gold,
                            12));
            addRow(list, button("Browse all categories", () -> go(0)));
            return;
        }
        boolean root =
                tab == 0
                        && search.getText().isBlank()
                        && category.equals("All")
                        && filter.equals("All")
                        && keyword.isEmpty()
                        && budget == 0
                        && !bulk;
        Set<String> shortcuts = new HashSet<>();
        if (root && !book.favorites.isEmpty()) {
            List<Pack> favorites =
                    book.favorites.stream()
                            .map(book.collection::get)
                            .filter(Objects::nonNull)
                            .filter(p -> !book.hidden.contains(p.key))
                            .limit(3)
                            .collect(Collectors.toList());
            if (!favorites.isEmpty()) addRow(list, label("FAVORITES", gold, 10));
            for (Pack p : favorites) {
                shortcuts.add(p.key);
                JButton favorite = packButton(p, p.label(), listWidth(), () -> inspect(p));
                favorite.setForeground(gold);
                addRow(list, favorite);
            }
        }
        if (root && book.recentCount > 0 && !book.recent.isEmpty()) {
            List<Pack> recent =
                    book.recent.stream()
                            .map(book.collection::get)
                            .filter(Objects::nonNull)
                            .filter(p -> !book.hidden.contains(p.key))
                            .filter(p -> !shortcuts.contains(p.key))
                            .limit(3)
                            .collect(Collectors.toList());
            if (!recent.isEmpty()) addRow(list, label("RECENT", dim, 10));
            for (Pack p : recent)
                addRow(list, packButton(p, p.label(), listWidth(), () -> inspect(p)));
        }
        if (root) addRow(list, label("CATEGORIES", dim, 10));
        Map<String, List<Pack>> groups = new TreeMap<>();
        for (Pack p : packs) {
            String group = tab == 1 ? book.folder(p) : root ? p.category : "";
            groups.computeIfAbsent(group, k -> new ArrayList<>()).add(p);
        }
        int count = 0;
        for (Map.Entry<String, List<Pack>> group : groups.entrySet()) {
            String name = group.getKey();
            if (!name.isEmpty()) {
                boolean closed = tab == 1 ? folded.contains(name) : !unfolded.contains(name);
                String heading = (closed ? "▸  " : "▾  ") + name + "   " + group.getValue().size();
                JButton folder =
                        button(
                                heading,
                                () -> {
                                    toggle(tab == 1 ? folded : unfolded, name);
                                    refresh();
                                });
                folder.setHorizontalAlignment(SwingConstants.LEFT);
                folder.setForeground(
                        book.colors.containsKey(name) ? new Color(book.colors.get(name)) : gold);
                folder.setBackground(tile);
                boolean showMore = tab == 1 || !closed;
                fit(folder, heading, listWidth() - (showMore ? 28 : 0), compact ? 23 : 29);
                if (showMore) {
                    JPanel bar = new JPanel(new BorderLayout(2, 0));
                    bar.setOpaque(false);
                    bar.add(folder);
                    JButton more = button("···", () -> Tools.folder(this, name, group.getValue()));
                    more.setPreferredSize(new Dimension(26, 24));
                    bar.add(more, BorderLayout.EAST);
                    bound(bar, folder.getPreferredSize().height);
                    addRow(list, bar);
                } else addRow(list, folder);
                if (closed) continue;
            }
            Map<String, List<Pack>> activities = new LinkedHashMap<>();
            for (Pack p : group.getValue())
                activities
                        .computeIfAbsent(root ? p.activity : p.key, k -> new ArrayList<>())
                        .add(p);
            for (List<Pack> variants : activities.values()) {
                if (variants.size() > 1 && root) {
                    Pack p = variants.get(0);
                    String id = "a:" + p.category + ":" + p.activity;
                    boolean open = unfolded.contains(id);
                    JButton a =
                            packButton(
                                    p,
                                    (open ? "− " : "+ ")
                                            + p.activity
                                            + " ("
                                            + variants.size()
                                            + ")",
                                    listWidth(),
                                    () -> {
                                        toggle(unfolded, id);
                                        refresh();
                                    });
                    a.setToolTipText(p.activity + " · " + variants.size() + " layouts");
                    addRow(list, a);
                    if (!open) continue;
                    addRow(list, button("Enable recommended", () -> recommend(variants)));
                }
                for (Pack p : variants) {
                    if (++count > shown) {
                        addRow(
                                list,
                                button(
                                        "Show more layouts",
                                        () -> {
                                            shown += 32;
                                            refresh();
                                        }));
                        return;
                    }
                    boolean on = book.enabled.contains(p.key);
                    if (bulk) {
                        JButton check =
                                packButton(
                                        p,
                                        (selected.contains(p.key) ? "☑ " : "☐ ") + p.label(),
                                        listWidth(),
                                        () -> {
                                            toggle(selected, p.key);
                                            refresh();
                                        });
                        if (selected.contains(p.key)) check.setForeground(accent);
                        addRow(list, check);
                        continue;
                    }
                    JPanel card = box();
                    JButton info =
                            packButton(
                                    p,
                                    variants.size() > 1 ? p.title : p.label(),
                                    listWidth() - 14,
                                    () -> inspect(p));
                    info.setBackground(tile);
                    if (book.favorites.contains(p.key)) info.setForeground(gold);
                    addRow(card, info);
                    if (stock.known && book.showReady) {
                        Plan result = planner.plan(p, book, stock);
                        addRow(
                                card,
                                label(
                                        result.summary()
                                                + (result.upgrades > 0 && book.notifications
                                                        ? " · Upgrade"
                                                        : ""),
                                        result.upgrades > 0 ? gold : dim,
                                        11));
                    }
                    addRow(
                            card,
                            line(
                                    24,
                                    button(on ? "Disable" : "Enable", () -> togglePack(p)),
                                    primary(on ? "Open" : "Use once", () -> open(p)),
                                    button(
                                            book.favorites.contains(p.key) ? "★" : "☆",
                                            () -> apply(() -> toggle(book.favorites, p.key)))));
                    addRow(list, card);
                }
            }
        }
    }

    private JButton packButton(Pack p, String text, int width, Runnable action) {
        JButton btn = button(text, action);
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
        boolean compact = book.palette == Palette.Compact;
        int icon = compact ? 0 : book.iconSize + btn.getIconTextGap();
        btn.setFont(font(width < 250 ? 11 : 12, true));
        fit(btn, text, width - icon, compact ? 23 : Math.max(31, book.iconSize * 8 / 9 + 6));
        btn.setToolTipText(p.category + " • " + p.label());
        if (host != null && !compact) {
            JLabel l = new JLabel();
            l.addPropertyChangeListener(
                    "icon",
                    e -> {
                        if (l.getIcon() instanceof ImageIcon)
                            btn.setIcon(
                                    new ImageIcon(
                                            ((ImageIcon) l.getIcon())
                                                    .getImage()
                                                    .getScaledInstance(
                                                            book.iconSize,
                                                            book.iconSize * 8 / 9,
                                                            Image.SCALE_FAST)));
                    });
            host.picture(l, book.pref(p).icon > 0 ? book.pref(p).icon : p.icon());
        }
        return btn;
    }

    private void recommend(List<Pack> variants) {
        Pack best =
                variants.stream()
                        .max(
                                Comparator.comparingDouble(
                                        p -> {
                                            Plan candidate = planner.plan(p, book, stock);
                                            return candidate.required == 0 || !candidate.fits()
                                                    ? -1.0
                                                    : (double) candidate.ready / candidate.required
                                                            - (double) p.scope / 100;
                                        }))
                        .orElse(variants.get(0));
        apply(
                () -> {
                    book.enable(best, true);
                    planner.baseline(best, book, stock);
                });
        inspect(best);
    }

    void togglePack(Pack p) {
        apply(
                () -> {
                    boolean on = !book.enabled.contains(p.key);
                    book.enable(p, on);
                    if (on) planner.baseline(p, book, stock);
                    else if (host != null) host.closeView();
                });
    }

    void openKey(String id) {
        Pack p = book.collection.get(id);
        if (p != null && book.active(p)) open(p);
    }

    void open(Pack p) {
        if (!stock.open) {
            inspect(p);
            message("Open your bank to use this pack");
            return;
        }
        if (book.muted.contains(book.folder(p))) {
            message("This folder is paused");
            return;
        }
        boolean enabled = book.enabled.contains(p.key);
        if (enabled) planner.baseline(p, book, stock);
        Plan result = planner.plan(p, book, stock);
        boolean strict = book.mode(p) != Mode.Complete;
        int[] grid = result.layout(!strict, stock);
        if (Arrays.stream(grid).noneMatch(i -> i > 0)) {
            inspect(p);
            message("No matching items in this bank");
            return;
        }
        if (popup != null) popup.dispose();
        // Keep reserved cells available for redeposits while Bank Tags is open.
        if (host != null)
            host.open(profile, p.key, result.layout(true, stock), strict, result.bankThresholds());
        if (book.recentCount > 0 || enabled) {
            remember(book.recent, p.key, book.recentCount);
            save();
        }
        inspect(p);
        message(enabled ? "Pack open" : "Temporary view · no tag saved");
    }

    private void showDetail(Pack p) {
        boolean enabled = book.enabled.contains(p.key);
        Plan plan = planner.plan(p, book, stock);
        Pref pref = book.pref(p);
        addRow(list, heading(p.activity, gold, 15));
        addRow(list, heading(p.title, ink, 12));
        addRow(
                list,
                line(
                        26,
                        primary(enabled ? "Open" : "Use once", () -> open(p)),
                        button(enabled ? "Disable" : "Enable", () -> togglePack(p)),
                        button("Edit", () -> Tools.editor(this, p, false))));
        addRow(
                list,
                line(
                        24,
                        button(
                                book.favorites.contains(p.key) ? "★ Saved" : "☆ Save",
                                () -> apply(() -> toggle(book.favorites, p.key))),
                        button(
                                book.pinned.contains(p.key) ? "Unpin" : "Pin",
                                () ->
                                        apply(
                                                () -> {
                                                    book.enable(p, true);
                                                    toggle(book.pinned, p.key);
                                                })),
                        button("More", () -> Tools.packMenu(this, p))));
        JPanel selectors = new JPanel(new BorderLayout(4, 0));
        selectors.setOpaque(false);
        JComboBox<Mode> modePicker =
                select(
                        Mode.values(),
                        book.mode(p),
                        mode ->
                                apply(
                                        () -> {
                                            book.change(p).mode = mode;
                                            planner.baseline(p, book, stock);
                                        }));
        modePicker.setPreferredSize(new Dimension(87, 26));
        selectors.add(modePicker, BorderLayout.WEST);
        selectors.add(
                select(
                        Shape.values(),
                        pref.shape == null ? book.shape : pref.shape,
                        sh -> apply(() -> book.change(p).shape = sh)));
        bound(selectors, 26);
        addRow(list, selectors);
        if (changed(p))
            addRow(list, primary("Updated pack · review changes", () -> Tools.compare(this, p)));
        if (!pref.note.isEmpty()) {
            JTextArea note = new JTextArea(pref.note);
            note.setEditable(false);
            note.setLineWrap(true);
            note.setWrapStyleWord(true);
            note.setForeground(ink);
            note.setBackground(tile);
            note.setFont(font(11, false));
            bound(note, Math.min(88, 24 + 15 * (pref.note.length() / 28)));
            addRow(list, note);
        }
        if (stock.known && book.showReady)
            addRow(
                    list,
                    heading(
                            plan.summary() + (stock.open ? "" : " · last visit"),
                            plan.ready() ? accent : gold,
                            12));
        Restock restock = new Restock(c, plan, stock);
        if (restock.remaining >= 0)
            addRow(
                    list,
                    heading(
                            restock.tripSummary(c),
                            restock.remaining < plan.trips ? gold : accent,
                            11));
        String reminders = restock.reminders(c);
        if (!reminders.isEmpty()) addRow(list, heading(reminders, gold, 11));
        if (!plan.wornUpgrades.isEmpty() && (book.notifications || filter.equals("Upgrades")))
            addRow(list, button("Owned gear upgrades", () -> Tools.wornUpgrades(this, plan)));
        if (plan.upgrades > 0 && (book.notifications || filter.equals("Upgrades")))
            addRow(
                    list,
                    primary(
                            plan.upgrades + " upgrades to review",
                            () -> Tools.review(this, p, plan)));
        int patches = Farming.patches(p, pref);
        String trips = "Plan " + plan.trips + (plan.trips == 1 ? " trip" : " trips");
        if (patches > 0) trips = patches + (patches == 1 ? " patch" : " patches");
        JButton prepare = button(trips, () -> Tools.tripPlan(this, p, plan));
        prepare.setToolTipText(
                "Plan supplies for multiple trips"
                        + (patches > 0 ? " and choose patch count" : ""));
        addRow(list, line(25, prepare, button("Compare", () -> Comparison.show(this, List.of(p)))));
        addRow(list, button("Preview layout  ·  Restock", () -> Tools.preview(this, p)));
        boolean empty = plan.grid.isEmpty();
        if (empty)
            addRow(
                    list,
                    label(
                            stock.known ? "No matching bank items" : "Open a bank to match items",
                            dim,
                            11));
        addRow(list, label("TRIP CHECKLIST", gold, 10));
        Map<Entry, GridStyle> colors = GridStyle.classify(c, plan);
        String group = "";
        for (Entry e : plan.rows) {
            if (!e.section.equals(group)) {
                group = e.section;
                addRow(list, heading(group, dim, 11));
            }
            JPanel row = new JPanel(new BorderLayout(3, 0));
            row.setOpaque(false);
            JLabel icon = new JLabel();
            if (host != null) host.picture(icon, e.item);
            icon.setPreferredSize(new Dimension(34, 30));
            row.add(icon, BorderLayout.WEST);
            int itemWidth = listWidth() - 37;
            int height = 30;
            String text = c.name(e.item);
            JButton item = button(text, () -> Tools.slot(this, p, e));
            GridStyle style = colors.get(e);
            item.setBorder(
                    style == null
                            ? BorderFactory.createEmptyBorder(3, 4, 3, 4)
                            : BorderFactory.createCompoundBorder(
                                    BorderFactory.createMatteBorder(0, 2, 0, 0, style.edge),
                                    BorderFactory.createEmptyBorder(3, 2, 3, 4)));
            item.setHorizontalAlignment(SwingConstants.LEFT);
            boolean stack = Restock.stack(c, e.item);
            item.setToolTipText(
                    text
                            + " · "
                            + stockDetails(c, plan, stock, e)
                            + (!e.usable ? " · Requirements not met" : "")
                            + (style == null ? "" : " · " + style));
            item.setForeground(
                    e.usable ? (e.owned >= (stack ? 1 : e.target) ? accent : ink) : gold);
            item.setBackground(style == null ? tile : style.tile);
            row.add(item);
            if (book.showTargets && !stack) {
                String quantity =
                        !stock.known
                                ? "×" + e.target
                                : (e.optional
                                        ? "" + e.owned
                                        : Math.min(e.owned, e.target) + "/" + e.target);
                JLabel amount = label(quantity, dim, 11);
                FontMetrics metrics = amount.getFontMetrics(amount.getFont());
                if (metrics.stringWidth(quantity) > 62) quantity = quantity.replace("/", "/\n");
                int width = 34;
                for (String part : quantity.split("\n"))
                    width = Math.max(width, metrics.stringWidth(part) + 5);
                fit(amount, quantity, width, height);
                height = amount.getPreferredSize().height;
                amount.setPreferredSize(new Dimension(width, height));
                amount.setHorizontalAlignment(SwingConstants.CENTER);
                row.add(amount, BorderLayout.EAST);
                itemWidth -= width + 3;
            }
            fit(item, text, itemWidth, height);
            bound(row, item.getPreferredSize().height);
            addRow(list, row);
        }
    }

    void expand() {
        if (popup != null) popup.dispose();
        popup =
                new JDialog(
                        SwingUtilities.getWindowAncestor(this),
                        "Bank Tag Packs   /   " + page,
                        Dialog.ModalityType.MODELESS);
        popup.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        popup.setContentPane(gallery());
        popup.setSize(712, 516);
        popup.setLocationRelativeTo(SwingUtilities.getWindowAncestor(this));
        popup.setVisible(true);
    }

    JPanel gallery() {
        JPanel main = new JPanel(new BorderLayout(0, 9));
        main.setBackground(bg);
        main.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel results = column();
        JScrollPane scroller = new JScrollPane(results);
        scroller.getViewport().setBackground(bg);
        scroller.getVerticalScrollBar().setUnitIncrement(30);
        main.add(scroller);
        JTextField find = new JTextField();
        find.putClientProperty("JTextField.placeholderText", "Find an enabled pack");
        JComboBox<String> source =
                new JComboBox<>(
                        new String[] {"Enabled", "Pinned", "Favorites", "Recent", "Browse"});
        if (book.enabled.isEmpty()) source.setSelectedIndex(4);
        Set<String> closed = new HashSet<>();
        Runnable draw =
                () -> {
                    results.removeAll();
                    Map<String, List<Pack>> folders = new TreeMap<>();
                    int view = source.getSelectedIndex();
                    for (Pack p : book.collection.values()) {
                        if (!p.matches(find.getText())) continue;
                        if (view == 0 && !book.active(p)
                                || view == 1 && !book.pinned.contains(p.key)
                                || view == 2 && !book.favorites.contains(p.key)
                                || view == 3 && !book.recent.contains(p.key)
                                || view == 4 && !book.visible(p)) continue;
                        folders.computeIfAbsent(
                                        view == 3 ? "Recent" : book.folder(p),
                                        k -> new ArrayList<>())
                                .add(p);
                    }
                    if (folders.isEmpty())
                        addRow(
                                results,
                                label(
                                        "No packs found. Choose Browse to explore the catalog.",
                                        dim,
                                        13));
                    for (Map.Entry<String, List<Pack>> section : folders.entrySet()) {
                        String name = section.getKey();
                        if (view == 3)
                            section.getValue()
                                    .sort(Comparator.comparingInt(p -> book.recent.indexOf(p.key)));
                        boolean shut =
                                closed.contains(name)
                                        ^ ((view == 4 || book.enabled.size() > 120 && view == 0)
                                                && find.getText().isBlank());
                        JButton group =
                                button(
                                        (shut ? "▸  " : "▾  ")
                                                + name
                                                + "   "
                                                + section.getValue().size(),
                                        () -> {
                                            toggle(closed, name);
                                            source.setSelectedItem(source.getSelectedItem());
                                        });
                        group.setBackground(tile);
                        group.setHorizontalAlignment(SwingConstants.LEFT);
                        group.setForeground(
                                new Color(book.colors.getOrDefault(name, gold.getRGB())));
                        addRow(results, group);
                        if (shut) continue;
                        int width =
                                book.gallery == Gallery.Detailed
                                        ? 2
                                        : book.gallery == Gallery.Classic ? 3 : 4;
                        int cellWidth = (GALLERY_WIDTH - (width - 1) * 6) / width;
                        JPanel row = null;
                        int at = 0;
                        int height = 0;
                        for (Pack p : section.getValue()) {
                            if (at++ % width == 0) {
                                row = new JPanel(new GridLayout(1, width, 6, 0));
                                row.setOpaque(false);
                                height =
                                        book.gallery == Gallery.Compact
                                                ? 30
                                                : book.gallery == Gallery.Classic ? 44 : 62;
                                addRow(results, row);
                            }
                            String caption = p.label();
                            if (book.gallery == Gallery.Detailed)
                                caption +=
                                        "\n"
                                                + (stock.known
                                                        ? planner.plan(p, book, stock).summary()
                                                        : "Preview");
                            JButton cell =
                                    packButton(
                                            p,
                                            caption,
                                            cellWidth,
                                            () -> {
                                                if (popup != null) popup.dispose();
                                                if (stock.open) open(p);
                                                else Tools.preview(this, p);
                                            });
                            cell.setActionCommand(p.label());
                            if (book.favorites.contains(p.key)) cell.setForeground(gold);
                            height = Math.max(height, cell.getPreferredSize().height);
                            bound(row, height);
                            row.setPreferredSize(new Dimension(GALLERY_WIDTH, height));
                            row.add(cell);
                        }
                        if (row != null)
                            while (row.getComponentCount() < width) row.add(new JLabel());
                    }
                    results.revalidate();
                    results.repaint();
                };
        watch(find, draw);
        source.addActionListener(e -> draw.run());
        JPanel nav =
                line(
                        32,
                        find,
                        source,
                        select(
                                Gallery.values(),
                                book.gallery,
                                g -> {
                                    book.gallery = g;
                                    save();
                                    draw.run();
                                }));
        main.add(nav, BorderLayout.NORTH);
        main.add(
                label(
                        stock.open
                                ? "Select a pack to open it in the bank."
                                : "Preview mode · Open your bank to use a layout.",
                        dim,
                        12),
                BorderLayout.SOUTH);
        draw.run();
        return main;
    }
}
