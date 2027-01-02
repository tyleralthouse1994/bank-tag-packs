package com.banktagpacks;

import static com.banktagpacks.Catalog.*;

import com.google.gson.Gson;

import java.util.*;

/** Player-owned choices. The bundled templates never change when a player edits a pack. */
public final class Book {
    public enum Sync {
        Manual,
        Notify,
        FillEmpty
    }

    Sync sync = Sync.Notify;
    boolean personalized = true,
            indicators = true,
            markReady = false,
            markLow = true,
            markMissing = true,
            markUpgrade = true,
            markLocked = true;
    boolean recommendationsOpen = true;
    Map<String, Integer> visits = new HashMap<>();
    Map<String, Integer> reserves = new LinkedHashMap<>();

    public enum Mode {
        Banked,
        Owned,
        Best,
        Complete,
        Personal
    }

    public enum Shape {
        Automatic,
        Combined,
        Equipment,
        Inventory,
        Zigzag,
        Categorized,
        Compact,
        Custom
    }

    public enum Palette {
        Classic,
        RuneLite,
        Modern,
        Hybrid,
        Compact
    }

    public enum Gallery {
        Compact,
        Classic,
        Detailed
    }

    public enum Folders {
        Automatic,
        Manual,
        Hybrid
    }

    public enum Account {
        Main,
        Ironman,
        Hardcore,
        Group,
        Ultimate,
        Pure,
        Skiller,
        Free
    }

    public enum Scope {
        Essential,
        Extended,
        Complete
    }

    static final class Pref {
        String folder = "", note = "", name = "", edit = "", base = "";
        int icon;
        // A zero patch count keeps the suggested route for a newly installed pack.
        int trips = 1, patches;
        String farmTemplate = "";
        Mode mode;
        Shape shape;
        Map<Integer, Integer> locks = new HashMap<>(),
                fills = new HashMap<>(),
                positions = new HashMap<>();
        Set<Integer> ignored = new HashSet<>(), excluded = new HashSet<>();

        Pref() {}

        // A saved revision owns its collections so later edits cannot change it.
        Pref(Pref source) {
            folder = source.folder;
            note = source.note;
            name = source.name;
            edit = source.edit;
            base = source.base;
            icon = source.icon;
            trips = source.trips;
            patches = source.patches;
            farmTemplate = source.farmTemplate;
            mode = source.mode;
            shape = source.shape;
            locks.putAll(source.locks);
            fills.putAll(source.fills);
            positions.putAll(source.positions);
            ignored.addAll(source.ignored);
            excluded.addAll(source.excluded);
        }

        void resetSlots() {
            locks.clear();
            fills.clear();
            ignored.clear();
            positions.clear();
        }
    }

    Set<String> expandedSections = new HashSet<>(), foldedFolders = new HashSet<>();
    Map<String, String> supplies = new LinkedHashMap<>();
    Map<String, List<Pref>> revisions = new LinkedHashMap<>();
    Scope scope = Scope.Extended;
    Palette palette = Palette.Hybrid;
    Mode mode = Mode.Banked;
    Shape shape = Shape.Automatic;
    Gallery gallery = Gallery.Classic;
    Folders folders = Folders.Hybrid;
    Account account = Account.Main;
    boolean fixed = true,
            lowCharges = true,
            pins = true,
            expanded = true,
            showReady = true,
            showTargets = true;
    boolean levelCheck = true, hideWild, notifications = true;
    int recentCount = 5, iconSize = 24;
    int runeReminder = 100, ammoReminder = 50;
    List<String> recent = new ArrayList<>(), history = new ArrayList<>();
    Set<String> enabled = new LinkedHashSet<>(),
            pinned = new LinkedHashSet<>(),
            favorites = new LinkedHashSet<>();
    Set<String> hidden = new HashSet<>(), muted = new HashSet<>(), subscriptions = new HashSet<>();
    Set<Integer> always = new LinkedHashSet<>(), block = new HashSet<>();
    Map<Integer, Integer> replacements = new LinkedHashMap<>();
    Map<String, Pref> prefs = new LinkedHashMap<>();
    Map<String, Integer> colors = new HashMap<>();
    List<String> custom = new ArrayList<>();
    transient Map<String, Pack> collection;
    transient Map<String, String> broken;
    private static final Pref DEFAULT = new Pref();

    void index(Catalog c) {
        collection = new LinkedHashMap<>();
        broken = new LinkedHashMap<>();
        for (Pack original : c.all.values()) {
            Pack p = original;
            Pref f = pref(p);
            if (!f.edit.isEmpty()) {
                try {
                    p = c.custom(p.key, f.name.isEmpty() ? original.title : f.name, f.edit);
                } catch (IllegalArgumentException ex) {
                    broken.put(p.key, ex.getMessage());
                }
                p =
                        new Pack(
                                new String[] {
                                    original.key,
                                    "" + original.scope,
                                    original.category,
                                    original.activity,
                                    p.title,
                                    original.keywords,
                                    p.definition
                                },
                                p.slots,
                                p.index);
            }
            collection.put(p.key, p);
        }
        for (String k : custom) {
            Pref f = prefs.get(k);
            if (f != null) {
                try {
                    collection.put(k, c.custom(k, f.name, f.edit));
                } catch (IllegalArgumentException ex) {
                    broken.put(k, ex.getMessage());
                }
            }
        }
        for (Pack p : collection.values())
            if (subscriptions.contains(p.category) && !hidden.contains(p.key)) enabled.add(p.key);
    }

    Pack save(Catalog c, String key, String title, String data) {
        Pack p = c.custom(key, title, data);
        if ((prefs.containsKey(key) || c.all.containsKey(key))
                && (!pref(p).edit.equals(p.definition) || !pref(p).name.equals(p.title)))
            archive(p);
        Pref f = change(p);
        if (!c.all.containsKey(key)) {
            if (!custom.contains(key)) custom.add(key);
        } else f.base = c.all.get(key).definition;
        if (!p.definition.equals(f.edit)) f.resetSlots();
        f.name = p.title;
        f.edit = p.definition;
        index(c);
        return collection.get(key);
    }

    void archive(Pack p) {
        List<Pref> past = revisions.computeIfAbsent(p.key, k -> new ArrayList<>());
        past.add(0, new Pref(pref(p)));
        while (past.size() > 5) past.remove(past.size() - 1);
        while (revisions.size() > 20) revisions.remove(revisions.keySet().iterator().next());
    }

    void restore(Catalog c, Pack p, int version) {
        Pref prior = revisions.get(p.key).remove(version);
        archive(p);
        prefs.put(p.key, prior);
        index(c);
    }

    void reset(Catalog c, Pack p) {
        if (custom.remove(p.key)) {
            revisions.remove(p.key);
            enable(p, false);
            favorites.remove(p.key);
            hidden.remove(p.key);
            recent.remove(p.key);
        }
        prefs.remove(p.key);
        index(c);
    }

    Pref pref(Pack p) {
        return prefs.getOrDefault(p.key, DEFAULT);
    }

    Pref change(Pack p) {
        return prefs.computeIfAbsent(p.key, k -> new Pref());
    }

    String folder(Pack p) {
        String assigned = pref(p).folder;
        if (folders != Folders.Automatic && !assigned.isEmpty()) return assigned;
        return folders == Folders.Manual ? "Unfiled" : p.category;
    }

    Mode mode(Pack p) {
        if (pref(p).mode != null) return pref(p).mode;
        if (p.key.equals("b-barrows-iron") && mode == Mode.Banked) return Mode.Best;
        return mode;
    }

    Shape shape(Pack p) {
        Shape s = pref(p).shape == null ? shape : pref(p).shape;
        if (s != Shape.Automatic) return s;
        return p.slots.stream().anyMatch(Slot::gear) ? Shape.Combined : Shape.Categorized;
    }

    void enable(Pack p, boolean on) {
        if (on) {
            enabled.add(p.key);
            hidden.remove(p.key);
        } else {
            enabled.remove(p.key);
            pinned.remove(p.key);
            subscriptions.remove(p.category);
        }
    }

    boolean active(Pack p) {
        return enabled.contains(p.key) && !muted.contains(folder(p));
    }

    boolean visible(Pack p) {
        if (hidden.contains(p.key)) return false;
        if (enabled.contains(p.key) || favorites.contains(p.key)) return true;
        if (hideWild && p.category.equals("Wilderness")) return false;
        return p.scope <= scope.ordinal() + 1;
    }

    static <T> void toggle(Set<T> set, T key) {
        if (!set.remove(key)) set.add(key);
    }

    static void remember(List<String> list, String value, int max) {
        list.remove(value);
        list.add(0, value);
        while (list.size() > max) list.remove(list.size() - 1);
    }

    static Book read(Gson gson, String json, Catalog c) {
        Book b = json == null || json.isBlank() ? new Book() : gson.fromJson(json, Book.class);
        if (b == null) throw new IllegalArgumentException("Unreadable profile");
        b.index(c);
        return b;
    }
}
