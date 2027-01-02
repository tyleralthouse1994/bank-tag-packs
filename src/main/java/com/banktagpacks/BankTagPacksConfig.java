package com.banktagpacks;

import com.banktagpacks.Book.*;

import net.runelite.client.config.*;

@ConfigGroup(BankTagPacksConfig.GROUP)
public interface BankTagPacksConfig extends Config {
    String GROUP = "banktagpacks";

    @ConfigSection(name = "Library", description = "Browse and bank shortcuts", position = 0)
    String LIBRARY = "library";

    @ConfigSection(name = "Layout", description = "Defaults for new bank layouts", position = 1)
    String LAYOUT = "layout";

    @ConfigSection(name = "Restock", description = "Supply targets and reminders", position = 2)
    String RESTOCK = "restock";

    @ConfigItem(
            keyName = "scope",
            name = "Catalog",
            description = "Choose how many layouts to show.",
            section = LIBRARY,
            position = 0)
    default Scope scope() {
        return Scope.Extended;
    }

    @ConfigItem(
            keyName = "palette",
            name = "Theme",
            description = "Set the library colors and spacing.",
            section = LIBRARY,
            position = 1)
    default Palette palette() {
        return Palette.Hybrid;
    }

    @ConfigItem(
            keyName = "account",
            name = "Account",
            description = "Choose the account preference used by gear checks.",
            section = LIBRARY,
            position = 2)
    default Account account() {
        return Account.Main;
    }

    @ConfigItem(
            keyName = "folders",
            name = "Folders",
            description = "Choose automatic, manual or mixed folders.",
            section = LIBRARY,
            position = 3)
    default Folders folders() {
        return Folders.Hybrid;
    }

    @ConfigItem(
            keyName = "gallery",
            name = "Gallery",
            description = "Choose the density of the optional gallery.",
            section = LIBRARY,
            position = 4)
    default Gallery gallery() {
        return Gallery.Classic;
    }

    @Range(min = 0, max = 15)
    @ConfigItem(
            keyName = "recentCount",
            name = "Recent packs",
            description = "Remember this many recent packs. Zero hides them.",
            section = LIBRARY,
            position = 5)
    default int recentCount() {
        return 5;
    }

    @Range(min = 16, max = 32)
    @ConfigItem(
            keyName = "iconSize",
            name = "Icon size",
            description = "Size of the item icons in Browse.",
            section = LIBRARY,
            position = 6)
    default int iconSize() {
        return 24;
    }

    @ConfigItem(
            keyName = "hideWild",
            name = "Hide Wilderness packs",
            description = "Hide unsaved Wilderness layouts in Browse.",
            section = LIBRARY,
            position = 7)
    default boolean hideWild() {
        return false;
    }

    @ConfigItem(
            keyName = "showReady",
            name = "Readiness counters",
            description = "Show the number of requirements met.",
            section = LIBRARY,
            position = 8)
    default boolean showReady() {
        return true;
    }

    @ConfigItem(
            keyName = "expanded",
            name = "Bank shortcut",
            description = "Show Browse packs at the top of your bank.",
            section = LIBRARY,
            position = 9)
    default boolean expanded() {
        return true;
    }

    @ConfigItem(
            keyName = "pins",
            name = "Pinned packs",
            description = "List previously pinned packs on the tag menu.",
            section = LIBRARY,
            position = 10)
    default boolean pins() {
        return true;
    }

    @ConfigItem(
            keyName = "mode",
            name = "Default selection",
            description =
                    "Banked uses items in the bank. Best picks one choice per slot. Complete also"
                            + " shows targets.",
            section = LAYOUT,
            position = 11)
    default Mode mode() {
        return Mode.Banked;
    }

    @ConfigItem(
            keyName = "shape",
            name = "Positioning",
            description =
                    "Automatic places equipment on the left and inventory on the right for gear"
                            + " packs.",
            section = LAYOUT,
            position = 12)
    default Shape shape() {
        return Shape.Automatic;
    }

    @ConfigItem(
            keyName = "fixed",
            name = "Keep empty positions",
            description = "Reserve cells for missing items when planning a layout.",
            section = LAYOUT,
            position = 13)
    default boolean fixed() {
        return true;
    }

    @ConfigItem(
            keyName = "lowCharges",
            name = "Low charges first",
            description = "Use items with fewer charges first.",
            section = LAYOUT,
            position = 14)
    default boolean lowCharges() {
        return true;
    }

    @ConfigItem(
            keyName = "levelCheck",
            name = "Check gear levels",
            description = "Check listed level requirements against your skills.",
            section = LAYOUT,
            position = 15)
    default boolean levelCheck() {
        return true;
    }

    @ConfigItem(
            keyName = "notifications",
            name = "Upgrade notices",
            description = "Show suggested gear upgrades when you visit the bank.",
            section = LAYOUT,
            position = 16)
    default boolean notifications() {
        return true;
    }

    @ConfigItem(
            keyName = "showTargets",
            name = "Supply targets",
            description = "Show quantities beside non-stack checklist items.",
            section = RESTOCK,
            position = 17)
    default boolean showTargets() {
        return true;
    }

    @Range(min = 0, max = 999999999)
    @ConfigItem(
            keyName = "runeReminder",
            name = "Runes",
            description = "Remind me at or below this amount. Zero means empty stacks only.",
            section = RESTOCK,
            position = 18)
    default int runeReminder() {
        return 100;
    }

    @Range(min = 0, max = 999999999)
    @ConfigItem(
            keyName = "ammoReminder",
            name = "Ammunition",
            description = "Remind me at or below this amount. Zero means empty stacks only.",
            section = RESTOCK,
            position = 19)
    default int ammoReminder() {
        return 50;
    }

    @ConfigSection(
            name = "Bank integration",
            description = "Tab updates and bank indicators",
            position = 3)
    String BANK = "bank";

    @ConfigItem(
            keyName = "sync",
            name = "Bank tab sync",
            description =
                    "Manual updates, notifications only, or fill available empty cells in saved"
                        + " layouts.",
            section = BANK,
            position = 20)
    default Sync sync() {
        return Sync.Notify;
    }

    @ConfigItem(
            keyName = "personalized",
            name = "For you",
            description = "Show a personal shortlist from the current bank and recent visits.",
            section = BANK,
            position = 21)
    default boolean personalized() {
        return true;
    }

    @ConfigItem(
            keyName = "indicators",
            name = "Bank indicators",
            description = "Show small symbols on the active saved pack in Bank Tags.",
            section = BANK,
            position = 22)
    default boolean indicators() {
        return true;
    }

    @ConfigItem(
            keyName = "markReady",
            name = "Available",
            description = "A green tick marks items on hand.",
            section = BANK,
            position = 23)
    default boolean markReady() {
        return false;
    }

    @ConfigItem(
            keyName = "markLow",
            name = "Low supplies",
            description = "Amber marks low quantities and protected reserves.",
            section = BANK,
            position = 24)
    default boolean markLow() {
        return true;
    }

    @ConfigItem(
            keyName = "markMissing",
            name = "Missing",
            description = "Red crosses mark absent items in saved positions.",
            section = BANK,
            position = 25)
    default boolean markMissing() {
        return true;
    }

    @ConfigItem(
            keyName = "markUpgrade",
            name = "Upgrade",
            description = "A blue arrow marks a higher-ranked owned alternative.",
            section = BANK,
            position = 26)
    default boolean markUpgrade() {
        return true;
    }

    @ConfigItem(
            keyName = "markLocked",
            name = "Locked",
            description = "A padlock marks choices locked in this pack.",
            section = BANK,
            position = 27)
    default boolean markLocked() {
        return true;
    }
}
