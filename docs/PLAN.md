# Gear Advisor: implementation plan

A RuneLite plugin for the **Plugin Hub** that reads the gear you own and does three things:

1. **Tags** each item with where it sits on the gear progression, for every combat style and for skilling.
2. **Recommends upgrades**, ranked by skill and style for the biggest gain:
   - **Main accounts** get the full trade chain and its cost ("sell X, sell Y, buy Z: net 4.2m"), ranked by gain per gp.
   - **Ironmen** get the acquisition path instead (drop, shop, craft, quest, minigame), ranked by gain per hour of
     effort.
   - **Both** get untradeable unlocks such as Barrows gloves, Fighter torso and Fire cape.
3. **Flags redundant gear.** When you own two items for exactly the same job and one is plainly better, it suggests
   selling the weaker one (main accounts) or alching, shop-selling or dropping it (ironmen).

It takes its inspiration from OSRS Market Helper (Titan) and uses the same price source, the OSRS Wiki real-time
prices. It shares no code with Titan.

---

## 1. Decisions

| Topic | Decision | Why |
|---|---|---|
| Release | **Plugin Hub**, public repo, BSD-2 licence | A community release. The Hub builds from a commit hash listed in a `plugins/gear-advisor` file in runelite/plugin-hub. |
| Plugin language | **Java 11**, with no third-party jars | The Hub rule: "All plugins MUST be written in Java." Gson, OkHttp, Guice, slf4j and Swing ship with RuneLite, so the plugin adds only its own ~110 KB. A new dependency would also need hash verification and slow down review. |
| Repo layout | Plugin at the repo root, as in `runelite/example-plugin`; `build=standard` | The Hub swaps in its own `build.gradle` and gives standard builds expedited review. The plugin therefore needs no custom build steps: the dataset is committed as a plain resource. |
| Data pipeline | **Kotlin** CLI in `pipeline/`, as its own Gradle build that the plugin build doesn't include | The Wiki scraping runs offline, on demand, and never ships in the plugin. Kotlin is fine there because the Java rule covers plugin code. It uses the same JDK and Gradle wrapper. |
| Wiki data | The pipeline writes `src/main/resources/com/gearadvisor/dataset.json` (committed, one item per line) | The plugin never scrapes the Wiki. Every refresh is a readable diff, and shipping it is a normal Hub update. |
| Accounts | Main, ironman, hardcore, ultimate and group ironman. Detected from the account-type varbit, with a config override | See section 4.1. |
| Prices | RuneLite's `ItemManager` (Wiki prices, already in memory) by default. Optional precise high/low prices from the Wiki API through the **injected** OkHttp client, behind a config warning | Hub rules: no other network clients, and "a warning … explaining what data is being sent" for third-party servers. |
| Automation | None, ever | The plugin only reads game state. It never clicks, types, inserts chat text or invokes menus (all of these are Hub-forbidden anyway). |

**Hub rules that shape the code:**
- Use the injected `OkHttpClient` and `Gson`; never create your own.
- No reflection, JNI, subprocesses, `Thread.sleep`, `System.getenv` or `java.io` file writes. Use RuneLite's
  `ConfigManager` for anything persistent.
- Read resources with `getResourceAsStream`.
- No minified code, and nothing in the `net.runelite` package.
- Every line the plugin executes must be reviewable, so keep the plugin code plain and small.

---

## 2. Architecture

```
  ┌───────────────────── pipeline/ (Kotlin, offline, on demand) ───────────────────────┐
  │ WikiClient: throttled 1 req/1.5 s, 7-day disk cache, back-off on 429/5xx          │
  │   ├─ Bucket API: infobox_bonuses, infobox_item, recipe, storeline, dropsline,       │
  │   │              quest, recommended_equipment, infobox_monster                     │
  │   ├─ Page parses: Guide:{Melee,Ranged,Magic} Gear Progression, skill pages          │
  │   ├─ Level up tables (Attack, Strength, Defence, Ranged, Magic, Prayer)            │
  │   └─ curated/*.json: effects and sets, skilling tools and outfits, metal tiers      │
  │ → join, rank, validate → src/main/resources/.../dataset.json (+ coverage report)   │
  └────────────────────────────────────────────────────────────────────────────────────┘
                                  │ (committed; bundled as a jar resource)
  ┌───────────────────── plugin (Java 11, repo root, inside RuneLite) ─────────────────┐
  │ Collect     bank / inventory / worn, skills, quests, diaries, account type         │
  │ Dataset     sorted arrays, binary search, streamed load (~1 MB heap)               │
  │ Engine      purpose groups → ladders → tiers → redundancy → upgrade paths → value  │
  │             (cost model: gp for mains, effort for ironmen)                         │
  │ Prices      ItemManager (default) or Wiki /latest via injected OkHttp (opt-in)     │
  │ UI          side panel (Gear · Upgrades · Sell · Unlocks) + bank tag overlay       │
  └────────────────────────────────────────────────────────────────────────────────────┘
```

The engine is pure Java with no game access (like `OwnedGear` today), so all of it is unit-tested with fixture banks.

---

## 3. Data: what comes from where

The OSRS Wiki keeps its structured data in **Bucket** tables, which can be queried as JSON:
`api.php?action=bucket&query=bucket('<name>').select(...).where(...).limit(5000).offset(n).run()`.
A boolean is present (as `""`) when true and absent when false. Rows join on `page_name_sub`
(page + version, e.g. `Black mask#(3)`).

| Need | Source | Status |
|---|---|---|
| Item ids, names, tradeable, members, buy limit | Bucket `infobox_item` (17k rows) | ✅ 4,997 items on 3,675 pages, after dropping copies from other modes |
| Equipment stats, slot, attack speed and range, weapon category | Bucket `infobox_bonuses` (5.4k rows) | ✅ |
| Coarse progression tiers (early, mid, late, end) per slot and style | Pages `Guide:Melee Gear Progression`, `Guide:Ranged Gear Progression`, `Guide:Magic Gear Progression`: each tier section holds `{{Equipment}}` setups ordered weaker → stronger | ✅ 494 placements |
| Fine ordering within a slot | Bucket `recommended_equipment`: 507 tables, each with **ordered** per-slot lists, turned into pairwise votes. Guide setups add votes at triple weight. A Bradley–Terry fit per style and slot gives one ladder | ✅ 36 combat ladders (melee, ranged, magic × 12 slots incl. special attack), 1,063 items |
| Skilling ladders | Tool families from `curated/skilling.json`, ordered by the level their skill needs (pickaxes, axes, felling axes, harpoons) | ✅ 4 ladders. Outfits tagged by skill (14 sets) |
| How to get an item | `dropsline` (monster, chance), `storeline` (shop, price, currency), `recipe` (materials, skills). Kept per item: 4 likeliest drops, 3 cheapest shops, 2 recipes | ✅ 76% of items, 92% of tradeable items |
| Quests tied to an item | Quest links in requirement or reward sentences of the item's lead, matched against Bucket `quest` | ✅ 624 pages (a hint, not a strict requirement) |
| Equip requirements (levels) | **No Bucket field holds them.** In order, each only filling gaps: (1) the item page's lead ("requires 70 [[Defence]] and [[Ranged]] to wear"), (2) the skills' "Level up table" pages, applied to an item when it is named directly or its own lead links the set, (3) a variant takes its base item's ("(g)", "(or)"), (4) `curated/requirements.json` metal-tier rule, used only while it agrees ≥ 90% with pages that state a level | ✅ 69% of items with combat stats. Most of the rest genuinely have none (ammo, amulets, capes). The pipeline lists the strongest items still without one so gaps can be checked by hand |
| Passive effects, sets, target-specific gear | `curated/effects.json`: slayer task, undead, void, Barrows, obsidian, Inquisitor, crystal, teleport jewellery, dragon/demon/kalphite/leafy/vampyre weapons, tank. Special-attack weapons are tagged automatically from the "special" ladders | ✅ 716 items tagged |
| Skilling gains (tool speed, outfit XP %, …) | Numbers from the Wiki pages each curated row cites | ✅ Outfit pieces by XP % (the standard 0.4/0.8/0.6/0.2 % + 0.5 % set bonus; `xp` flag in `skilling.json`, 8 outfits). Tools by level steps up their ladder, not by % speed (no clean Wiki source for per-tool speed) |
| General reference monsters for DPS, and ironman time to kill | Bucket `infobox_monster` (hitpoints, defence and magic levels, the 7 defence bonuses, attributes) | ✅ 404 monsters (every drop source plus the 6 reference monsters in `curated/monsters.json`: Hill Giant, Fire giant, Ankou, Abyssal demon, General Graardor, Commander Zilyana) |

**Ironman effort** comes from the data above and the DPS model: expected kills = 1 ÷ drop chance, and time per kill =
the monster's hitpoints ÷ your DPS against it, plus a fixed allowance for banking and respawns. No hand-typed
kills-per-hour table is needed.

**Every run checks itself before it writes.**
- **Item count:** no duplicate ids, and the count may not drop more than 5% against a dataset of the same version.
- **Known values:** items everyone knows have the right stats, requirements and sources, and the melee weapon ladder
  puts the whip above the rune scimitar.
- **Curated names:** every curated name and pattern matches a real item.
- **Ladder fit:** each ladder only takes items whose own stats suit its style and that are worn in its slot.

Any failure stops the run and leaves the old dataset in place.

**Variants.** Charged and uncharged items, ornament kits, (i) versions, broken and degraded Barrows items, and
league and LMS copies have their own ids. The dataset keeps every id. The engine folds variants into one "family"
(by Wiki page) for ranking, and keeps the id for pricing. League and LMS copies are dropped in Phase 1.

**Wiki etiquette:**
- a descriptive User-Agent with no personal or contact details;
- one request every 1.5 s;
- a gzipped 7-day cache;
- back-off on 429.

A full refresh is about 100 requests (≈ 2½ minutes); within the week it makes none.

**Licence:** Wiki content is CC BY-NC-SA 3.0. The dataset is credited and licensed as such (LICENSE, README). The plugin
is free, so the non-commercial term holds.

---

## 4. Engine

### 4.1 What you own and who you are

- **Items:** bank, inventory and worn items, canonicalised (unnoted, placeholders resolved, qty > 0). This is done.
- **Levels:** real skill levels, from `StatChanged` events (the real level, not the boosted one).
- **Quests and diaries:** quest states (RuneLite `Quest` API) and achievement diary varbits. These decide which
  unlocks are available. **Built (Phase 4):** quest states are read with RuneLite's `Quest` API (client thread, with
  the prices). Quests an upgrade's item lists that you haven't finished come first in its path, worded as a hint
  ("Dragon Slayer II (not done; may be needed)"), because the Wiki's list mixes "needed to wear" with "needed to
  obtain". Quests the client can't map by name never show as a hint. Achievement diaries are not read.
- **Prayer unlocks (Phase 3):** Rigour, Augury, Deadeye and Mystic Vigour from their unlock varbits; Piety and Chivalry
  from the Knight Waves state varbit (3909) above 7, the same check the game's own client script 10172 makes.
- **Built (Phase 2):** levels come from `StatChanged`, the mode from the IRONMAN varbit (1777) with an "Account mode"
  setting to override it. Everything is forgotten at the login screen, because the next login may be another account.
  Ultimate ironmen are read from the inventory, worn items and looting bag. Until levels arrive, nothing is called
  redundant.
- **Account type** (account-type varbit; config can override it):

| Mode | Cost model | "Sell" becomes | Notes |
|---|---|---|---|
| Main | GE gp: buy at instant-buy, sell at instant-sell, minus tax | GE sell | Budget = coins + proceeds of redundant items |
| Ironman / Hardcore | Effort (hours), plus gp only for shop purchases and alching | High alch, shop sell or drop, whichever pays more | No GE in any path |
| Ultimate ironman | As ironman | As ironman | No bank: uses inventory, worn and looting bag. Paths that need banking are marked |
| Group ironman | As ironman, but an item a group member could trade counts as "ask your group" | As ironman | Group storage is read when it is open |

### 4.2 Purpose groups ("the same job")

Every item gets one or more **purposes**. A purpose is a slot plus a role:

- **Combat roles:** melee (stab, slash or crush), ranged, magic, prayer and utility, tank (defensive). Melee weapons
  are split by attack style as well as weapon category. A purpose is never assigned from stats alone when a curated
  effect says otherwise (e.g. salve amulet, slayer helm).
- **Skilling roles:** per skill and tool type (pickaxe, axe, harpoon, …), outfit pieces, and utility (Graceful, weight
  reducers).
- **Special roles:** special-attack weapons, defence-reduction weapons, teleport jewellery, set pieces. Each is its
  own group, so a dragon dagger is never "beaten" by a whip.

As built (`engine/Roles.java`, one place for every rule):

- **Combat style** is the style the item's own stats help most: the same score that put it on the pipeline's
  ladders. Staves are always magic and bows, crossbows and thrown weapons always ranged, whatever their melee stats.
- **Melee weapons** get one purpose per attack style where their bonus is at least 80% of their best one. A dragon
  longsword (stab 58, slash 69) does both jobs; a rune scimitar only slashes.
- **Prayer** applies to armour with any prayer bonus. **Tank** applies to armour with a total defence of 30 or more.
- **Tools** have only their skill purpose. A pickaxe's melee stats never make it compete with weapons.
- **Armour with no offensive stats** (rune platebody) is tank only. Its tier tag still comes from whichever ladder
  for its slot lists it.

### 4.3 Ladders and tier tags

For each purpose, the engine builds a ranked ladder:

1. The coarse tier (early, mid, late or end) from the gear progression guides.
2. Within a tier, the order from `recommended_equipment` votes.
3. Ties and unlisted items go by a stat score for that role. The weights live in one table that tests can tune.

Every owned item gets a tag such as **"Melee · Body · Mid 4/9"** or **"Mining · Pickaxe · 5/8"**. The tag shows in
the panel and as a small badge on the item in the bank.

As built (Phase 2): the rank counts the rungs of the same tier ("Mid 4/9" = 4th of 9 mid-tier entries); tool ladders
have no tiers ("Mining · Tool · 8/16"). An item the ladders don't list is placed by its style score against the
rungs and shown as an estimate ("~Mid"). The bank badge comes with the Phase 4 overlay.

### 4.4 Redundancy: "get rid of the lesser of the two"

Suggest getting rid of item A when you own item B and **all** of these hold:

- A and B share a purpose, and A has no other purpose that B does not cover.
- B **dominates** A: B is at least as good on every stat that matters for the role and better on at least one, and
  B's equip requirements are met.
- A has no curated effect that B lacks: no set bonus, task-only bonus, teleport, charge mechanic or quest use.
- A is not kept for a reason:
  - it is needed for a STASH unit or clue step;
  - it is a pure or defence-capped option;
  - it is a component of something you are still building, e.g. a dragon defender before an avernic defender.

How to get rid of it depends on the account:

- **Main, tradeable:** GE sell. The proceeds are shown after tax, or the high alch value if that pays more.
- **Ironman:** the best of high alch, shop sell or drop.
- **Untradeable:** "redundant: you can drop it or put it in your POH".

Each suggestion shows the reason ("Rune scimitar is beaten by Abyssal whip on every melee stat") and has a "keep"
button that hides it for good (stored in RuneLite config).

As built (Phase 2):

- **Several items can cover one.** Each of A's purposes may be covered by a different item. Example: a whip covers
  a dragon longsword's slash and a Zamorakian spear its stab. At least one of them must be strictly better somewhere.
- **"At least as good" per role:**
  - melee weapons: attack bonus for the style, plus strength;
  - melee armour: all three melee attacks, plus strength;
  - ranged: ranged attack and ranged strength;
  - magic: magic attack and magic damage;
  - prayer: prayer bonus;
  - tank: total defence;
  - tools: place on the tool ladder.
- **Weapons:**
  - A two-handed weapon never replaces a one-handed one.
  - A slower weapon never counts as better by stats alone (redundancy). Upgrades use the DPS model, which does weigh
    speed.
  - Ranged and magic weapons are compared only within their category (bow, crossbow, thrown, staff, powered staff).
  - A replacement staff must save the same runes: elemental staves are matched by name, and combination staves count
    as both elements.
- **Curated tags:**
  - The better item must carry every tag A has: a void piece is replaced only by another void piece.
  - An item tagged `charged` (crystal tools and armour, tridents, blowpipes, Serpentine helm, …) never retires a
    charge-free item.
  - The infernal tools carry their own tag, so the crystal pickaxe doesn't retire them.
- **Kept for building:** A is kept when something made from it, that you don't own, would beat everything that beats
  A. Example: a dragon pickaxe is kept, with the reason "Used to make Crystal pickaxe", while you have an infernal
  pickaxe but no crystal one.
- **Not yet:** STASH and clue-step keeps (no data source yet). Pure and defence-capped builds are covered only in part:
  an item you can't wear never beats anything.

### 4.5 Upgrade paths and cost

Built in Phase 3 (`engine/Upgrades.java`, `Upgrade.java`). For each combat style the engine finds your best owned set
(greedy, two passes, per style only items with that role), then tries every item you don't own, can wear now and can
obtain, in that set. Every candidate that adds at least 0.5% DPS gets a full path:

**Main:**
```
Sell  500 × Rune arrow (GE, after tax)   +147.0k
Buy   500 × Amethyst arrow                −1000
Profit +146.0k: the sales pay for it · +5.3% ranged DPS
```
- **Buy cost:** the cheapest of the GE price, a coin shop, or buying the parts you're missing and making it (the
  recipe's materials, priced by id). Example: own a Dragon defender → "Buy Avernic defender hilt, Make Avernic
  defender from your Dragon defender".
- **Proceeds:** owned items the upgrade makes redundant (the same rules as section 4.4, never items on your keep-list),
  sold on the GE after tax per item, or high-alched when that pays more. Whole stacks are sold.
- **Stacks:** ammo and thrown weapons are priced for the stack you use (your largest owned stack in the slot, else 500).
- **No gp path** (untradeable, no coin shop): the effort path below, else "Need X: from Shop for 300 Points".

**Ironman:**
```
Kill  Smoke devil ×512 (1/512 drop)   ≈ 7.4 h
Gain: +6.3% magic DPS
```
- **Effort:** expected kills (1 ÷ drop chance) × (the monster's hitpoints ÷ your best DPS against it + 5 s). Coin
  shops cost coins and no time. Recipes: parts you own, or can get the same way, one level deep.
- **Not counted as effort:** implings (caught, not killed), drops of stacks (unknown amount per drop), minigame and
  point shops (shown with their price in points, not ranked).
- Items it makes redundant are alched.

### 4.6 Biggest bang for your buck

- **Score:** mains: gain per million gp net (free or profitable upgrades first, by gain, profit breaking ties);
  ironmen: gain per hour (+0.05 h so a free shop item doesn't divide by zero).
- **Your limits:** a coin budget (mains, on the net cost) or a time limit (ironmen, on expected hours) leaves out
  upgrades over it before ranking. Upgrades with no known cost still show, under Unlocks.
- **Per group:** the 5 best-scored, then the 2 biggest gains with no known cost. Items that do exactly the same (same
  slot, same gain: a trimmed amulet and the plain one) appear once.
- **Combat gain:** the DPS model below, averaged over the 6 reference monsters, with your real levels, the best potion
  (super combat, ranging potion, magic potion) and the best prayer you have unlocked.
- **Tools:** one entry per ladder: the best tool you can use, every version at that level competing on cost; gain in
  level steps ("+2 tiers").
- **Outfits:** each missing piece by its XP %, the last piece also by the set bonus.

**DPS model** (`engine/Dps.java`), ported from the OSRS Wiki DPS calculator's source (weirdgloop/osrs-dps-calc):
effective levels with truncated prayer factors and stance bonuses, max hit, attack and defence rolls, the hit chance
formula, attack speed (rapid −1). Ranged picks the NPC's light/standard/heavy defence by weapon; ammo must fit the
weapon (bows fire arrows up to their tier, crossbows bolts, ballistae javelins). Magic covers the standard autocast
spell by level and the built-in spells of powered staves (tridents, Sanguinesti, Tumeken's shadow, sceptres, warped
sceptre, bone staff, crystal staff); magic damage %; void (melee, ranged, magic; elite ranged).

**Validation:** `CalculatorCasesTest` copies 22 cases from the Wiki DPS calculator's own test suite
(weirdgloop/osrs-dps-calc `src/tests/calc`): the basic accuracy and max-hit rolls (whip, Bow of Faerdhinen, Trident at
levels 1 and 99), the prayer-level cases, and the in-game-verified generated cases this model covers (Osmumten's fang,
Tumeken's shadow and bone staff, in max gear and in void). All 22 match exactly. `DpsTest` adds hand-worked cases
(whip vs Hill Giant: max hit 29, attack roll 18,834, defence roll 2,240, DPS 5.682; autocast tiers, ammo, bow tiers,
void per helm, negative rolls). Matching these led to modelling Osmumten's fang (hits 15–85% of the max, two accuracy
rolls) and elite void's +5% magic damage.
**Not modelled:** special attacks, set effects other than void (Inquisitor, obsidian, crystal, Barrows), slayer
helm and salve amulet, monster-specific weapons (dragon hunter, demonbane, keris), enchanted bolt effects, multi-hit
weapons (scythe, dual macuahuitl), chaos gauntlets and tomes, and Tumeken's shadow's raid bonus. These show their
stats only, and the calculator cases that rely on them are not copied.

---

## 5. Prices

Same source as the Market Helper: the OSRS Wiki real-time price API. Prices only matter for main accounts; ironmen use
them only to compare alch value with shop value.

| Mode | Source | Memory and network |
|---|---|---|
| Default | RuneLite `ItemManager` prices (Wiki-based, already in memory) | Zero extra |
| Precise (config, off by default, warning text) | `prices.runescape.wiki/api/v1/osrs/latest` (instant-buy high, instant-sell low) + `/24h` volume. Uses the **injected OkHttp client**. Streamed parse that keeps only dataset ids | One request only while the panel is open, at most every 5 min. ~50 KB heap. The warning says it sends nothing but a plain request for public prices |

Buy steps use the high price and sell steps use the low price. A sale is marked "slow to sell" when fewer than 20
trade a day, or fewer than you'd sell. **Built (Phase 4)** as described: `LivePrices.java` (two async requests with the
injected OkHttp client, streamed with the injected Gson, only dataset ids kept; a failure waits 5 minutes). The live
prices are laid over RuneLite's, so an item the feed doesn't price keeps RuneLite's.

---

## 6. UI

**Built (Phase 4).**

- **Side panel** with four tabs:
  - **Upgrades:** your best setup and DPS per style, then ranked paths per style and skill, within your budget or
    time limit.
  - **Sell:** redundant items and what to do with them, each with a **Keep** button; items kept for a reason; your
    keep-list with **Remove**. Called "Clear out" for ironmen.
  - **Unlocks:** upgrades with no coin or time cost to rank (point shops, minigames, untradeable recipes) and what they
    need.
  - **Gear:** what you own, by slot, with tier tags.
- **Bank overlay** (`GearOverlay`, a `WidgetItemOverlay` drawn only while the bank is open): a tier letter top-right
  (E early, M mid, L late, X end) and a red bottom-left corner on items you could get rid of (stack sizes sit
  top-left). Both can be switched off. The marks are one immutable sorted array per analysis (`BankMarks`), so a frame
  only does lookups.
- **Settings:** account mode; budget (main); time limit (ironman); keep-list (also edited by the panel buttons); bank
  marks; live prices, with RuneLite's warning dialog naming the third-party site.
- **Plain wording:** no formulas in lists. The numbers behind a ranking sit in an expandable "Details" block.
- **Hub listing:** an `icon.png` at the repo root (at most 48×72 px) and a README with screenshots.

---

## 7. Footprint budget (enforced by tests)

| Budget | Target | Today |
|---|---|---|
| Plugin jar | < 1 MB | 300 KB |
| Dataset and engine heap once loaded | < 8 MB (test fails above it) | ~2.6 MB |
| Dataset load | < 1 s (test fails above it) | ~60 ms, plus ~5 ms to build the engine indexes |
| Analysis of a full bank (~1,000 items) | < 50 ms, off the client thread (test fails above it) | 20–30 ms main, 15–25 ms ironman, with upgrades (median of 9 warm runs; varies with machine load) |
| Work when nothing changes | **none**: no polling, no timers | ✅ |
| Network by default | none: prices are RuneLite's own, read on the client thread at most every 15 min. The optional live mode: 2 requests at most every 5 min, only while the panel is open | ✅ |
| Disk writes | RuneLite config only (keep-list, settings) | ✅ |

How it stays small:

- **Lazy load.** The dataset loads on the first item change and is released when the plugin is switched off.
- **Event-driven.** Item changes are debounced by 600 ms, and the work runs on RuneLite's shared executor, never the
  client thread.
- **Compact data.** Arrays and shorts instead of boxed maps, interned strings, and a streamed JSON read.
- **Off the hot path.** The pipeline does the heavy work offline, so the plugin never parses wikitext.
- **On the dev machine:** builds run without daemons, with small heaps, and outside OneDrive
  (`%LOCALAPPDATA%\gear-advisor-build`).

---

## 8. Repo layout

```
OSRS Gear Advisor/                 (repo root = the plugin, as the Plugin Hub expects)
├─ build.gradle, settings.gradle   plugin build (replaced by the Hub's own when it builds: build=standard)
├─ runelite-plugin.properties      Hub manifest
├─ LICENSE                         BSD-2 (code) + CC BY-NC-SA note (Wiki data)
├─ README.md, CLAUDE.md, CHANGELOG.md, docs/PLAN.md
├─ src/main/java/com/gearadvisor/
│  ├─ GearAdvisorPlugin.java       events → debounce → analyse → panel
│  ├─ data/                        Dataset, GearItem, Source, Ladder, Skills, Slot, OwnedGear
│  ├─ engine/                      Engine, Roles (purposes + comparisons), PlayerState, AccountType, TierTag,
│  │                               Disposal, Analysis; Combat, Dps, Loadouts (DPS model), Prices, Upgrades, Upgrade
│  ├─ LivePrices.java              the optional live price mode (injected OkHttp + Gson)
│  └─ ui/                          GearPanel (tabs), GearOverlay + BankMarks (bank marks), Icons
├─ src/main/resources/com/gearadvisor/dataset.json   pipeline output, one item per line
├─ src/test/java/com/gearadvisor/  unit tests + GearAdvisorLauncher (dev client)
└─ pipeline/                       separate Kotlin build, never part of the plugin
   ├─ settings.gradle.kts, build.gradle.kts, gradle.properties
   ├─ curated/                     hand-kept tables: effects.json, skilling.json, requirements.json
   └─ src/main/kotlin/gearadvisor/pipeline/  WikiClient, Bucket, Dataset, Main
```

---

## 9. Phases

| # | Deliverable | Done when |
|---|---|---|
| **0** ✅ | Repo in Plugin Hub layout, both builds, Wiki client, dataset v1 (stats + item flags), plugin that recognises your gear by slot | `gradlew build` green, panel lists your bank gear |
| **1** ✅ | Full dataset v2: requirements, quests, acquisition sources, progression tiers and ladders, curated effects, outfits and tool ladders. A coverage report and self-checks | Every curated row cites a Wiki page and matches real items; spot checks of requirements and ladders correct |
| **2** ✅ | Engine: account type, player state, purpose groups, ladders, tier tags, redundancy rules | Fixture banks (early, mid, late, skiller; main and each ironman mode) give the expected tags and suggestions |
| **3** ✅ | Prices, upgrade paths with cost (gp and effort), DPS model, skilling gains, bang-for-buck ranking | DPS matches the Wiki DPS calculator within 1% on 20 reference setups. **Partly met:** formulas ported from the calculator's source and checked on hand-worked cases; the 20-setup side-by-side moves to Phase 4 (section 4.6) |
| **4** ✅ | UI: four tabs, bank overlay, keep-list, config with the network warning; quest-aware paths; the 20-setup DPS check | Usable end to end in the dev client, on a main and an ironman. **Built and unit-tested; the in-client check needs a logged-in account, so it is the first item of Phase 5** |
| **4b** ✅ | After the first in-client test: progression, not trading. Overall / Melee / Ranged / Magic / Skilling with dependent filters (weapon type, target, skill); per-slot tracks you can skip ahead on; affordability from cash and the slot's sales; buy the finished item; dismantle untradeables; placeholders skipped; levels read at start-up; dataset v5 | 62 plugin tests pass; a 1000-item bank analyses in about 34 ms (main) and 30 ms (ironman) |
| **4c** ✅ | After the third in-client test: fight-aware advice. No ornamented or worn copies; ammo classes and bolt fit; hybrid armour in every style; protect tags and "best somewhere" keep situational gear; only tradeables sold; Wiki boss category and elemental weakness; the Wiki's recommended equipment per monster ranks upgrades; target bonuses, spellbooks and a weapon filter in the DPS model; type and task filters; Gear tab by value, bank-open only, scrolls the bank | 67 plugin tests pass; a 1000-item bank analyses in about 30–40 ms warm |
| **5** | Release: in-client check on a main and an ironman, icon, README screenshots, Hub rules self-review, repo made public, PR to runelite/plugin-hub | The PR is merged. **Done:** icon, Hub-facing README, Hub rules self-review, release guide ([RELEASE.md](RELEASE.md)). **Waiting on the owner:** the in-client check (needs a logged-in account), screenshots, making the repo public, the PR |
| **6** ✅ | After release: data refresh routine (pipeline run, diff summary, Hub update PR), performance pass against section 7 | Budgets green; a refresh is one command and one PR. `--summary` writes the PR text; steps in [RELEASE.md](RELEASE.md) section 3 |

---

## 10. Testing

- **Pipeline:** Kotlin unit tests on recorded Bucket rows. Tests never touch the network.
- **Plugin:** JUnit tests for the engine on synthetic datasets and fixture banks, for every account mode, plus the
  budget tests in section 7.
- **Data checks:** the pipeline fails on broken invariants: every item has a slot, no duplicate ids, the item count
  doesn't drop more than 5% from the last dataset, and items everyone knows (whip, Barrows gloves, Bandos chestplate)
  are present with the right stats.
- **Hub rules check:** a test scans `src/main` for forbidden APIs (reflection, `java.net.http`, `HttpURLConnection`,
  `new OkHttpClient`, `new Gson`, `Thread.sleep`, `System.getenv`, `java.io.File*` writes, `Runtime`), so a slip fails
  the build before a reviewer sees it.
- **Manual:** launch the dev client (`gradlew run`), open your bank, check the panel, on a main and an ironman.

---

## 11. Decided

- Released on the Plugin Hub; both main and ironman accounts (all ironman modes) are supported.
- Prices: the same Wiki real-time price API as the Market Helper (via RuneLite by default).
- DPS: general reference monsters spanning low, medium and high defence.
- The GitHub repo stays private while the plugin is built and becomes public at release (Phase 5), because the Hub
  needs a public repo.
