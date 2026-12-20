# Gear Advisor

A RuneLite plugin that looks at the gear you own and tells you:

- **where each item sits** on the gear progression, for every combat style and for skilling;
- **what to upgrade next**, ranked for the biggest gain:
  - main accounts see the full trade chain and its cost ("sell X, sell Y, buy Z: net 4.2m");
  - ironmen see the fastest way to obtain it (drop, shop, craft, quest or minigame) and roughly how long it takes;
- **what you no longer need**: when you own two items for the same job and one is plainly better, it suggests
  selling, alching or dropping the weaker one.

The plugin only reads your items, levels and quest progress. It never clicks or automates anything. By default it
makes no network requests: prices come from RuneLite's own Wiki price feed.

## Using it

Open your bank once so the plugin can see what you own (it also reads your inventory, worn items and looting bag).
Then open the Gear Advisor panel from the sidebar.

| Tab | What it shows |
|---|---|
| **Upgrades** | **Gear for:** Combat or Skilling. **Combat:** choose bosses, monsters or both, or search for one by name (type *zul*, pick Zulrah), then a style. **All** shows your melee, ranged and magic setups with their DPS against it (the best one starred; *can't hit it* when a style can't), and the best next upgrade per style. **Melee**, **Ranged** or **Magic** shows that setup as the in-game equipment grid, with an arrow on slots that have an upgrade. Click a slot to see what you wear there, every step above it (so you can skip ahead), what each costs, whether your cash covers it, and what you can sell from that slot to pay for it (*Dismantle Neitiznot faceguard and sell the Helm of Neitiznot + Basilisk jaw +25.5m*). **Skilling:** pick a skill, then **General** or an activity (Motherlode Mine, Tempoross, Barbarian fishing, Wintertodt, …); an activity shows only the gear that matters there. Upgrades earned in game (points, minigames, untradeables) are listed after the ones you can buy. Ironmen see hours instead: *Kill Smoke devil ×512 (1/512 drop) ≈ 7.4 h*. |
| **Sell** (*Clear out* for ironmen) | Gear outdone by better gear you own, most valuable first, why, what it brings in (GE after tax; untradeables that can be dismantled are, and their parts sold; else alch) and which bank tab it's in. **Find** picks it out in your bank; **Keep** takes it off the list for good. |
| **Gear** | Everything you own as icons by slot, with a name filter. Hover for its place on the progression and its bank tab; click to find it in the bank. |

**Finding items in the bank:** press **Find** (one item, or *Find them all* / *Find these in your bank* for a list).
While the bank is open everything else is dimmed and those items get a yellow frame; a yellow bar at the top of the
panel says which tabs they're in, with **Stop**.

### Settings

- **Account mode:** detected from the game; pick one to plan as another mode.
- **Budget (main)** and **Time limit (ironman):** only list upgrades that fit. (The panel separately marks what your
  cash, counting coins and platinum tokens, and the slot's sales can't cover yet.)
- **Items to keep:** never suggested for sale (the Keep button adds to it).
- **Frame gear you could sell** (off by default): a red frame on the Sell tab's items whenever the bank is open.
- **Live buy/sell prices** (off by default): uses the Wiki's live instant-buy and instant-sell prices and daily volume
  instead of RuneLite's average. This contacts prices.runescape.wiki, at most every 5 minutes and only while the panel
  is open; RuneLite asks you to confirm when you switch it on.

### How the numbers are worked out

- **DPS** uses the formulas of the OSRS Wiki DPS calculator, with your real levels, the best potion and the best prayer
  you've unlocked, averaged over six reference monsters (or, when you filter by target, over the bosses or the
  non-boss monsters the style can hit: no melee against Zulrah). It matches 22 cases from the calculator's own test suite
  exactly. Special attacks, slayer helm and salve, set effects other than void, and target-specific weapons (dragon
  hunter, demonbane, …) are not modelled yet: those items count by their stats.
- **Mains** pay in coins: the GE price, or a shop when that's cheaper. Parts and making it only when the item itself
  can't be bought; this is a progression plan, not a crafting margin. "Best value" is gain per million gp after what
  the replaced gear sells for, plus a million, so a tiny cheap gain doesn't outrank a real upgrade.
- **Ironmen** pay in time: expected kills for the drop × time per kill with your best gear, shops, or recipes.
- **Skilling:** every tool tier above your best tool for the skill; skilling outfits by their XP bonus. Overall counts
  a tool tier as 5% and outfit XP as its percentage.

## For developers

- The plugin is at the repo root, in the layout of `runelite/example-plugin` (Plugin Hub, `build=standard`).
- `pipeline/` is a separate Kotlin tool. It reads the OSRS Wiki and writes `src/main/resources/com/gearadvisor/dataset.json`.
  It is not part of the plugin.

Needs a JDK 17 or newer to build (the plugin itself targets Java 11).

```
gradlew build                                  compile + all plugin tests
gradlew run                                    start a RuneLite developer client with Gear Advisor loaded
gradlew -p pipeline test                       pipeline tests (no network)
gradlew -p pipeline run --args="build"         refresh the dataset from the Wiki (cached 7 days; add --refresh)
```

When the repo sits inside OneDrive, build output goes to `%LOCALAPPDATA%\gear-advisor-build`, because OneDrive locks
files while it syncs them.

## Credits and licence

Code: BSD 2-Clause (see LICENSE). Item data comes from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki)
under CC BY-NC-SA 3.0. The pipeline throttles and caches its Wiki requests, and its User-Agent carries no personal
details.
