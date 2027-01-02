package com.banktagpacks;

import static com.banktagpacks.Planner.*;

import static net.runelite.client.plugins.banktags.BankTagsPlugin.*;

import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.ui.overlay.*;

import java.awt.*;
import java.util.*;

import javax.inject.Inject;

/** Purely visual. Draw only above the exact active native layout that this profile installed. */
final class PackOverlay extends Overlay {
    static final int READY = 1, LOW = 2, MISSING = 4, UPGRADE = 8, LOCK = 16;
    private final Client client;
    private final BankTagsService tags;
    volatile Snapshot state;

    @Inject
    PackOverlay(Client client, BankTagsService tags) {
        this.client = client;
        this.tags = tags;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
    }

    static final class Snapshot {
        final String name;
        final int[] saved, flags;

        Snapshot(String name, int[] saved, int[] flags) {
            this.name = name;
            this.saved = saved.clone();
            this.flags = flags;
        }
    }

    static Snapshot snapshot(
            String name,
            int[] saved,
            int[] targets,
            Plan plan,
            Book b,
            Book.Pref f,
            Stock s,
            Catalog c) {
        if (!b.indicators || !s.open || name == null || saved == null || !name.equals(s.activeTag))
            return null;
        int[] flags = new int[saved.length];
        Map<Integer, Integer> seen = new HashMap<>();
        for (int i = 0; i < saved.length; i++) {
            int id =
                    saved[i] > 0
                            ? saved[i]
                            : targets != null && i < targets.length ? targets[i] : -1;
            if (id <= 0) continue;
            Cell cell = plan.cells.get(i);
            Entry e = cell != null && cell.entry.item == id ? cell.entry : null;
            boolean stack = Restock.stack(c, id);
            int required = stack ? 1 : seen.merge(id, 1, Integer::sum);
            long have = s.carried(id) + plan.bank(s, id);
            boolean low =
                    stack
                            ? have
                                    <= (Restock.rune(c.name(id))
                                            ? plan.runeReminder
                                            : plan.ammoReminder)
                            : e != null
                                    && Restock.perSlot(c, id)
                                    && e.owned < (long) e.target * plan.trips;
            if (have < required) {
                if (b.markMissing) flags[i] |= MISSING;
            } else if (low) {
                if (b.markLow) flags[i] |= LOW;
            } else if (b.markReady && saved[i] > 0) flags[i] |= READY;
            if (e != null && b.markLocked && f.locks.containsKey(e.slot)) flags[i] |= LOCK;
            if (b.markUpgrade && (e != null && e.upgrade > 0 || plan.wornUpgrades.containsKey(id)))
                flags[i] |= UPGRADE;
        }
        return new Snapshot(name, saved, flags);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Snapshot data = state;
        if (data == null || !data.name.equals(tags.getActiveTag())) return null;
        Layout active = tags.getActiveLayout();
        if (active == null || !Arrays.equals(data.saved, active.getLayout())) return null;
        Widget bank = client.getWidget(InterfaceID.Bankmain.ITEMS);
        if (bank == null || bank.isHidden()) return null;
        Rectangle area = bank.getBounds();
        int offset = bank.getScrollY();
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.clip(area);
            for (int i = 0; i < data.flags.length; i++) {
                if (data.flags[i] == 0) continue;
                int x =
                        area.x
                                + BANK_ITEM_START_X
                                + i % BANK_ITEMS_PER_ROW * (BANK_ITEM_WIDTH + BANK_ITEM_X_PADDING);
                int y =
                        area.y
                                + BANK_ITEM_START_Y
                                + i / BANK_ITEMS_PER_ROW * (BANK_ITEM_HEIGHT + BANK_ITEM_Y_PADDING)
                                - offset;
                if (y + 32 > area.y && y < area.y + area.height) paint(g, x, y, data.flags[i]);
            }
        } finally {
            g.dispose();
        }
        return null;
    }

    static void paint(Graphics2D g, int x, int y, int flags) {
        g.setStroke(new BasicStroke(2f));
        int a = x + 27, b = y + 23;
        if ((flags & 7) != 0) {
            g.setColor(new Color(0x14191d));
            g.fillRoundRect(a - 2, b - 2, 12, 12, 4, 4);
            if ((flags & MISSING) != 0) {
                g.setColor(new Color(0xff7777));
                g.drawLine(a + 1, b + 1, a + 6, b + 6);
                g.drawLine(a + 6, b + 1, a + 1, b + 6);
            } else if ((flags & LOW) != 0) {
                g.setColor(new Color(0xffcd59));
                g.drawLine(a + 4, b, a + 4, b + 3);
                g.drawLine(a + 4, b + 6, a + 4, b + 6);
            } else {
                g.setColor(new Color(0x76e69d));
                g.drawLine(a, b + 4, a + 3, b + 6);
                g.drawLine(a + 3, b + 6, a + 7, b);
            }
        }
        if ((flags & UPGRADE) != 0) {
            g.setColor(new Color(0x151a22));
            g.fillRoundRect(a - 2, y, 12, 12, 4, 4);
            g.setColor(new Color(0x79c5ff));
            g.drawLine(a + 4, y + 2, a + 4, y + 9);
            g.drawLine(a, y + 6, a + 4, y + 2);
            g.drawLine(a + 4, y + 2, a + 8, y + 6);
        }
        if ((flags & LOCK) != 0) {
            g.setColor(new Color(0x151a22));
            g.fillRoundRect(x, b - 2, 12, 12, 4, 4);
            g.setColor(new Color(0xf3e8cf));
            g.drawArc(x + 3, b - 1, 5, 7, 0, 180);
            g.fillRect(x + 2, b + 3, 8, 5);
        }
    }
}
