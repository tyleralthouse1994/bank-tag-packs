package com.banktagpacks;

import com.banktagpacks.Planner.Entry;
import com.banktagpacks.Planner.Plan;

import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import javax.swing.*;

/** Visual hints for the preview only. These never change item or equipment eligibility. */
enum GridStyle {
    Melee(
            0x492f31,
            0xf68d83,
            "fang|lance|whip|defender|dragonfire shield|blood"
                + " fury|torture|rancour|berserker|ultor|torva|bandos|tassets|fighter torso|dragon"
                + " boots|primordial|fire"
                + " cape|infernal|claws|sword|dagger|partisan|hasta|scythe|ferocious|mace|halberd|melee"
                + " helm|bludgeon|maul|voidwaker|mixed hide|inquisitor"),
    Ranged(
            0x203f34,
            0x82d4a9,
            "bow|blowpipe|atlatl|chinchompa|knife|dart|javelin|"
                + " arrow|bolts|quiver|ava's|armadyl|masori|crystal"
                + " (body|helm|legs)|d'hide|karil|eclipse|anguish|archer|venator|vambraces|dragonfire"
                + " ward|pegasian|ranger|snakeskin|buckler|ranged|coif"),
    Magic(
            0x283952,
            0x96c1ff,
            "shadow|staff|sceptre|wand|trident|occult|virtus|ancestral|ahrim|imbued .*"
                    + " cape|wizard|robe|mage|magic|ayak|mystic|tome of|tormented|blue moon|eternal"
                    + " boots|confliction|magus|elidinis|kodai|ancient (book|wyvern)"),
    Supplies(0x433b29, 0xf3c670, "");
    final Color tile, edge;
    final Pattern names;

    GridStyle(int tile, int edge, String pattern) {
        this.tile = new Color(tile);
        this.edge = new Color(edge);
        names = Pattern.compile(pattern);
    }

    /** A shared piece follows its loadout's weapon. Dedicated switches keep their own color. */
    static final class Rule {
        final GridStyle style;
        final boolean weapon;

        Rule(String category, boolean weapon) {
            style = category.equals("Shared") ? null : valueOf(category);
            this.weapon = weapon;
        }
    }

    private static Rule rule(Catalog c, Entry e) {
        return c.combatStyles.getOrDefault(e.item, c.combatStyles.get(e.base));
    }

    // Work from primary choices, even in Complete mode. Another available weapon
    // must never change the color of the selected setup's gloves or jewellery.
    static Map<Entry, GridStyle> classify(Catalog c, Plan plan) {
        Map<Entry, GridStyle> colors = new IdentityHashMap<>();
        GridStyle starter = null;
        for (Entry e : plan.rows) {
            if (!e.primary || !e.section.equalsIgnoreCase("Gear")) continue;
            Rule role = rule(c, e);
            if (role == null || role.style == null || role.style == Supplies) continue;
            if (starter == null || role.weapon) starter = role.style;
            if (role.weapon) break;
        }
        if (starter == null) starter = Melee;
        GridStyle current = starter;
        String last = "";
        for (Entry e : plan.rows) {
            if (!e.section.equals(last)) current = starter;
            last = e.section;
            boolean worn = last.equalsIgnoreCase("Gear");
            boolean swap = last.equalsIgnoreCase("Switches") || last.equalsIgnoreCase("Special");
            Rule role = rule(c, e);
            if (role != null
                    && (worn
                            || swap
                            || last.equalsIgnoreCase("Kit")
                            || last.equalsIgnoreCase("Essentials")
                            || last.equalsIgnoreCase("Supplies"))) {
                if (swap && e.primary && role.weapon) current = role.style;
                colors.put(e, role.style == null ? current : role.style);
            } else {
                GridStyle guess = hint(c, e);
                if (guess != null) colors.put(e, guess);
            }
        }
        return colors;
    }

    // Fallback for custom items outside the bundled gear list.
    private static GridStyle hint(Catalog c, Entry e) {
        String name = c.name(e.item).toLowerCase(Locale.ROOT);
        if (name.endsWith(" rune") || name.contains("rune pouch")) return Magic;
        if (Restock.perSlot(c, e.item) || e.section.equalsIgnoreCase("Supplies")) return Supplies;
        if (name.contains("armadyl godsword")) return Melee;
        if (name.contains("bow") || name.contains(" arrow") || name.contains(" bolts"))
            return Ranged;
        if (!e.section.equalsIgnoreCase("Gear")
                && !e.section.equalsIgnoreCase("Switches")
                && !e.section.equalsIgnoreCase("Special")) return null;
        if (Magic.names.matcher(name).find()) return Magic;
        if (Ranged.names.matcher(name).find()) return Ranged;
        if (Melee.names.matcher(name).find()) return Melee;
        return null;
    }

    static JPanel legend() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 2));
        row.setOpaque(false);
        for (GridStyle style : values()) {
            JLabel label = new JLabel("■ " + style);
            label.setFont(LibraryPanel.font(12, false));
            label.setForeground(style.edge);
            row.add(label);
        }
        return row;
    }

    static Icon large(Icon original) {
        return new Icon() {
            public int getIconWidth() {
                return 45;
            }

            public int getIconHeight() {
                return 40;
            }

            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                if (original.getIconWidth() <= 0 || original.getIconHeight() <= 0) return;
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.translate(x, y);
                    g.setRenderingHint(
                            RenderingHints.KEY_INTERPOLATION,
                            RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g.scale(45.0 / original.getIconWidth(), 40.0 / original.getIconHeight());
                    original.paintIcon(component, g, 0, 0);
                } finally {
                    g.dispose();
                }
            }
        };
    }
}
