# Gear Advisor: implementation plan

A private RuneLite plugin that reads the gear you own and does three things:

1. **Tags** each item with where it sits on the gear progression, for every combat style and for skilling.
2. **Recommends upgrades**, with the full trade chain and its cost ("sell X, sell Y, buy Z: net 4.2m") and the
   untradeable unlocks (quests, minigames, drops). Upgrades are ranked by skill and style for the biggest gain per gp.
3. **Flags redundant gear.** When you own two items for exactly the same job and one is plainly better, it suggests
   selling the weaker one.

It takes its inspiration from OSRS Market Helper (Titan) and reuses its approach to market data. It is a separate
project with its own repo, and it shares no code with Titan.

---

## 1. Decisions

| Topic | Decision | Why |
|---|---|---|
| Plugin language | **Java 11**, with no third-party jars | RuneLite loads Java plugins and its API is Java. Gson, Guice, slf4j and Swing already ship with RuneLite, so the plugin adds only its own ~110 KB. Kotlin in the plugin would add ~1.7 MB of stdlib to RuneLite's memory and rules out the Plugin Hub. |
| Data pipeline language | **Kotlin** (JVM 17) | It is modern (null safety, data classes, kotlinx.serialization) and uses the same JDK and Gradle build as the plugin, so there is no second toolchain and no `node_modules`. It runs on demand, never inside RuneLite. |
| Build | One Gradle build with two modules, `pipeline` and `plugin` | One `gradlew` runs everything. Daemons are off and heaps are small (`gradle.properties`), so nothing is left running after a build. |
| Distribution | Private: dev client jar, like Titan Bridge | Same launch model as Titan Bridge. Not on the Plugin Hub unless you decide otherwise. |
| Wiki data | Read by the pipeline, written to `data/dataset.json` (committed) and bundled into the jar gzipped | The plugin never scrapes the Wiki. Every refresh shows up as a readable git diff. |
| Prices | RuneLite's own Wiki prices by default; optional precise high/low prices | See section 5. |
| Automation | None, ever | The plugin only reads game state. It never clicks, types or opens anything. |

---

## 2. Architecture

```
  ┌─────────────────────────── pipeline (Kotlin, on demand) ───────────────────────────┐
  │ WikiClient: throttled 1 req/1.5 s, 7-day disk cache, back-off on 429/5xx          │
  │   ├─ Bucket API: infobox_bonuses, infobox_item, recipe, storeline, dropsline,       │
  │   │              quest, recommended_equipment, infobox_monster                     │
  │   ├─ Page parses: Guide:{Melee,Ranged,Magic} Gear Progression, skill pages          │
  │   └─ curated/*.json: effects, skilling boosts, keep-rules, requirement overrides    │
  │ → join, rank, validate → data/dataset.json (+ coverage report)                     │
  └────────────────────────────────────────────────────────────────────────────────────┘
                                  │ (gzipped into the jar at build time)
  ┌─────────────────────────── plugin (Java 11, inside RuneLite) ──────────────────────┐
  │ Collect     bank / inventory / worn containers, skills, quests, diaries (events)   │
  │ Dataset     sorted arrays, binary search, streamed load (~1 MB heap)               │
  │ Engine      purpose groups → ladders → tiers → redundancy → upgrade chains → value │
  │ Prices      ItemManager (default) or Wiki /latest (optional, cached 5 min)         │
  │ UI          side panel (Gear · Upgrades · Sell · Unlocks) + bank tag overlay       │
  └────────────────────────────────────────────────────────────────────────────────────┘
```

The engine is pure Java with no game access (like `OwnedGear` today), so all of it is unit-tested with fixture banks.

---

## 3. Data: what comes from where

The OSRS Wiki moved its structured data to **Bucket** tables, which can be queried as JSON:
`api.php?action=bucket&query=bucket('<name>').select(...).where(...).limit(5000).offset(n).run()`.
A boolean is present (as `""`) when true and absent when false. Rows join on `page_name_sub`
(page + version, e.g. `Black mask#(3)`).

| Need | Source | Status |
|---|---|---|
| Item ids, names, tradeable, members, buy limit | Bucket `infobox_item` (17k rows) | ✅ in dataset v1 |
| Equipment stats, slot, attack speed and range, weapon category | Bucket `infobox_bonuses` (5.4k rows) | ✅ in dataset v1 (5,318 items) |
| Coarse progression tiers (early, mid, late, end) per slot and style | Pages `Guide:Melee Gear Progression`, `Guide:Ranged Gear Progression`, `Guide:Magic Gear Progression` (tables under Early/F2P, Mid/Members, Late, End game) | Phase 1 |
| Fine ordering within a slot, combat and skilling | Bucket `recommended_equipment`: 508 boss, minigame and skilling pages, each with **ordered** per-slot lists. Turned into pairwise "A ranked above B on N pages" votes | Phase 1 |
| How to get an item | `storeline` (shops, currency, price), `dropsline` (monster, rate), `recipe` (skills, materials, tools), `quest` (rewards, requirements) | Phase 1 |
| Equip requirements (levels, quests) | **No Bucket field holds them.** Plan: (a) parse the equipment tables on the Attack, Strength, Defence, Ranged, Magic and Prayer skill pages; (b) regex the item page lead ("requires level 70 Attack"); (c) `curated/requirements.json` overrides. The pipeline prints coverage for every item it couldn't resolve | Phase 1, **main data risk** |
| Passive effects and sets (void, slayer helm, salve, crystal, Inquisitor, Obsidian, tools that bank ore) | `curated/effects.json`, each row citing its Wiki page | Phase 1 |
| Skilling gains (tool speed, outfit XP %, resources saved, Graceful run energy) | `curated/skilling.json`, numbers taken from the Wiki and cited per row, plus `recommended_equipment` on skilling pages | Phase 1 |
| Monsters for DPS reference targets | Bucket `infobox_monster` | Phase 3 |

**Variants.** Charged and uncharged items, ornament kits, (i) versions, broken and degraded Barrows items, and
league and LMS copies have their own ids. The dataset keeps every id. The engine folds variants into one "family"
(by Wiki page) for ranking, and keeps the id for pricing.

**Wiki etiquette** (same rules as Titan): a descriptive User-Agent with no personal or contact details, one request
every 1.5 s, a 7-day cache, back-off on 429. A full refresh is roughly 30–60 requests once Phase 1 is in.

---

## 4. Engine

### 4.1 What you own and who you are

- **Items:** bank, inventory and worn items, canonicalised (unnoted, placeholders resolved, qty > 0). This is done.
- **Levels:** real skill levels, from `client.getRealSkillLevel`.
- **Quests and diaries:** quest states (RuneLite `Quest` API) and achievement diary varbits. These decide what you
  can wear and which unlocks are available.
- **Account type:** an ironman account (varbit) hides every "buy" recommendation and keeps the untradeable and drop
  paths.

### 4.2 Purpose groups ("the same job")

Every item gets one or more **purposes**. A purpose is a slot plus a role:

- **Combat roles:** melee (stab, slash or crush), ranged, magic, prayer and utility, tank (defensive). Melee weapons
  are split by attack style as well as weapon category (whip, scimitar, godsword, …). A purpose is never assigned
  from stats alone when a curated effect says otherwise (e.g. salve amulet, slayer helm).
- **Skilling roles:** per skill and tool type (pickaxe, axe, harpoon, …), outfit pieces, and utility (Graceful, weight
  reducers).
- **Special roles:** special-attack weapons, defence-reduction weapons, teleport jewellery, set pieces. Each is its
  own group, so a dragon dagger is never "beaten" by a whip.

### 4.3 Ladders and tier tags

For each purpose, the engine builds a ranked ladder:

1. The coarse tier (early, mid, late or end) from the gear progression guides.
2. Within a tier, the order from `recommended_equipment` votes.
3. Ties and unlisted items go by a stat score for that role, e.g. melee slash = slash attack + strength weighted;
   magic = magic attack + magic damage %. The weights live in one table that tests can tune.

Every owned item gets a tag such as **"Melee · Body · Mid 4/9"** or **"Mining · Pickaxe · 5/8"**. The tag shows in
the panel and as a small badge on the item in the bank.

### 4.4 Redundancy: "sell the lesser of the two"

Suggest selling item A when you own item B and **all** of these hold:

- A and B share a purpose, and A has no other purpose that B does not cover.
- B **dominates** A: B is at least as good on every stat that matters for the role and better on at least one, and
  B's equip requirements are met.
- A has no curated effect that B lacks: no set bonus, task-only bonus, teleport, charge mechanic or quest use.
- A is not kept for a reason:
  - it is needed for a STASH unit or clue step;
  - it is a pure or defence-capped option;
  - it is a component of something you are still building, e.g. a dragon defender before an avernic defender.
- A is tradeable. An untradeable A gets "redundant: you can drop it or put it in your POH" instead.

Each suggestion shows the reason ("Rune scimitar is beaten by Abyssal whip on every melee stat"), the sale proceeds
after GE tax (high alchemy value if that pays more), and a "keep" button that hides it for good.

### 4.5 Upgrade chains and cost

For each purpose where something better exists and you can use it now (or will after named requirements), the engine
builds the cheapest chain:

```
Sell  Rune scimitar           +18.5k   (GE, after 2% tax)
Sell  Dragon scimitar         +58.1k
Buy   Abyssal whip          −1.43m
                            ───────
Net cost                     1.35m    Gain: +11.8% melee DPS (slash, vs reference targets)
```

- **Proceeds:** items that become redundant once you own the target are sold at the instant-sell price, minus GE
  tax (2%, capped at 5m per item, with the Wiki's exempt list).
- **Buy cost:** the cheaper of the finished item and its parts, from the `recipe` bucket. Examples: dragon defender +
  avernic hilt, or a base item + ornament kit when the plain item is cheaper.
- **Upgrades from what you own:** when the target is built from something you already have, the chain is just the
  missing part.
- **Untradeable unlocks:** these show effort instead of gp, e.g. "Complete Recipe for Disaster → buy from the RFD
  chest (130k)", "Barbarian Assault: ~N waves for Fighter torso", "Fire cape: TzHaar Fight Cave". Their requirements
  come from the quest and storeline data.

### 4.6 Biggest bang for your buck

The score is the gain divided by the net cost, ranked per style and per skill:

- **Combat gain:** DPS change using the standard OSRS formulas (effective level, max hit, attack roll vs defence roll,
  attack speed). They run with your real levels and an assumed setup: boosting potion and prayer, set in config
  (default: super combat with Piety for melee, ranging potion with Rigour if unlocked, …). The DPS is averaged over a
  small set of reference monsters from `infobox_monster` (low, medium and high defence; configurable). Sets and
  passives are applied from `effects.json`.
- **Skilling gain:** % faster XP, % more resources, or % XP bonus, from `skilling.json`.
- **Result:** an "Upgrades" list per style and per skill, e.g. "Best 5m for Melee", "Best value for Mining". A budget
  box filters the list to what you can afford: coins plus the sale proceeds of your redundant items.

---

## 5. Prices ("re-market data")

I've read "re-market data" as **reuse the market data the Market Helper already uses**: the OSRS Wiki real-time price
API. If you meant something else, tell me.

| Mode | Source | Memory and network |
|---|---|---|
| Default | RuneLite `ItemManager` prices (Wiki-based, already in memory) | Zero extra |
| Precise (config) | `prices.runescape.wiki/api/v1/osrs/latest` (instant-buy high, instant-sell low) + `/24h` for volume. Streamed parse that keeps only dataset ids | One request only while the panel is open, at most every 5 min. ~50 KB of heap |
| Trend (later, optional) | If Titan's local market cache exists, read-only 30-day trend for an item ("price is dipping, wait"). No coupling if Titan isn't installed | Read on demand |

Buy steps use the high price and sell steps use the low price, so the net cost is what you'd actually pay. Items with
too little 24 h volume get a "slow to sell" note.

---

## 6. UI

- **Side panel** with four tabs:
  - **Gear:** what you own, by style and slot, with tier tags.
  - **Upgrades:** ranked chains per style and skill, with a budget box.
  - **Sell:** redundant items, reasons and total proceeds.
  - **Unlocks:** untradeable upgrades and what they need.
- **Bank overlay** (`WidgetItemOverlay`, drawn only while the bank is open): a small tier badge in one corner and a
  coin marker on items suggested for sale. Both can be switched off in config.
- **Plain trader-facing wording**, as in Titan: no formulas in lists. The numbers behind a ranking sit in an
  expandable "Details" block.

---

## 7. Footprint budget (enforced by tests)

| Budget | Target | Today |
|---|---|---|
| Plugin jar (without the RuneLite client) | < 1 MB | 110 KB |
| Bundled dataset (gzipped) | < 500 KB | 93 KB |
| Dataset heap once loaded | < 8 MB with every Phase 1 field | ~1.1 MB |
| Dataset load | < 1 s (test fails above it) | 46 ms |
| Analysis of a full bank (~1,000 items) | < 50 ms, off the client thread | phase 2 test |
| Work when nothing changes | **none**: no polling, no timers | ✅ |
| Network by default | none | ✅ |
| Disk writes | RuneLite config only (keep-list, settings) | ✅ |

How it stays small:

- **Lazy load.** The dataset loads on the first item change and is released when the plugin is switched off.
- **Event-driven.** Item changes are debounced by 600 ms, and the work runs on RuneLite's shared executor, never the
  client thread.
- **Compact data.** Arrays and shorts instead of boxed maps, interned strings, and a streamed JSON read.
- **Off the hot path.** The pipeline does the heavy work offline, so the plugin never parses wikitext.

---

## 8. Repo layout

```
OSRS Gear Advisor/
├─ CLAUDE.md, README.md, CHANGELOG.md
├─ docs/PLAN.md                 this file
├─ data/dataset.json            pipeline output, one item per line (committed, diffable)
├─ settings.gradle.kts, gradle.properties, gradlew(.bat), gradle/wrapper/
├─ pipeline/                    Kotlin CLI
│  ├─ curated/                  hand-kept tables (effects, skilling, keep rules, requirement overrides)
│  └─ src/main/kotlin/gearadvisor/pipeline/
│     ├─ WikiClient.kt          throttle, cache, retry, User-Agent
│     ├─ Bucket.kt              Bucket paging + JSON helpers
│     ├─ Dataset.kt             the dataset contract + joins
│     └─ Main.kt                `build` command
└─ plugin/                      Java 11 RuneLite plugin
   └─ src/main/java/com/gearadvisor/
      ├─ GearAdvisorPlugin.java events → debounce → analyse → panel
      ├─ data/                  Dataset, GearItem, Slot, OwnedGear
      ├─ engine/                (phase 2+) purposes, ladders, redundancy, chains, dps, value
      ├─ prices/                (phase 3)
      └─ ui/                    GearPanel, Icons, (phase 4) overlay
```

---

## 9. Phases

| # | Deliverable | Done when |
|---|---|---|
| **0** ✅ | Repo, build, Wiki client, dataset v1 (stats + item flags), plugin that recognises your gear by slot | `gradlew build` green, dataset bundled, panel lists your bank gear |
| **1** | Full dataset: requirements, acquisition sources, progression guide tiers, recommended-equipment votes, curated effects and skilling tables, item families. A coverage report | ≥ 95% of tradeable gear has requirements; every curated row cites a Wiki page |
| **2** | Engine: player state, purpose groups, ladders, tier tags, redundancy rules | Fixture banks (early, mid, late, skiller, ironman) give the expected tags and sell suggestions |
| **3** | Prices, upgrade chains with net cost, DPS model, skilling gains, bang-for-buck ranking | DPS matches the Wiki DPS calculator within 1% on 20 reference setups |
| **4** | UI: four tabs, bank overlay, keep-list, config | Usable end to end in the dev client |
| **5** | Polish: Titan trend integration, performance pass against section 7, weekly data refresh with a diff summary | All budgets green |

---

## 10. Testing

- **Pipeline:** Kotlin unit tests on recorded Bucket rows. Tests never touch the network.
- **Plugin:** JUnit tests for the engine on synthetic datasets and fixture banks, plus the budget tests in section 7.
- **Data checks:** the pipeline fails the build on broken invariants: every item has a slot, no duplicate ids, the
  item count doesn't drop more than 5% from the last dataset, and items everyone knows (whip, Barrows gloves, Bandos
  chestplate) are present with the right stats.
- **Manual:** launch the dev client (`gradlew :plugin:run`), open your bank, check the panel.

---

## 11. Open questions

1. **GitHub repo.** I need a private repo to push to (see README).
2. **Ironman?** Is this for a main account (GE buying) or an ironman? The plan supports both; I'm defaulting to main.
3. **DPS reference targets.** Generic low, medium and high defence targets, or the bosses you actually do?
4. **Plugin Hub, ever?** If yes, the private-only shortcuts (dev client jar) change; the code is already Hub-compatible
   Java.
