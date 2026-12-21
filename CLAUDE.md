# CLAUDE.md: read this first

**Gear Advisor** is a RuneLite plugin headed for the **Plugin Hub** (community release). It recognises the gear you
own, tags its progression tier, suggests upgrade paths (GE cost for main accounts, effort for ironmen) and flags
redundant items. Design, data sources and roadmap: [docs/PLAN.md](docs/PLAN.md).
Inspiration: `../OSRS Market Helper` (Titan); this project shares no code with it.

## Rules for every change

1. **Test before you ship.** `gradlew build` and `gradlew -p pipeline test` must be green before any commit or push.
   New engine behaviour needs a JUnit test with a fixture; new pipeline parsing needs a Kotlin test on recorded rows.
   Commit and push only when the user asks. Branch: `main`. Stage files by name.
2. **Update CHANGELOG.md** for functional changes; update docs/PLAN.md when a decision or phase changes.
3. **Footprint is a feature.** Respect the budgets in docs/PLAN.md section 7: no extra runtime jars in the plugin,
   no polling, no work on the client thread beyond copying item ids, compact data structures, lazy loading.
4. **Plugin Hub rules.** Plugin code is Java 11 only, with no new dependencies. Inject `OkHttpClient` and `Gson`.
   No reflection, file writes, `Thread.sleep`, `System.getenv` or `Runtime`. Third-party network use needs a
   warning on its setting. `HubRulesTest` scans for these. No automation: never add clicking, typing, chat
   insertion or menu invoking. Keep `build=standard`: the plugin build must need no custom steps.
5. **Be gentle with the Wiki.** All Wiki access goes through `WikiClient` (throttled, cached). Tests never hit the
   network. The User-Agent carries no personal or contact details; never send the user's identity anywhere.
6. **The dataset is a contract.** `pipeline/.../Dataset.kt` and `plugin/.../data/Dataset.java` change together, and
   `DATASET_VERSION`/`Dataset.VERSION` are bumped when fields change meaning.
7. **No clutter.** Scratch output goes to `build/` (ignored) or the session scratchpad; delete test leftovers. Build
   output lives in `%LOCALAPPDATA%\gear-advisor-build` (OneDrive locks files in the repo folder). Build `clientJar`
   only when the user wants to launch (it is large).
8. **Processes.** Stop only processes you started. Never stop the user's RuneLite (`javaw`) or Titan.

## Product rule

Gear Advisor is a gear progression tracker, not a trading tool: upgrades read "now X → Y, costs Z, affordable or
not, sell these from the slot to pay for it". No merching or crafting-margin chains; mains buy the finished item.

## Where things are

| Change | Look in |
|---|---|
| Wiki access, throttle, cache, User-Agent | `pipeline/src/main/kotlin/gearadvisor/pipeline/WikiClient.kt` |
| Bucket queries and JSON quirks (booleans present-as-true) | `Bucket.kt` |
| Dataset fields, joins, other-mode filter (`OTHER_MODE`) | `pipeline/.../Dataset.kt` and `src/main/java/com/gearadvisor/data/Dataset.java` (+ `GearItem`, `Source`, `Ladder`, `Skills`) |
| Pipeline steps, self-checks (`check`), coverage report | `Main.kt` |
| Requirement parsing from page leads | `Requirements.kt` (`parseRequirements`, `relatedQuests`) |
| Requirements from level-up tables, base items | `LevelTables.kt` (`parseLevelTable`, `fillRequirements`) |
| Drops, shops, recipes | `Sources.kt` |
| Ladders: guides, recommended equipment, Bradley–Terry, style/slot fit | `Progression.kt` |
| Curated tables (effects, outfits, tools, metal tiers) | `pipeline/curated/*.json`, loaded and validated in `Curated.kt` |
| Item, stat and varbit events, start-up read when already logged in, placeholder skip, debounce, analysis trigger, price and prayer-unlock snapshot (client thread, ≤ every 15 min) | `src/main/java/com/gearadvisor/GearAdvisorPlugin.java` |
| Settings (account mode, budget, time limit, keep-list, bank marks, live prices + warning) | `GearAdvisorConfig.java` |
| Live price mode (prices.runescape.wiki, injected OkHttp/Gson, streamed) | `LivePrices.java` |
| Bank overlay (Find: dim the rest, frame the asked-for items; optional red frame on sell items) | `ui/BankOverlay.java`; bank tabs per item read in `GearAdvisorPlugin.read` from the `BANK_TAB_n` varbits |
| Bank open/closed (Gear tab locked while closed), scrolling the bank to a found item | `GearAdvisorPlugin.onWidgetLoaded/onWidgetClosed`, `scrollBank` (on `BANKMAIN_BUILD`, then `UPDATE_SCROLLBAR`) |
| Budget and time limits | `engine/Limits.java` |
| Owned gear grouping | `data/OwnedGear.java` |
| Purposes and "at least as good" rules (one place) | `engine/Roles.java` |
| Redundancy (tradeables only), kept-for-building, ornamented copies (`isCosmetic`), ammo classes, protect tags, tier tags, indexes, ids that need a price | `engine/Engine.java`; protect tags (`protect:dragonfire`, ...) in `pipeline/curated/effects.json` |
| Kept because it's still your best somewhere (bosses, monsters, a monster type, on task) | `Upgrades.bestSomewhere` |
| DPS formulas (melee, ranged, magic, powered staves, spellbooks and elemental weakness, void, ammo and bolt fit, target bonuses in `Dps.bonus`, weapon filter) | `engine/Dps.java`; levels, potions, prayers, unlocks, on task, weapon filter in `engine/Combat.java` |
| Best owned set per style | `engine/Loadouts.java` |
| Upgrade candidates, cost paths (GE first, shop, make only when unbuyable, drop effort), stacks, slot tracks, picks, Overall order, affordability | `engine/Upgrades.java`; one result in `Upgrade.java`, tracks in `Analysis.Track`; price snapshot in `Prices.java` |
| What selling an item brings in (GE after tax, alch; only tradeables are ever suggested) | `engine/Worth.java` (Sell tab and slot sales alike) |
| Upgrades tab filters (Combat: target, type, on task, searched monster, style, attack style; Skilling: skill, activity) | `engine/Focus.java`; activities per skill in `engine/Activity.java`; stored as hidden settings `focus*`; boxes and the monster search in `ui/GearPanel.java` |
| Monsters per content focus, bosses (Wiki category `BOSS_SEARCH`), elemental weakness, styles that can hit them, chosen boss phases | `pipeline/curated/monsters.json`, read by `Monsters.kt`; `data/Monster.java` |
| The Wiki's recommended equipment per monster (`recs`: style, label, slot → tiers; worn copies mapped to the working item) | `monsterRecs` in `Progression.kt`, ids in `Main.kt`; `data/Rec.java`; used by `Upgrades.byWiki` |
| Dismantle flag (Wiki infobox options, via search) | `WikiClient.searchTitles`, `DISMANTLE_SEARCH` in `Main.kt`; `GearItem.dismantles` |
| Account mode, levels, disposal | `engine/AccountType.java`, `PlayerState.java`, `Disposal.java` |
| Engine fixture banks (every account mode) | `src/test/java/com/gearadvisor/engine/EngineTest.java` |
| DPS hand-worked cases; the Wiki calculator's own cases; upgrade paths with made-up prices; fight-aware rules (ornaments, ammo, hybrids, types, spellbooks, bosses, Wiki recs) | `DpsTest.java`, `CalculatorCasesTest.java`, `UpgradesTest.java`, `TargetsTest.java` |
| Side panel (tabs: Upgrades, Sell, Gear) | `ui/GearPanel.java`; colours and widgets in `ui/Look.java` (Swing HTML counts a CSS px as 4/3 of a pixel: `Look.text` corrects it); equipment grid in `ui/EquipmentGrid.java` |
| Progression tree per style and slot (DPS bands, or the Wiki's tiers for a searched monster; built on demand) | `Upgrades.progression` → `engine/Progression.java`, reached through `Analysis.progression`; window in `ui/ProgressionWindow.java` |
| The bundled dataset | `src/main/resources/com/gearadvisor/dataset.json` (written by the pipeline; never edit by hand) |
| Hub manifest; Hub icon | `runelite-plugin.properties`; `icon.png` (48×72, drawn in code, no game art) |
| Release steps, in-client checklist, Hub rules self-review, data refresh routine | `docs/RELEASE.md` |
| Refresh diff (what changed) | `pipeline/.../Diff.kt` |

## Tests

```
set JAVA_HOME=%LOCALAPPDATA%\TitanTools\jdk\jdk-17.0.21.1+2
gradlew build                       # plugin: compile + tests (prints dataset load time and heap)
gradlew -p pipeline test            # pipeline tests (no network)
gradlew -p pipeline run --args=build  # refresh the dataset from the Wiki
```
