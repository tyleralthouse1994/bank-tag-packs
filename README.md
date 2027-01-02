# Bank Tag Packs

Add one of **1,260 layouts** to RuneLite’s built-in Bank Tags. A saved tab stays on the left of the bank when you close the sidebar or switch off Bank Tag Packs. You withdraw, equip and deposit the items yourself.

## Add a pack in 1.6.0

1. Turn on **Bank Tags** and **Use tag tabs** in RuneLite. Open your personal bank.
2. In **Bank Tag Packs → Browse**, open **God Wars Dungeon → Nex** and click **Add** on **Crossbow mass**. Searching for **Nex** also works.
3. The crossbow icon appears at the current scroll position on the left of your bank. Bank Tags opens its saved layout with equipment on the left and four inventory columns on the right. Click the icon on future visits.

Away from your bank, **Add** queues a pack for the next visit with that character and pack profile. **My packs → Cancel queued tab** cancels it. If no items match in Banked mode, no empty tab is created. **View tab** reuses the saved tab and respects later manual edits. If the name is already in use, the new tag gets a distinct name.

The tab is a snapshot of the choices and visible cells at the time you add it. The default Banked selection uses positive bank quantities. Every repeated cell for an item points at the same bank stack. The stack count on each icon is your total bank stock. RuneLite manages placeholders and dragging after creation. Pack edits, library removal and undo leave your bank tabs alone.

## Pick a Barrows setup

Search **Barrows** with your bank open. **Entry Ironman · Wind Bolt** chooses from listed gear you have, including alternatives for armour, food and a melee switch. **Max main · Shadow** is a fixed high-end target. Check your spell requirements and weapon charges before leaving. **For you** highlights matches from your bank and recent visits. Set your account type in RuneLite Configuration to tailor recommendations.

## Smart bank sync

Under **RuneLite Configuration → Bank Tag Packs → Bank integration**, **Bank tab sync** defaults to **Notify**. It flags available changes for review. **Manual** leaves updates to you. **FillEmpty** can add the originally planned item to an empty required position when it becomes available. It skips manually edited tabs and leaves filled positions, upgrades and removals for review. Remove a saved tab in Bank Tags when you no longer want it.

**Bank indicators** mark low supplies in amber, missing items in red, upgrades in blue and locked choices with a padlock on the active saved layout. Green availability checks are optional. Each indicator can be switched off. Use **Tools → Supply preferences** to adjust food, doses, travel and reserves.

## Changes to saved tabs

Open **My packs → Review tab changes** to compare the last layout written by this build with the layout your pack would produce now. The proposed grid and cell list include quantities that changed as you used or replenished supplies. Check the cleared cells before applying. **Keep tab** leaves the tab alone. **Update bank tab** requires an open bank and rechecks both the original saved positions and exact tag memberships. If manual changes are detected, keep your bank edits or create a copy. Tabs from earlier builds lack a reference layout and are protected from updates. Renaming the tab in Bank Tags breaks its link to the pack.

## Find a setup and make it yours

- Search for an activity like **Nex**. With a known bank, **Best match** moves a suitable variant to the top. It uses the share of required rows covered, missing requirements and known value. It does not estimate damage or decide which boss you should fight.
- **Filters** includes Almost ready (one to three requirements missing and at least one met), Owned items, Boss guides, Tab changes, weapon styles, keyword tiers and account checks. **Free items owned** checks membership flags on required items in a ready plan. It does not certify the activity is accessible on free worlds. **Levels and account** uses the configured equipment checks. Pricing requires a known positive value for every required item.
- Mapped quests cover Vorkath, the four Desert Treasure II bosses, Tombs of Amascut, The Gauntlet and Zalcano. The quest filters use completion status at bank opening. Some encounters are accessible during a quest. Verify your exact unlocks and levels in game.
- **Gear idea** shows a wiki reference and a comparison for each of 57 bosses. A compatible unlocked armour slot can be tested in a new Custom pack. Weapon choices, ammo, high-risk gear, set effects and special requirements need individual review. The base layouts remain intact.
- **Tools → Supply preferences** ranks food, prayer supplies, rune pouches, travel and combat boosts when the choices are listed together. The planner still uses availability and quantity. Locked choices take priority. **Global items** handles exact replacements.
- **Bank review → Untagged** checks exact and variation tags. **Find layouts** searches for that item. **Outside my packs** is a separate check against selections in this profile.
- **Version history** stores up to five prior edits per pack for up to 20 packs in your profile. Restoring a version affects the pack. A bank tab update requires separate approval. Session Undo remains available.
- **Ctrl+F** focuses the visible search box. **Escape** returns to the previous panel or clears a search. The plugin remembers expanded activity groups and recent searches.

## Settings and the sidebar

Use **RuneLite Configuration → Bank Tag Packs** for Library, Layout, Restock and Bank integration. Native defaults follow the RuneLite profile. The first existing Main book opened on migration supplies its prior settings. Per-pack overrides, edits and lists stay with the character and pack profile. The default **Bank shortcut** opens the sidebar from the bank.

**Bank review** stays in the sidebar. Filter by item name or suggestion type. **Back** restores the previous page. Open a pack to see its grid and expand **Restock** for quantities. **My packs** also contains earlier saved layouts and bulk library selections. Adding a pack to the bank saves it to My packs. Saving a whole category to My packs does not create dozens of bank tabs.

The first three favorites and recent packs appear above the categories. Use **More → Save to Favorites** or **More → Pin shortcut** for optional library shortcuts. Set **Library → Recent packs** to zero to hide recent packs. The gallery opens inside My packs and Favorites.

## Plan a trip

Open a pack and choose **Compare** to put two setups side by side. Other variants for the same activity appear first. To compare a shortlist, use **Select → Actions → Compare**. The first selected pack stays on the left. Use the search field to narrow the dropdown. Choose another pack and switch off **Show only differences** to see shared items. Comparison uses the bank snapshot at opening and leaves your preferences alone.

### Supplies for multiple trips

1. Open a layout and choose **Plan 1 trip**. On a farming route, select the patch count instead. Set the number of trips you want to prepare, then save.
2. **Restock** shows the amount for one trip, the amount to take now, and the total to plan for. **Short** covers the entire plan. The bank layout always shows one outing. Changing the multiplier never adds extra food icons to your inventory.
3. **Trips left** divides available supplies by the required amount for one trip and shows the first bottleneck. For example, 38 manta rays cover two 19-food trips. With only one required antifire left, the estimate falls to one trip. The estimate excludes optional items, runes, ammunition and charges. Check gear and unlocks separately.

**Herb runs → All patches** starts with ten seeds. Set the patch count to your route. Suggested counts are editable on supported seed and sapling runs. The count scales the template's planting materials and per-patch protection payments. Explicit edits to the pack's quantities take priority. For mixed routes, the same patch count applies to every required crop. Adjust individual quantities or split the route if your stops differ.

### Runes and ammunition

The plugin shows rune and ammo names without numeric stock or withdrawal targets. Set the two low-stock reminders under **RuneLite Configuration → Bank Tag Packs → Restock**. The defaults are 100 for runes and 50 for ammunition. Use zero for empty stacks only. Stock includes the bank, inventory, equipment, carried rune pouch and equipped or carried quiver. RuneLite’s own bank item counts remain unchanged.

- **Restock** means your total supply is at or below the reminder threshold.
- **Top up** means your carried supply is low and you have more in the bank.
- **Banked**, **Carried** and **Out of stock** show where things stand. Open your bank to refresh an older snapshot.

The checklist, preview, comparison and Restock list follow the same rule. A required stack counts as present when you own it. Low-stock reminders remain visible separately. Old stack targets are preserved in saved templates when you edit unrelated items. New shares leave those targets out.

## Choose what appears

The **Browse** dropdown controls how much of the catalog you see. A new profile starts with **Extended** (509 layouts). Choose **Essential** for 144 layouts or **Complete** for all 1,260. Saved packs and favorites remain available when you narrow the catalog. Search matches activities, methods, aliases and item names.

The selection mode controls the items **inside** a layout. Set a default under **RuneLite Configuration → Bank Tag Packs → Layout** or override it on an individual pack.

| Mode | What it shows |
| --- | --- |
| **Banked** (default) | Items with a positive quantity in your bank. Empty placeholders, fillers and items you only carry or wear stay out of the grid. |
| **Owned** | Includes inventory and worn items. Bank Tags can show placeholders for items outside the bank. |
| **Best** | Looks for one choice per slot, prioritizing items that meet the target quantity in the author’s order. For saved gear, review suggested upgrades before switching. |
| **Complete** | Includes missing items as goals. Useful for planning before you open the bank. |
| **Personal** | Uses the same ranking as Best and respects saved choices and item locks. |

Keep **Keep empty positions** on to leave gaps as items disappear. Choose **Compact** to close gaps. To arrange a pack yourself, drag cells on the inline grid before adding the pack. The order saves as **Custom**. If several alternatives share a slot, select **Best** or lock a choice first.

## Plan a combat trip

Try **Best** and **Automatic** for a single loadout. The combined layout keeps worn gear on the left and a four-by-seven inventory on the right. Each food or potion occupies one cell per item. A stack of arrows or runes occupies one cell. Spare choices and overflow appear below. In Banked mode the number of repeated icons is limited to the number in the bank. An icon is a planning aid. RuneLite still uses your selected withdrawal quantity.

- The preview and checklist use red for melee, green for ranged, blue for magic and gold for supplies. The Neitiznot faceguard always uses melee red. Shared gear like Barrows gloves follows the selected weapon. Hover for the style and target. Bank indicators are configured separately.
- A divine rune pouch takes one inventory space. Its rune stacks appear below worn gear. A regular pouch is an alternative on suitable three-rune setups. Ammunition uses the equipped slot and a second stack can use the quiver. When Ava’s replaces the quiver in a full two-ammo setup, the spare stack takes the place of one food or brew. Copied layouts follow the same rule. If your edited layout already has room, the food target stays as written.
- Search for `toa solo 300`, `toa duo 500 dehydration`, `toa 8 man 350 no keris` or `toa ancients`. The 13 Tombs of Amascut presets assume a pickaxe is stored at the Path of Het. Set one up there before using the layouts. Dehydration presets carry the sun keris and omit brews. The team size and raid level are planning suggestions. Coordinate roles and invocations with your group.
- **Restock** lists consumables. **Take** accounts for items already carried and the available bank stock. **Short** is what you still lack for the planned trips. Check weapon and equipment charges separately using the refill hints. The plugin does not guess remaining charges from item quantities.

### Find a raid role

Choose **Complete** in the catalog dropdown for every variant. Use **Best** to see a single set of switches. Team sizes describe the group you intend to raid with. Agree on roles before banking.

| Activity | Layouts | Searches to try |
| --- | --- | --- |
| Chambers of Xeric | 11 regular, 4 scaled, 11 Challenge Mode | `cox duo`, `cox 3+12 hybrid`, `cox cm trio prep`, `cox cm 5s chins` |
| Theatre of Blood | 2 entry, 15 normal, 12 Hard Mode | `tob trio freeze`, `tob 4s mdps`, `hmt 4s south`, `hmt 5s range` |

The CoX and ToB layouts include optional anglerfish. Leave one or more in the bank when you need room for a two-handed swap or a raid item. Review [raid roles and spellbooks](RAIDS.md) and [boss loadout notes and sources](BOSSES.md) before personalizing a pack.

## Make a pack your own

- Use **Tools → Manage profiles** for separate setups on one character. **Tools → Undo last change** restores a recent edit in the current session.
- Click an item in the checklist to lock an alternative, change its quantity or mark it optional. For runes and ammunition, use the reminder settings. **Tools → Global items** applies additions, exclusions and replacements across your current profile.
- Use **Select → Actions → Combine** for trips such as birdhouses and seaweed. Matching choice lists keep the higher quantity. Check the totals when both activities consume the same supplies.
- Choose **More → Duplicate** for a separate copy. Edited catalog packs keep their own version, and you can review changes when a bundled definition changes.
- **More → Share BTP1** shares the title and item definition, including alternatives and non-stack supply quantities. **More → Export to Bank Tags** shares the current visible grid. Paste either format or a legacy Bank Tag Layouts export into **Custom → Import**.

## What the checks cover

The plugin reads your personal bank, inventory and worn equipment. Outside the bank, counts use the last bank visit in this session. Reopen the bank to refresh them. Carried counts include runes in your carried rune pouch and ammo in your worn or carried quiver. Group storage, the seed vault and other containers are outside this check.

**Ready** counts required slots across those sources. An overflowing combat inventory is excluded from the Ready filter even if every item is owned. The plugin checks listed skill and account requirements for worn equipment, switches and special weapons. **Owned gear upgrades** compares your worn gear to higher-ranked usable items in your bank. Saved alternatives in Best and Personal mode can be reviewed before changing your choices. Verify quest unlocks, travel access, gear interactions and Wilderness risk yourself. Rankings follow the author’s preferences. The plugin does not calculate damage. **Bank review** only offers suggestions. An item outside your packs may still be useful.

The catalog ships with the plugin. Bank Tag Packs does not upload your bank contents. Sharing is manual. Review exported text before posting it publicly.

See [Contributing](CONTRIBUTING.md) for layout syntax, testing and community submissions. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for licensing and credits.
