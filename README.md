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

> Status: early development (phase 3 of [docs/PLAN.md](docs/PLAN.md)). Today it tags the gear you own with its
> progression tier, lists items made redundant by better ones you own, shows your best setup and DPS per combat style,
> and ranks upgrades per style and skill with their full path and cost. The proper interface (tabs, bank overlay,
> keep-list) comes next.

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
