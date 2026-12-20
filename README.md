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
| **Upgrades** | Your best setup for melee, ranged and magic with its average DPS, then the best upgrades per combat style and per skill. Each comes with its whole path, e.g. *Sell 500 × Rune arrow +147k · Buy 500 × Amethyst arrow −1,000 · Profit +146k*, or for an ironman *Kill Smoke devil ×512 (1/512 drop) ≈ 7.4 h*. |
| **Sell** (*Clear out* for ironmen) | Gear made redundant by better gear you own, why, and how to get rid of it (GE, alch, shop, group storage, drop). **Keep** takes an item off the list for good. |
| **Unlocks** | Upgrades bought with points or earned in minigames, and untradeable ones, with what they need. |
| **Gear** | Everything you own, by slot, with its place on the progression (*Melee (slash) · Weapon · Mid 19/25*). |

While your bank is open, gear shows a small tier letter (**E**arly, **M**id, **L**ate, end game **X**) and a red
corner on items you could get rid of.

### Settings

- **Account mode:** detected from the game; pick one to plan as another mode.
- **Budget (main)** and **Time limit (ironman):** only list upgrades that fit.
- **Items to keep:** never suggested for sale (the Keep button adds to it).
- **Bank marks:** tier letters and sale marks, each on or off.
- **Live buy/sell prices** (off by default): uses the Wiki's live instant-buy and instant-sell prices and daily volume
  instead of RuneLite's average. This contacts prices.runescape.wiki, at most every 5 minutes and only while the panel
  is open; RuneLite asks you to confirm when you switch it on.

### How the numbers are worked out

- **DPS** uses the formulas of the OSRS Wiki DPS calculator, with your real levels, the best potion and the best prayer
  you've unlocked, averaged over six reference monsters. It matches 22 cases from the calculator's own test suite
  exactly. Special attacks, slayer helm and salve, set effects other than void, and target-specific weapons (dragon
  hunter, demonbane, …) are not modelled yet: those items count by their stats.
- **Mains** pay in coins: the cheapest of the GE, a shop, or buying the missing part and making it, minus what the
  upgrade lets you sell (after GE tax).
- **Ironmen** pay in time: expected kills for the drop × time per kill with your best gear, shops, or recipes.
- **Skilling:** tools by the best one you can use; skilling outfits by their XP bonus.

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
