package com.banktagpacks;

import net.runelite.client.config.ConfigManager;

/** Native settings are shared by the current RuneLite profile. Pack overrides remain local. */
final class Preferences {
    private Preferences() {}

    static void load(Book b, BankTagPacksConfig cfg) {
        b.sync = cfg.sync();
        b.personalized = cfg.personalized();
        b.indicators = cfg.indicators();
        b.markReady = cfg.markReady();
        b.markLow = cfg.markLow();
        b.markMissing = cfg.markMissing();
        b.markUpgrade = cfg.markUpgrade();
        b.markLocked = cfg.markLocked();
        b.scope = cfg.scope();
        b.palette = cfg.palette();
        b.account = cfg.account();
        b.folders = cfg.folders();
        b.gallery = cfg.gallery();
        b.recentCount = cfg.recentCount();
        b.iconSize = cfg.iconSize();
        b.hideWild = cfg.hideWild();
        b.showReady = cfg.showReady();
        b.expanded = cfg.expanded();
        b.pins = cfg.pins();
        b.mode = cfg.mode();
        b.shape = cfg.shape();
        b.fixed = cfg.fixed();
        b.lowCharges = cfg.lowCharges();
        b.levelCheck = cfg.levelCheck();
        b.notifications = cfg.notifications();
        b.showTargets = cfg.showTargets();
        b.runeReminder = cfg.runeReminder();
        b.ammoReminder = cfg.ammoReminder();
        b.recentCount = Math.max(0, Math.min(15, b.recentCount));
        b.iconSize = Math.max(16, Math.min(32, b.iconSize));
        while (b.recent.size() > b.recentCount) b.recent.remove(b.recent.size() - 1);
    }

    static void migrate(ConfigManager manager, Book old, boolean existing) {
        String group = BankTagPacksConfig.GROUP;
        if (manager.getConfiguration(group, "migrated") != null) return;
        manager.setConfiguration(group, "migrated", true);
        if (!existing) return;
        Book defaults = new Book();
        if (old.scope != defaults.scope) manager.setConfiguration(group, "scope", old.scope);
        if (old.palette != defaults.palette)
            manager.setConfiguration(group, "palette", old.palette);
        if (old.account != defaults.account)
            manager.setConfiguration(group, "account", old.account);
        if (old.folders != defaults.folders)
            manager.setConfiguration(group, "folders", old.folders);
        if (old.gallery != defaults.gallery)
            manager.setConfiguration(group, "gallery", old.gallery);
        if (old.recentCount != defaults.recentCount)
            manager.setConfiguration(group, "recentCount", old.recentCount);
        if (old.iconSize != defaults.iconSize)
            manager.setConfiguration(group, "iconSize", old.iconSize);
        if (old.hideWild != defaults.hideWild)
            manager.setConfiguration(group, "hideWild", old.hideWild);
        if (old.showReady != defaults.showReady)
            manager.setConfiguration(group, "showReady", old.showReady);
        if (old.expanded != defaults.expanded)
            manager.setConfiguration(group, "expanded", old.expanded);
        if (old.pins != defaults.pins) manager.setConfiguration(group, "pins", old.pins);
        if (old.mode != defaults.mode) manager.setConfiguration(group, "mode", old.mode);
        if (old.shape != defaults.shape) manager.setConfiguration(group, "shape", old.shape);
        if (old.fixed != defaults.fixed) manager.setConfiguration(group, "fixed", old.fixed);
        if (old.lowCharges != defaults.lowCharges)
            manager.setConfiguration(group, "lowCharges", old.lowCharges);
        if (old.levelCheck != defaults.levelCheck)
            manager.setConfiguration(group, "levelCheck", old.levelCheck);
        if (old.notifications != defaults.notifications)
            manager.setConfiguration(group, "notifications", old.notifications);
        if (old.showTargets != defaults.showTargets)
            manager.setConfiguration(group, "showTargets", old.showTargets);
        if (old.runeReminder != defaults.runeReminder)
            manager.setConfiguration(group, "runeReminder", old.runeReminder);
        if (old.ammoReminder != defaults.ammoReminder)
            manager.setConfiguration(group, "ammoReminder", old.ammoReminder);
    }
}
