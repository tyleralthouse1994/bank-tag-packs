# Contributing to Bank Tag Packs

## Suggest a layout or correction

Open a [GitHub issue](https://github.com/tyleralthouse1994/bank-tag-packs/issues) with the activity, method, intended player and the change you recommend. For corrections, include the existing layout name and a link supporting the change.

For a new layout, try it in **Custom → New layout** first. Use **More → Share BTP1** to include the title and item definition in your issue. Check the text before posting. Keep character names, private notes, account files and bank screenshots out of submissions.

Explain which items are essential, which can be substituted and whether quantities cover one trip, one patch or one recipe. Submit original arrangements that you have permission to share. Community packs are reviewed and bundled with a release.

## Add a catalog row

For a pull request, add one UTF-8 line to [community.tsv](src/main/resources/com/banktagpacks/community.tsv). Use seven tab-separated fields with no header. This file uses the catalog format, which includes more information than a BTP1 export.

| Field | Convention |
| --- | --- |
| Key | A unique, stable ID such as `c-birdhouse-maple`. Use lowercase letters, digits, underscores or hyphens. Preserve existing keys so saved preferences stay connected. |
| Scope | `1` Essential, `2` Extended or `3` Complete. Each broader scope includes the previous ones. |
| Category | Reuse a category such as `Hunter` or `Raids` where possible. |
| Activity | Use the same activity name for related variants. |
| Title | A distinct method, role or route, up to 76 characters. |
| Keywords | Comma-separated search terms, aliases or abbreviations. |
| Definition | One or more sections on a single line. |

A definition for a four-house reset with maple logs might look like this.

```text
Tools=Hammer;Chisel;?Clockwork/Materials=4*Maple logs;40*Barley seed|Potato seed/Travel=Digsite pendant (5)|Digsite pendant (4)
```

- Separate sections with `/` in the file. Use one section per line in the sidebar editor.
- Write `Section=item;item` and list alternatives in priority order with `|`. The first item in the first slot supplies the default icon.
- Prefix a slot with a positive quantity such as `4*`. Put `?` first for an optional slot, as in `?2*Shark`. A quantity applies to whichever alternative is chosen.
- Use `Gear` for equipment. Use `Store` or `Loot` for organizer lists whose items should never count as required. Give each item a separate slot when players should see all of them together.
- Put the pouch in the kit and its contents in a separate section, for example `Kit=Divine rune pouch|Rune pouch/Pouch=100*Cosmic rune;100*Blood rune;500*Fire rune`. Omit the regular pouch alternative for four rune types. A loose stack outside an explicit Pouch section takes a bag cell.
- Model repeated food and potions with one quantity. Test the combined grid with the first and last alternatives and check for overflow. In [restock.tsv](src/main/resources/com/banktagpacks/restock.tsv), classify unstackable food and potions as `Ration`, other expendables as `Supply` and owned chargeable items as `Check` with a refill hint. Keep reusable gear out of the consumables table.
- Look up names in [items.tsv](src/main/resources/com/banktagpacks/items.tsv). Keep dose and charge suffixes. Avoid markup and control characters.
- Limits are 48 characters per section name, 24,000 characters per definition, 700 slots, 160 choices per slot and 800 grid cells. Check that the full layout fits with all alternatives visible.

If an equipment requirement needs correction, update [requirements.tsv](src/main/resources/com/banktagpacks/requirements.tsv). Each row pairs an item name with a tab and a comma-separated list such as `Ranged=80,Agility=70`. Use the skill names shown in RuneLite and cite a source for the levels in your pull request.

For every new item in a combat pack’s Gear, Switches or Special section, check [combat-styles.tsv](src/main/resources/com/banktagpacks/combat-styles.tsv). Each row has a style, a role (`Weapon` or `Item`) and an exact item name, separated by tabs. Use `Shared` for a piece that follows the starting weapon or the most recent switch weapon in its section. Put a switch weapon before the shared items that go with it. Keep dedicated gear in its own color even if another style starts the fight.

## Test a change

Use a JDK supported by the included Gradle wrapper, such as JDK 17. Java source targets release 11. The first build needs access to the Gradle distribution and dependencies.

| Task | macOS or Linux | Windows PowerShell |
| --- | --- | --- |
| Run tests | `./gradlew test` | `.\gradlew.bat test` |
| Build and test | `./gradlew clean build` | `.\gradlew.bat clean build` |
| Launch a development client | `./gradlew run` | `.\gradlew.bat run` |

The tests cover catalog parsing, layout planning, profile edits, imports and Swing navigation. They run without a game login. For a manual check, search for the pack by alias, compare **Complete** with **Banked**, inspect **Restock** and check **Best** with a lower-ranked alternative. If you test in game, use a separate test profile. Verify that Add preserves unrelated tabs, that the new icon survives a bank close and reopen, and that dragging in Bank Tags persists after disabling Bank Tag Packs. Include the checks you ran and any remaining uncertainty in the pull request.
