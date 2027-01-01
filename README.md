# Bank Tag Packs

Choose a RuneLite bank layout for a trip, check what you have and open it without rearranging your bank. The catalog includes **1,258 layouts** for bosses, raids, Slayer, clues, skilling, daily runs and supplies.

Bank Tag Packs opens a temporary view through RuneLite’s built-in **Bank Tags** plugin. Your existing tags and bank order stay intact. You withdraw, equip and deposit items yourself.

## Try a birdhouse run

1. Enable **Bank Tags** and **Bank Tag Packs**. Log in and open your personal bank so the plugin can check your items.
2. Open the **Bank Tag Packs** sidebar. In **Browse**, search for `birdhouse` and select **Birdhouse runs · Four house reset**.
3. Choose **Preview layout · Restock**. The **Restock** tab compares your bank and inventory with the target of four logs and 40 seeds. Close the preview to return to the pack.
4. Choose **Use once** to try the layout. Choose **Enable** to keep it in **My packs**, then **Open** to use it again.
5. Choose **Close tag**, switch tags or close the bank to leave the temporary view.

**Pin** puts an enabled pack on the **Pinned packs** menu when you right-click **New tag tab**. The bank’s **Browse packs** button opens a larger gallery. Both shortcuts can be turned off in **Settings**.

## Choose what appears

The **Browse** dropdown controls how much of the catalog you see. A new profile starts with **Extended** (507 layouts). Choose **Essential** for 142 layouts or **Complete** for all 1,258. Enabled packs and favorites remain available when you narrow the catalog. Search matches activities, methods, aliases and item names.

The selection mode controls the items **inside** a layout. Set a default under **Settings → Layout** or override it on an individual pack.

| Mode | What it shows |
| --- | --- |
| **Banked** (default) | Items with a positive quantity in your bank. Empty placeholders, fillers and items you only carry or wear stay out of the grid. |
| **Owned** | Adds inventory and worn items to the preview. The live bank still shows banked items only. |
| **Best** | Looks for one choice per slot, prioritizing items that meet the target quantity in the author’s order. For saved gear, review suggested upgrades before switching. |
| **Complete** | Includes missing items as goals. Useful for planning before you open the bank. |
| **Personal** | Uses the same ranking as Best and respects saved choices and item locks. |

Keep **Preserve empty positions** on to leave gaps as items disappear. Choose **Compact** to close gaps. To arrange a pack yourself, open the preview, drag its cells and choose **Save order**. If several alternatives share a slot, select **Best** or lock a choice first.

## Plan a combat trip

Try **Best** and **Automatic** for a single loadout. The combined layout keeps worn gear on the left and a four-by-seven inventory on the right. Each food or potion occupies one cell per item. A stack of arrows or runes occupies one cell. Spare choices and overflow appear below. In Banked mode the number of repeated icons is limited to the number in the bank. An icon is a planning aid. RuneLite still uses your selected withdrawal quantity.

- The preview and checklist use red for melee, green for ranged, blue for magic and gold for supplies. The Neitiznot faceguard always uses melee red. Shared gear like Barrows gloves follows the selected weapon. Hover for the style and target. The bank itself uses RuneLite’s usual appearance.
- A divine rune pouch takes one inventory space. Its rune stacks appear below worn gear. A regular pouch is an alternative on suitable three-rune setups. Ammunition uses the equipped slot and a second stack can use the quiver. When Ava’s replaces the quiver in a bundled two-ammo setup, the spare stack takes the place of one food or brew.
- Search for `toa solo 300`, `toa duo 500 dehydration`, `toa 8 man 350 no keris` or `toa ancients`. The 13 Tombs of Amascut presets assume a pickaxe is stored at the Path of Het. Set one up there before using the layouts. Dehydration presets carry the sun keris and omit brews. The team size and raid level are planning suggestions. Coordinate roles and invocations with your group.
- **Restock** lists consumables. **Take** accounts for items already carried and the available bank stock. **Short** is what you still lack. Check weapon and equipment charges separately using the refill hints. The plugin does not guess remaining charges from item quantities.

### Find a raid role

Choose **Complete** in the catalog dropdown for every variant. Use **Best** to see a single set of switches. Team sizes describe the group you intend to raid with. Agree on roles before banking.

| Activity | Layouts | Searches to try |
| --- | --- | --- |
| Chambers of Xeric | 11 regular, 4 scaled, 11 Challenge Mode | `cox duo`, `cox 3+12 hybrid`, `cox cm trio prep`, `cox cm 5s chins` |
| Theatre of Blood | 2 entry, 15 normal, 12 Hard Mode | `tob trio freeze`, `tob 4s mdps`, `hmt 4s south`, `hmt 5s range` |

The CoX and ToB layouts include optional anglerfish. Leave one or more in the bank when you need room for a two-handed swap or a raid item. Review [raid roles and spellbooks](RAIDS.md) and [boss loadout notes and sources](BOSSES.md) before personalizing a pack.

## Make a pack your own

- Use **Tools → Manage profiles** for separate setups on one character. **Tools → Undo last change** restores a recent edit in the current session.
- Click an item in the checklist to lock an alternative, change its quantity or mark it optional. **Tools → Global items** applies additions, exclusions and replacements across your current profile.
- Use **Select → Actions → Combine** for trips such as birdhouses and seaweed. Matching choice lists keep the higher quantity. Check the totals when both activities consume the same supplies.
- Choose **More → Duplicate** for a separate copy. Edited catalog packs keep their own version, and you can review changes when a bundled definition changes.
- **More → Share BTP1** shares the title and item definition, including alternatives and quantities. **More → Export to Bank Tags** shares the current visible grid. Paste either format or a legacy Bank Tag Layouts export into **Custom → Import**.

## What the checks cover

The plugin reads your personal bank, inventory and worn equipment. Outside the bank, counts use the last bank visit in this session. Reopen the bank to refresh them. Carried counts include runes in your carried rune pouch and ammo in your worn or carried quiver. Group storage, the seed vault and other containers are outside this check.

**Ready** counts required slots across those three sources. Gear checks cover selected skill thresholds. Verify quest unlocks, travel access, switches and Wilderness risk yourself. Rankings follow the author’s preferences. The plugin does not calculate damage. **Bank review** only offers suggestions. An item outside your packs may still be useful.

Settings and edits are saved through RuneLite’s character-specific configuration. The catalog ships with the plugin. Bank Tag Packs does not upload your bank contents. Sharing is manual. Review exported text before posting it publicly.

See [Contributing](CONTRIBUTING.md) for layout syntax, testing and community submissions. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for licensing and credits.
