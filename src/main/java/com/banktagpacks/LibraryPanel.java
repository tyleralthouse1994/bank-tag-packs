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

    @FunctionalInterface
    interface Installer {
        void install(
                LibraryPanel panel,
                Book owner,
                String profile,
                String linked,
                String label,
                int icon,
                int[] cells,
                java.util.function.BiConsumer<String, String> callback);
    }

    final BankTagPacksPlugin host;
    Installer installer;
    final Catalog c;
    final Planner planner;
    final Gson gson;
    final JTextField search = new JTextField();
    private final JPanel list = column();
    private final JPanel top = column();
    private final JScrollPane scroll = new JScrollPane(list);
    private final JLabel status = new JLabel();
    String style = "Any style", tier = "All tiers", access = "Any access";
    final Sidebar sidebar = new Sidebar(this);
    int panelScroll;
    final Deque<String> undo = new ArrayDeque<>();
    private final Map<Integer, Integer> scrolls = new HashMap<>();
    final Set<String> selected = new LinkedHashSet<>();
    String profile, page = "Main";
    List<String> pages = new ArrayList<>(List.of("Main"));
    volatile Book book;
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
    private JPanel galleryView;
    private boolean review;
    private int reviewScroll, reviewLimit = 30;
    private String reviewType = "All suggestions";
    private final JTextField reviewSearch = new JTextField();
    private final javax.swing.Timer reviewTyping;
    private final Set<String> busy = new HashSet<>();

    static final class Links {
        Map<String, int[]> targets = new HashMap<>();
        Map<String, int[]> saved = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        Set<String> pending = new LinkedHashSet<>();
    }

    Links links = new Links();
    boolean bulk, restocking;
    String notice = "";

    LibraryPanel(BankTagPacksPlugin host, Catalog c, Planner planner, Gson gson) {
        super(false);
        this.host = host;
        if (host != null) installer = host::install;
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
        reviewTyping =
                new javax.swing.Timer(
                        160,
                        e -> {
                            reviewLimit = 30;
                            if (review) refresh(0);
                        });
        reviewTyping.setRepeats(false);
        watch(reviewSearch, reviewTyping::restart);
        watch(search, typing::restart);
        search.addActionListener(
                e -> {
                    String term = search.getText().trim();
                    if (!term.isEmpty() && term.length() < 65) {
                        remember(book.history, term, 8);
                        save();
                    }
                });
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("control F"), "findPack");
        getActionMap()
                .put(
                        "findPack",
                        new AbstractAction() {
                            public void actionPerformed(ActionEvent e) {
                                if (review) {
                                    reviewSearch.requestFocusInWindow();
                                    reviewSearch.selectAll();
                                } else if (detail == null && !sidebar.open()) {
                                    search.requestFocusInWindow();
                                    search.selectAll();
                                }
                            }
                        });
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "previous");
        getActionMap()
                .put(
                        "previous",
                        new AbstractAction() {
                            public void actionPerformed(ActionEvent e) {
                                if (galleryView != null) closeGallery();
                                else if (sidebar.open() || review || detail != null) back();
                                else if (!search.getText().isEmpty()) {
                                    search.setText("");
                                }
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
        closeGallery();
        review = false;
        reviewSearch.setText("");
        reviewType = "All suggestions";
        busy.clear();
        links = new Links();
        if (host != null) {
            String raw = host.read(profile, linkKey());
            if (raw != null) {
                try {
                    Links data = gson.fromJson(raw, Links.class);
                    if (data == null
                            || data.names == null
                            || data.pending == null
                            || data.targets == null
                            || data.saved == null) throw new IllegalArgumentException();
                    links = data;
                } catch (RuntimeException ex) {
                    readOnly = true;
                }
            }
            host.settings(book, profile != null && !readOnly, host.read(profile, "book0") != null);
        }
        undo.clear();
        sidebar.clear();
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
            if (suggestions > 0) notice = suggestions + " upgrade suggestions · Tools";
            if (before != book.prefs.values().stream().mapToInt(f -> f.fills.size()).sum()) save();
        }
        if (data.open && !readOnly && installer != null) {
            if (busy.isEmpty()
                    && links.names.values().removeIf(name -> !data.tabs.contains(name))) {
                links.saved.keySet().retainAll(links.names.keySet());
                links.targets.keySet().retainAll(links.names.keySet());
                saveLinks();
            }
            syncTabs(visit);
            for (String id : new ArrayList<>(links.pending)) {
                Pack pack = book.collection.get(id);
                if (pack != null && !busy.contains(id)) addTab(pack);
            }
        }
        publishOverlay();
        if ((isShowing() || first) && !sidebar.editing()) refresh();
    }

    @Override
    public void onActivate() {
        refresh();
    }

    void dispose() {
        typing.stop();
        reviewTyping.stop();
        closeGallery();
    }

    private String linkKey() {
        return "tabs" + pages.indexOf(page);
    }

    private void saveLinks() {
        if (host != null && !readOnly) host.write(profile, linkKey(), gson.toJson(links));
    }

    void settingsChanged() {
        closeGallery();
        if (host != null) host.settings(book, false, false);
        publishOverlay();
        shortcuts();
        header();
        refresh();
    }

    boolean savingTab() {
        return !busy.isEmpty();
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
        publishOverlay();
        shortcuts();
        if (links.pending.removeIf(id -> !book.collection.containsKey(id))) saveLinks();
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

    int listWidth() {
        // Include the scrollbar even when the list is short, so filtering cannot clip a row.
        return PANEL_WIDTH - 16 - scroll.getVerticalScrollBar().getPreferredSize().width;
    }

    /** Wrap by measured width and use Swing's actual HTML height, including LAF line spacing. */
    static void fit(JComponent target, String text, int width, int minHeight) {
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

    JLabel heading(String text, Color color, int size) {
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
        JLabel name = label("Bank Tag Packs", gold, 16);
        name.setIcon(new ImageIcon(BankTagPacksPlugin.icon()));
        name.setIconTextGap(7);
        title.add(name);
        bound(title, 30);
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
        if (sidebar.open()) {
            addRow(top, line(26, button("‹ Back", this::back), label(sidebar.screen, gold, 11)));
        } else if (review) {
            addRow(top, line(26, button("‹ Back", this::back), label("Bank review", gold, 12)));
            reviewSearch.putClientProperty("JTextField.placeholderText", "Find an item");
            reviewSearch.setFont(font(12, false));
            bound(reviewSearch, 27);
            addRow(top, reviewSearch);
            addRow(
                    top,
                    select(
                            new String[] {
                                "All suggestions",
                                "Part doses",
                                "Low charges",
                                "Spare equipment",
                                "Storage",
                                "Quest items",
                                "Empty placeholders",
                                "Outside my packs",
                                "Untagged"
                            },
                            reviewType,
                            value -> {
                                reviewType = value;
                                reviewLimit = 30;
                                refresh(0);
                            }));
        } else if (detail == null) {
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
                                            && !advanced()
                                    ? "Filters"
                                    : "Filtered",
                            () -> showPage("Filters"));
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
                                        s -> {
                                            if (host == null) apply(() -> book.scope = s);
                                            else host.scope(s);
                                        }),
                                button("Bank review", this::bankReview)));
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
                                button("Bank review", this::bankReview)));
        } else
            addRow(
                    top,
                    line(
                            26,
                            button("‹ Back", this::back),
                            button("Bank review", this::bankReview)));
        top.revalidate();
        top.repaint();
    }

    boolean advanced() {
        return !style.equals("Any style")
                || !tier.equals("All tiers")
                || !access.equals("Any access");
    }

    void showPage(String page) {
        if (!sidebar.open()) panelScroll = scroll.getVerticalScrollBar().getValue();
        sidebar.screen = page;
        header();
        refresh(0);
    }

    void resetFilters() {
        style = "Any style";
        tier = "All tiers";
        access = "Any access";
        filter = category = "All";
        keyword = "";
        budget = 0;
        search.setText("");
        typing.stop();
        shown = 32;
    }

    void go(int i) {
        sidebar.clear();
        closeGallery();
        if (detail == null && !review) scrolls.put(tab, scroll.getVerticalScrollBar().getValue());
        review = false;
        tab = i;
        detail = null;
        selected.clear();
        bulk = false;
        resetFilters();
        header();
        refresh(scrolls.getOrDefault(tab, 0));
    }

    void bankReview() {
        sidebar.clear();
        if (!review) reviewScroll = scroll.getVerticalScrollBar().getValue();
        review = true;
        reviewLimit = 30;
        header();
        refresh(0);
    }

    void back() {
        if (sidebar.open()) {
            sidebar.clear();
            header();
            refresh(panelScroll);
            return;
        }
        if (review) {
            review = false;
            header();
            refresh(reviewScroll);
            return;
        }
        detail = null;
        header();
        refresh(detailScroll);
    }

    void inspect(Pack p) {
        sidebar.clear();
        String query = search.getText().trim();
        if (!query.isEmpty()
                && query.length() < 65
                && !query.contains("<")
                && (book.history.isEmpty() || !query.equals(book.history.get(0)))) {
            remember(book.history, query, 8);
            save();
        }
        closeGallery();
        if (detail == null) detailScroll = scroll.getVerticalScrollBar().getValue();
        detail = p.key;
        restocking = false;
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
        if (sidebar.open()) sidebar.draw(list);
        else if (review) renderReview();
        else if (detail != null && book.collection.containsKey(detail))
            showDetail(book.collection.get(detail));
        else renderList();
        String line =
                book.enabled.size()
                        + (book.enabled.size() == 1 ? " pack" : " packs")
                        + "  ·  1.6.0  ·  "
                        + (stock.open
                                ? "Bank open"
                                : stock.known ? "Last bank visit" : "Visit a bank");
        if (!links.pending.isEmpty()) line = links.pending.size() + " queued for next bank visit";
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
            if (tab == 1 && !book.enabled.contains(p.key) && !links.pending.contains(p.key))
                continue;
            if (tab == 2 && !book.favorites.contains(p.key)) continue;
            if (tab == 3 && !book.custom.contains(p.key) && book.pref(p).edit.isEmpty()) continue;
            if (!Discovery.category(c, p, category) || !Discovery.style(c, p, style)) continue;
            if (!tier.equals("All tiers") && !Sidebar.tier(p, tier)) continue;
            if (!term.isEmpty() && !p.matches(term) || !keyword.isEmpty() && !p.matches(keyword))
                continue;
            if (filter.equals("Outside My packs") && book.enabled.contains(p.key)
                    || filter.equals("In My packs") && !book.enabled.contains(p.key)) continue;
            if (filter.equals("Pinned") && !book.pinned.contains(p.key)) continue;
            if (filter.equals("Favorites") && !book.favorites.contains(p.key)) continue;
            if (filter.equals("Recent") && !book.recent.contains(p.key)) continue;
            if (filter.equals("Updated") && !changed(p)) continue;
            if (filter.equals("Boss guides") && !Discovery.boss(c, p)) continue;
            if (Set.of("Ready", "Almost ready", "Owned items", "Upgrades", "Tab changes")
                            .contains(filter)
                    || !access.equals("Any access")
                    || budget > 0) {
                if (!stock.known) continue;
                Plan plan = planner.plan(p, book, stock);
                if (filter.equals("Ready") && !plan.ready()) continue;
                if (filter.equals("Almost ready") && !Discovery.almost(plan)
                        || filter.equals("Owned items") && plan.found == 0
                        || filter.equals("Tab changes") && !differs(p, plan)) continue;
                if (access.equals("Levels and account") && !Discovery.eligible(plan)) continue;
                if (access.equals("Free items owned")
                        && (!plan.ready()
                                || plan.rows.stream()
                                        .anyMatch(
                                                e ->
                                                        !e.optional
                                                                && stock.members.contains(e.item))))
                    continue;
                if (access.equals("Quest completed")
                        && !stock.completed.contains(Discovery.QUESTS.get(p.activity))) continue;
                if (access.equals("Quest unfinished")
                        && !stock.unfinished.contains(Discovery.QUESTS.get(p.activity))) continue;
                if (filter.equals("Upgrades") && plan.upgrades == 0 && plan.wornUpgrades.isEmpty())
                    continue;
                if (budget > 0 && (plan.incompletePrice || plan.price > budget)) continue;
            }
            result.add(p);
        }
        if (!term.isEmpty() && result.stream().anyMatch(p -> p.activity.equalsIgnoreCase(term)))
            result.removeIf(p -> !p.activity.equalsIgnoreCase(term));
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

    private static String groupFor(String suggestion) {
        if (suggestion.startsWith("Untagged")) return "Untagged";
        if (suggestion.startsWith("Part dose")) return "Part doses";
        if (suggestion.startsWith("Low charges")) return "Low charges";
        if (suggestion.startsWith("Multiple")) return "Spare equipment";
        if (suggestion.startsWith("Quest")) return "Quest items";
        if (suggestion.startsWith("Empty")) return "Empty placeholders";
        if (suggestion.startsWith("Outside")) return "Outside my packs";
        return "Storage";
    }

    private void renderReview() {
        if (!stock.known) {
            addRow(list, heading("Visit your bank to check your items.", dim, 12));
            return;
        }
        javax.swing.table.DefaultTableModel model = Tools.observations(this);
        String query = reviewSearch.getText().strip().toLowerCase(Locale.ROOT);
        List<Integer> matches = new ArrayList<>();
        for (int i = 0; i < model.getRowCount(); ++i) {
            String type = groupFor((String) model.getValueAt(i, 2));
            if (reviewType.equals("All suggestions") || reviewType.equals(type))
                if (model.getValueAt(i, 0).toString().toLowerCase(Locale.ROOT).contains(query))
                    matches.add(i);
        }
        matches.sort(
                Comparator.comparingInt(
                        i -> {
                            String type = groupFor((String) model.getValueAt(i, 2));
                            switch (type) {
                                case "Outside my packs":
                                    return 3;
                                case "Quest items":
                                    return 2;
                                case "Storage":
                                    return 1;
                                default:
                                    return 0;
                            }
                        }));
        addRow(
                list,
                heading(
                        matches.size()
                                + (matches.size() == 1 ? " suggestion" : " suggestions")
                                + (stock.open ? " · Bank open" : " · Last visit"),
                        accent,
                        12));
        addRow(list, heading("Review only. Check each item before letting it go.", dim, 11));
        if (matches.isEmpty()) addRow(list, heading("No items match this filter.", dim, 11));
        for (int i : matches.subList(0, Math.min(matches.size(), reviewLimit))) {
            JPanel card = box();
            Object count = model.getValueAt(i, 1);
            JLabel item = label(model.getValueAt(i, 0).toString(), ink, 12);
            fit(item, item.getText() + (count == null ? "" : "  × " + count), listWidth() - 14, 18);
            addRow(card, item);
            String note = model.getValueAt(i, 2).toString();
            JLabel reason = label(note, gold, 11);
            reason.setFont(font(11, false));
            fit(reason, note, listWidth() - 14, 16);
            addRow(card, reason);
            if (note.startsWith("Untagged"))
                addRow(
                        card,
                        button(
                                "Find layouts",
                                () -> {
                                    go(0);
                                    search.setText(model.getValueAt(i, 0).toString());
                                    typing.stop();
                                    refresh(0);
                                }));
            addRow(list, card);
        }
        if (matches.size() > reviewLimit)
            addRow(
                    list,
                    button(
                            "Show more",
                            () -> {
                                reviewLimit += 30;
                                refresh();
                            }));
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
                            button("Tools", () -> showPage("Tools")));
            actions.setPreferredSize(new Dimension(104, 23));
            toolbar.add(actions, BorderLayout.EAST);
            bound(toolbar, 23);
            addRow(list, toolbar);
        }
        if (packs.isEmpty()) {
            addRow(
                    list,
                    heading(
                            !stock.known
                                            && (Set.of(
                                                                    "Ready",
                                                                    "Almost ready",
                                                                    "Owned items",
                                                                    "Upgrades",
                                                                    "Tab changes")
                                                            .contains(filter)
                                                    || !access.equals("Any access")
                                                    || budget > 0)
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
                        && !advanced()
                        && !bulk;
        if (tab == 0 && !bulk && !root && !filter.equals("Recent")) recommend(packs);
        if (tab == 1 && !bulk && !filter.equals("Tab changes") && stock.known) {
            long count =
                    packs.stream()
                            .filter(
                                    p ->
                                            links.saved.containsKey(p.key)
                                                    && differs(p, planner.plan(p, book, stock)))
                            .count();
            if (count > 0)
                addRow(
                        list,
                        button(
                                "Review tab changes (" + count + ")",
                                () -> {
                                    filter = "Tab changes";
                                    header();
                                    refresh(0);
                                }));
        }
        Set<String> shortcuts = new HashSet<>();
        if (root
                && stock.known
                && book.notifications
                && !book.enabled.isEmpty()
                && !upgradeList().isEmpty())
            addRow(list, button("Review gear upgrades", () -> showPage("Upgrades")));
        if (root && book.personalized && stock.known) forYou();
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
        if (root
                && book.prefs.keySet().stream()
                        .map(book.collection::get)
                        .filter(Objects::nonNull)
                        .anyMatch(this::changed))
            addRow(
                    list,
                    button(
                            "Updated templates",
                            () -> {
                                filter = "Updated";
                                header();
                                refresh(0);
                            }));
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
                boolean closed =
                        tab == 1
                                ? book.foldedFolders.contains(name)
                                : !book.expandedSections.contains(name);
                String heading = (closed ? "▸  " : "▾  ") + name + "   " + group.getValue().size();
                JButton folder =
                        button(
                                heading,
                                () -> {
                                    toggle(
                                            tab == 1 ? book.foldedFolders : book.expandedSections,
                                            name);
                                    save();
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
                    boolean open = book.expandedSections.contains(id);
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
                                        toggle(book.expandedSections, id);
                                        save();
                                        refresh();
                                    });
                    a.setToolTipText(p.activity + " · " + variants.size() + " layouts");
                    addRow(list, a);
                    if (!open) continue;
                    if (!bulk) recommend(variants);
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
                    if (c.community.contains(p.key))
                        addRow(card, label("REVIEWED COMMUNITY", accent, 10));
                    if (stock.known && book.showReady) {
                        Plan result = planner.plan(p, book, stock);
                        if (differs(p, result))
                            addRow(
                                    card,
                                    button(
                                            "Review tab changes",
                                            () -> {
                                                inspect(p);
                                                showPage("Tab update");
                                            }));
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
                    addRow(card, tabAction(p));
                    addRow(list, card);
                }
            }
        }
    }

    Map<Integer, List<Pack>> upgradeList() {
        Map<Integer, List<Pack>> groups = new LinkedHashMap<>();
        if (!stock.known) return groups;
        for (String key : book.enabled) {
            Pack p = book.collection.get(key);
            if (p == null || !book.active(p)) continue;
            Plan plan = planner.plan(p, book, stock);
            Set<Integer> ids = new LinkedHashSet<>(plan.wornUpgrades.values());
            for (Entry e : plan.rows) if (e.upgrade > 0) ids.add(e.upgrade);
            for (int id : ids) groups.computeIfAbsent(id, x -> new ArrayList<>()).add(p);
        }
        return groups;
    }

    private void publishOverlay() {
        if (host == null) return;
        PackOverlay.Snapshot snapshot = null;
        if (stock.open && stock.activeTag != null && book.indicators)
            for (Map.Entry<String, String> link : links.names.entrySet()) {
                if (!stock.activeTag.equals(link.getValue())) continue;
                Pack p = book.collection.get(link.getKey());
                if (p != null && book.active(p))
                    snapshot =
                            PackOverlay.snapshot(
                                    link.getValue(),
                                    links.saved.get(p.key),
                                    links.targets.get(p.key),
                                    planner.plan(p, book, stock),
                                    book,
                                    book.pref(p),
                                    stock,
                                    c);
                break;
            }
        host.markers(snapshot);
    }

    private final Set<String> pausedSync = new HashSet<>();

    private void syncTabs(boolean visit) {
        if (visit) pausedSync.clear();
        if (book.sync == Sync.Manual || !stock.open || host == null || profile == null) return;
        Book owner = book;
        int notices = 0;
        for (Map.Entry<String, String> link : new ArrayList<>(links.names.entrySet())) {
            Pack p = book.collection.get(link.getKey());
            if (p == null || !book.active(p) || busy.contains(p.key) || pausedSync.contains(p.key))
                continue;
            int[] saved = links.saved.get(p.key);
            if (saved == null) continue;
            Plan plan = planner.plan(p, owner, stock);
            if (!SmartBank.newlyAvailable(saved, plan)) continue;
            notices++;
            if (owner.sync != Sync.FillEmpty || sidebar.screen.equals("Tab update")) continue;
            int[] next = SmartBank.fill(saved, links.targets.get(p.key), plan, stock);
            if (next == null) continue;
            String name = link.getValue();
            busy.add(p.key);
            host.fill(
                    this,
                    owner,
                    profile,
                    stock,
                    name,
                    saved,
                    next,
                    (ok, message) -> {
                        if (owner != book) return;
                        busy.remove(p.key);
                        if (ok
                                && name.equals(links.names.get(p.key))
                                && Arrays.equals(saved, links.saved.get(p.key))) {
                            links.saved.put(p.key, next.clone());
                            saveLinks();
                            publishOverlay();
                        } else if (!ok) pausedSync.add(p.key);
                        if (sidebar.editing()) message(message);
                        else {
                            notice = message;
                            refresh();
                        }
                    });
        }
        if (notices > 0 && visit && notice.isEmpty())
            notice = notices + (notices == 1 ? " tab has" : " tabs have") + " new items · My packs";
    }

    private void forYou() {
        JButton header =
                button(
                        (book.recommendationsOpen ? "▾  " : "▸  ") + "For you",
                        () -> {
                            book.recommendationsOpen = !book.recommendationsOpen;
                            save();
                            refresh();
                        });
        header.setForeground(accent);
        header.setHorizontalAlignment(SwingConstants.LEFT);
        addRow(list, header);
        if (!book.recommendationsOpen) return;
        List<SmartBank.Match> picks = SmartBank.shortlist(c, planner, book, stock, links);
        if (picks.isEmpty()) {
            addRow(list, heading("Ready setups and saved pack updates appear here.", dim, 11));
            return;
        }
        for (SmartBank.Match pick : picks) {
            Pack p = pick.pack;
            JButton item = packButton(p, p.label(), listWidth(), () -> inspect(p));
            addRow(list, item);
            JPanel row = new JPanel(new BorderLayout(3, 0));
            row.setOpaque(false);
            JLabel note = label(pick.caption, dim, 10);
            fit(note, pick.caption, listWidth() - 73, 23);
            row.add(note);
            JButton action = tabAction(p);
            if (links.names.containsKey(p.key) && pick.caption.equals("Tab update available"))
                action =
                        button(
                                "Review",
                                () -> {
                                    inspect(p);
                                    showPage("Tab update");
                                });
            action.setPreferredSize(new Dimension(69, 23));
            row.add(action, BorderLayout.EAST);
            bound(row, Math.max(23, note.getPreferredSize().height));
            addRow(list, row);
        }
    }

    void recommend(List<Pack> variants) {
        if (!variants.isEmpty() && variants.stream().allMatch(p -> p.activity.equals("Barrows")))
            variants.sort(
                    Comparator.comparingInt(
                            p ->
                                    p.key.equals("b-barrows-iron")
                                            ? 0
                                            : p.key.equals("b-barrows-max") ? 1 : 2));
        Pack best = Discovery.pick(variants, planner, book, stock);
        if (best == null || !book.showReady) return;
        variants.remove(best);
        variants.add(0, best);
        addRow(
                list,
                label("BEST MATCH  ·  " + (stock.open ? "BANK OPEN" : "LAST VISIT"), accent, 10));
    }

    boolean differs(Pack p, Plan plan) {
        int[] previous = links.saved.get(p.key);
        return stock.known
                && links.names.containsKey(p.key)
                && previous != null
                && !plan.grid.isEmpty()
                && !Arrays.equals(previous, NativeTabs.positions(plan));
    }

    void approveChange(Pack p, int[] before, int[] after) {
        if (readOnly || host == null || !stock.open || profile == null || savingTab()) return;
        String name = links.names.get(p.key);
        if (name == null
                || before == null
                || !Arrays.equals(before, links.saved.get(p.key))
                || !Arrays.equals(after, NativeTabs.positions(planner.plan(p, book, stock)))) {
            notice = "The pack changed. Review it again.";
            refresh(0);
            return;
        }
        Book owner = book;
        int[] goals = SmartBank.targets(planner.plan(p, book, stock));
        busy.add(p.key);
        refresh(0);
        host.request(
                this,
                owner,
                profile,
                name,
                p.label(),
                p.icon(),
                after,
                before,
                (done, text) -> {
                    if (owner != book) return;
                    busy.remove(p.key);
                    if (done != null) {
                        links.saved.put(p.key, after.clone());
                        links.targets.put(p.key, goals);
                        publishOverlay();
                        saveLinks();
                        sidebar.clear();
                        header();
                    }
                    notice = text;
                    refresh(0);
                });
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

    private JButton tabAction(Pack p) {
        boolean added = links.names.containsKey(p.key);
        boolean pending = links.pending.contains(p.key);
        boolean saving = busy.contains(p.key);
        String text =
                saving ? "Adding…" : pending ? "Cancel queued tab" : added ? "View tab" : "Add";
        JButton action =
                added || pending
                        ? button(text, () -> tabClick(p))
                        : primary(text, () -> tabClick(p));
        action.setEnabled(!saving && !readOnly && (host == null || profile != null));
        action.setToolTipText(
                pending
                        ? "Cancel adding this tab at your next visit"
                        : added
                                ? "Show " + links.names.get(p.key) + " in Bank Tags"
                                : stock.open
                                        ? "Save a tab on the left of your bank"
                                        : "Add this tab when you next open the bank");
        return action;
    }

    void openKey(String id) {
        Pack p = book.collection.get(id);
        if (p != null && book.active(p)) tabClick(p);
    }

    void tabClick(Pack p) {
        if (readOnly || busy.contains(p.key) || installer == null) return;
        if (links.pending.remove(p.key)) {
            saveLinks();
            notice = "Queued tab cancelled";
            refresh();
        } else if (stock.open) addTab(p);
        else if (links.names.containsKey(p.key)) message("Visit your bank to view this tab.");
        else {
            links.pending.add(p.key);
            saveLinks();
            notice = "Queued for your next bank visit";
            refresh();
        }
    }

    private void addTab(Pack p) {
        if (installer == null || !busy.add(p.key)) return;
        Book owner = book;
        String linked = links.names.get(p.key);
        Plan plan = planner.plan(p, book, stock);
        int[] cells = NativeTabs.positions(plan);
        int[] goals = SmartBank.targets(plan);
        int icon = book.pref(p).icon > 0 ? book.pref(p).icon : p.icon();
        if (linked == null && plan.grid.isEmpty()) {
            boolean queued = links.pending.contains(p.key);
            finishTab(p, null, "No matching items in this bank");
            if (detail == null && !review && !sidebar.open() && !queued && isShowing()) {
                inspect(p);
                message("No match. See suggested items below.");
            }
            return;
        }
        refresh();
        installer.install(
                this,
                owner,
                profile,
                linked,
                p.label(),
                icon,
                cells,
                (name, text) -> {
                    if (book == owner) {
                        if (name != null && !name.equals(linked)) {
                            links.saved.put(p.key, cells.clone());
                            links.targets.put(p.key, goals);
                        }
                        finishTab(p, name, text);
                    }
                });
    }

    private void finishTab(Pack p, String name, String text) {
        busy.remove(p.key);
        links.pending.remove(p.key);
        if (name != null) {
            links.names.put(p.key, name);
            book.visits.merge(p.key, 1, (a, b) -> Math.min(a, 9999) + 1);
            book.enable(p, true);
            if (book.recentCount > 0) remember(book.recent, p.key, book.recentCount);
            planner.baseline(p, book, stock);
            save();
        }
        saveLinks();
        notice = text;
        refresh();
    }

    private void showDetail(Pack p) {
        Plan plan = planner.plan(p, book, stock);
        Pref pref = book.pref(p);
        addRow(list, heading(p.activity, gold, 15));
        addRow(list, heading(p.title, ink, 12));
        if (p.key.equals("b-barrows-iron"))
            addRow(
                    list,
                    heading(
                            "Wind Bolt uses chaos runes with a staff of air. Bring a spade. Check"
                                + " your route and prayers.",
                            dim,
                            11));
        if (p.key.equals("b-barrows-max"))
            addRow(
                    list,
                    heading(
                            "Fixed Shadow setup. Check charges and switch off the two-handed staff"
                                + " to use the hilt.",
                            dim,
                            11));
        addRow(list, tabAction(p));
        if (differs(p, plan))
            addRow(list, button("Review tab changes", () -> showPage("Tab update")));
        if (links.names.containsKey(p.key) && !links.saved.containsKey(p.key))
            addRow(
                    list,
                    heading(
                            "Earlier tab protected. Duplicate this pack to install changes.",
                            dim,
                            11));
        addRow(
                list,
                line(
                        25,
                        button("Edit", () -> Tools.editor(this, p, false)),
                        button("More", () -> showPage("Options"))));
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
            addRow(list, button("Owned gear upgrades", () -> showPage("Worn gear")));
        if (plan.upgrades > 0 && (book.notifications || filter.equals("Upgrades")))
            addRow(
                    list,
                    primary(plan.upgrades + " upgrades to review", () -> showPage("Upgrades")));
        int patches = Farming.patches(p, pref);
        String trips = "Plan " + plan.trips + (plan.trips == 1 ? " trip" : " trips");
        if (patches > 0) trips = patches + (patches == 1 ? " patch" : " patches");
        JButton prepare = button(trips, () -> showPage("Trip plan"));
        prepare.setToolTipText(
                "Plan supplies for multiple trips"
                        + (patches > 0 ? " and choose patch count" : ""));
        addRow(list, line(25, prepare, button("Compare", () -> Comparison.show(this, List.of(p)))));
        if (!plan.reserves.isEmpty())
            addRow(list, heading("Supply reserves excluded from trip totals", dim, 11));
        if (!plan.grid.isEmpty()) addRow(list, InlineLayout.grid(this, p, plan));
        if (Discovery.boss(c, p))
            addRow(
                    list,
                    line(
                            25,
                            button("Restock", () -> InlineLayout.toggleRestock(this)),
                            button("Gear idea", () -> showPage("Gear idea"))));
        else addRow(list, button("Restock", () -> InlineLayout.toggleRestock(this)));
        if (!book.revisions.getOrDefault(p.key, List.of()).isEmpty())
            addRow(list, button("Version history", () -> showPage("History")));
        net.runelite.api.Quest quest = Discovery.QUESTS.get(p.activity);
        if (quest != null && stock.unfinished.contains(quest))
            addRow(list, heading("Check access · " + quest.getName() + " unfinished", gold, 11));
        for (String warning : Discovery.warnings(c, plan, stock))
            addRow(list, heading(warning, gold, 11));
        if (restocking) InlineLayout.restock(this, list, plan, restock);
        boolean empty = plan.grid.isEmpty();
        if (empty)
            addRow(
                    list,
                    label(
                            stock.known ? "No matching bank items" : "Open a bank to match items",
                            dim,
                            11));
        if (empty && book.mode(p) != Mode.Complete)
            addRow(list, button("See suggested items", () -> showPage("Suggested")));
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
        if (galleryView != null) return;
        top.setVisible(false);
        remove(scroll);
        galleryView = gallery();
        add(galleryView, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void closeGallery() {
        if (galleryView == null) return;
        remove(galleryView);
        galleryView = null;
        top.setVisible(true);
        add(scroll, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    JPanel gallery() {
        JPanel main = new JPanel(new BorderLayout(0, 9));
        main.setBackground(bg);
        main.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel results = column();
        JScrollPane scroller = new JScrollPane(results);
        scroller.getViewport().setBackground(bg);
        scroller.getVerticalScrollBar().setUnitIncrement(30);
        main.add(scroller);
        JTextField find = new JTextField();
        find.putClientProperty("JTextField.placeholderText", "Find a pack");
        JComboBox<String> source =
                new JComboBox<>(
                        new String[] {"In My packs", "Pinned", "Favorites", "Recent", "Browse"});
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
                                heading(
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
                        fit(group, group.getText(), listWidth() - 4, 26);
                        group.setBackground(tile);
                        group.setHorizontalAlignment(SwingConstants.LEFT);
                        group.setForeground(
                                new Color(book.colors.getOrDefault(name, gold.getRGB())));
                        addRow(results, group);
                        if (shut) continue;
                        for (Pack p : section.getValue()) {
                            String caption = p.label();
                            if (book.gallery == Gallery.Detailed)
                                caption +=
                                        "\n"
                                                + (stock.known
                                                        ? planner.plan(p, book, stock).summary()
                                                        : "View details");
                            JButton cell =
                                    packButton(p, caption, listWidth() - 4, () -> inspect(p));
                            if (book.gallery == Gallery.Compact) {
                                cell.setFont(font(10, false));
                                fit(cell, caption, listWidth() - book.iconSize - 10, 24);
                            }
                            cell.setActionCommand(p.label());
                            if (book.favorites.contains(p.key)) cell.setForeground(gold);
                            addRow(results, cell);
                        }
                    }
                    results.revalidate();
                    results.repaint();
                };
        watch(find, draw);
        source.addActionListener(e -> draw.run());
        JPanel nav = column();
        addRow(nav, line(29, button("‹ Back", this::closeGallery), label("Gallery", gold, 13)));
        bound(find, 28);
        addRow(nav, find);
        source.setFont(font(11, false));
        addRow(
                nav,
                line(
                        27,
                        source,
                        select(
                                Gallery.values(),
                                book.gallery,
                                g -> {
                                    book.gallery = g;
                                    if (host != null) host.gallery(g);
                                    save();
                                    draw.run();
                                })));
        main.add(nav, BorderLayout.NORTH);
        draw.run();
        return main;
    }
}
