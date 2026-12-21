# Changelog

## Unreleased

- Wiki sweep on a real account (862 runs: every monster with a Wiki table, each style, on task and under each attack
  style, plus every no-monster view and monster type). It found and fixed:
  - Void decided by DPS alone: it went on where the Wiki's table never lists it (Cerberus, Basilisk Knight, Mithril
    dragon) and stayed off where the table ranks it first (Vorkath's crossbow table). Now void is worn only where the
    table lists it, as a whole set, when it ranks at least as high across helm, body, legs and gloves as the rest; gear
    newer than a table (Oathplate) ranks where its damage puts it among the table's tiers, so it isn't swapped for void.
  - Refilling around void ignored the table's other slots (an Archers ring over the Wiki's Lightbearer).
  - Melee showed 0 DPS where only a halberd reaches (Kree'arra, Zulrah): a halberd's reach is modelled there, as the
    Wiki's melee tables bring the Noxious halberd.
  - At the Alchemical Hydra under an attack style (stab, crossbows...) every set did 0 DPS: off Karuulm's floor boots
    the search never got going. Without the elite diary only heat-proof boots are tried there.
- Developer tools (test code, never shipped): `gradlew run -Psnapshot=FILE` saves the account once the bank opens;
  `gradlew test -Psnapshot=FILE --tests '*WikiSweepTest'` runs the sweep on it (hard faults fail it; Wiki
  differences are reported).

- Dizana's quiver (after the tenth in-client test):
  - With the quiver on, the equipment grid shows its extra ammo cell right of the head, as in game: the quiver holds
    the arrows or bolts and the ammo slot takes your best blessing (Rada's first). Both cells open the ammo slot.
  - Trying other arrows keeps the blessing; taking the quiver off drops it, putting it back brings it again. With no
    blessing owned, one is suggested for the slot the quiver frees.
  - Chinchompas are thrown weapons: the separate Chinchompas choice is gone and "Thrown (incl. chinchompas)" covers
    them (they still hit against heavy ranged defence).

- Kree'arra's spec and bow (after the ninth in-client test):
  - The twisted bow's scaling with the target's magic level is modelled (up to 140% accuracy and 215% damage at 250
    magic, 350 in the Chambers of Xeric); before, a Scorching bow could look better.
  - Of a monster's Wiki tables, one whose weapon you have wins over one you can't follow (its Chinchompas when you
    have none).
  - The spec comes from all of the monster's tables for the style; when the Wiki names spec weapons for a fight, only
    those are brought (the blowpipe at Kree'arra, never a Scorching bow, whose spec only binds demons). An uncharged
    copy says so.

- Special attack slot: under each style's equipment grid, the spec weapon you'd bring and its energy. It's the
  searched monster's Wiki pick (the special row of its recommended-equipment table, e.g. the Elder maul at Corp), else
  the spec weapons the Wiki's guides bring most. Click it for every option: yours and ones to get (priced), each with
  its energy, what it does (from the Wiki's *Special attacks* page) and its limits: levels or quests it needs, a
  monster it can't hurt (a warhammer on a Vyrewatch Sentinel), ammo it needs, and a two-hander taking your shield off.

- Corp, Kree'arra, the Sire and vampyres (after the eighth in-client test):
  - Slayer tasks come from the Wiki's "assigned by": no master assigns the Corporeal Beast (or Nex, or Doom), so
    *On a slayer task* is greyed out there and the slayer helmet's bonus never applies.
  - The Corporeal Beast halves melee and ranged damage unless a corpbane weapon stabs (spears, halberds, Osmumten's
    fang, Thunder khopesh; not hastae or the lance); magic is full.
  - Void is only worn as the whole set: a Wiki table naming the elite top and robe, or a slayer helmet taking the
    helm's place, no longer leaves two lone pieces.
  - Ammo a weapon doesn't fire never fills the ammo slot (no bolts beside a Blisterwood stake), and Blisterwood and
    Ivandis gear is suggested only against vampyres.
  - Where you're free to choose, Rada's blessing beats a god blessing (God Wars follows the Wiki's table).
  - A Wiki table's tiers match your copy of an item (Ring of suffering (i) for the (ri) it names, plain Avernic
    treads for the (max)); a slot it ranks for staying alive (Ring of suffering over Venator at Kree'arra) follows the
    Wiki, and a slot it ranks by damage keeps better gear it doesn't name (your anguish over its glory at the Sire).
  - *Chinchompas* is its own ranged weapon filter (they hit heavy defence, so they hid under crossbows).
  - A slot's view lists *Your other … gear*: click any of it to wear it instead, with the DPS worked out again.

- Your account's diaries and raids (after the seventh in-client test):
  - The achievement diaries you've done are read from the game. A diary reward (Rada's blessing, Ardougne cloak,
    Morytania legs, Explorer's ring and the rest) is suggested only once its tier is done; before that, its slot's
    steps show what it needs. All 48 rewards now count as free from their diary.
  - The Karuulm Slayer Dungeon (Alchemical Hydra, hydras, wyrms, drakes) needs boots of stone,
    brimstone or granite until the Kourend & Kebos elite diary is done, so the setup there wears them; with the elite,
    Avernic treads. A Wiki pick that would stop you fighting is never taken.
  - Raid and minigame monsters (Skeletal Mystic in the Chambers of Xeric, the Colosseum's waves, the Inferno's and
    the Fight Cave's, ToB's nylocas, ToA's, the Gauntlets') are found through their encounter (*cox*, *colosseum*,
    *inferno*, ...) after its bosses, not listed on their own.
  - A slot on the grid opens on the release of the click, so a click that drifts a pixel still counts; a second
    click goes back to every slot.

- Fights done right (after the sixth in-client test):
  - Hard requirements: tier 3 vampyres (Vyrewatch Sentinels) are hurt only by vampyrebane weapons (Sunspear +25%
    accuracy and +50% damage, Hallowed, Blisterwood and Ivandis flails, Blisterwood sickle and stakes), tier 2 by
    silver; Efaritay's aid adds its bonus. Turoth and kurask only by leaf-bladed weapons, broad ammo or Magic Dart.
    Barronite mace and granite hammer bonuses against golems.
  - Void is tried as a whole set, and its pieces count for every style; so do blessings. A free ammo slot (melee,
    magic, a bow that fires no ammo, or ammo kept in Dizana's quiver) takes a blessing, and one is suggested when you
    have none. Rada's blessings are free diary rewards; a blessing is priced as one item, not a stack.
  - Of a monster's Wiki tables for a style (*Chinchompas*, *Tbow / Bowfa*), your setup follows the one that does
    most for you.
  - Search by place or short name: *colosseum*, *inferno*, *fight caves*, *cox*, *tob*, *toa*, *gwd*, *dt2*, *cg*,
    *moons*, *titans*, *wildy*, *kq*, *corp* and more (`engine/Places.java`).
  - Spine (a quest-area item) is never suggested.
  - The upgrade list under the grid shows each slot's next step up, biggest gain first; a slot lists its steps from
    the next one up. The setup's DPS sits under its title (it overlapped), and the filter labels fit *Attack style*.

- Trying gear on (after the fifth in-client test):
  - Under a style's equipment grid: the next upgrade for every slot. Clicking a slot shows its steps (a second click,
    or *All slots*, goes back); its full progression opens from *View detailed list*, no longer on every click.
  - Clicking an upgrade's icon puts it on in that style's setup, with the DPS shown as before → after; *Reset* goes
    back to your setup.
  - On a slayer task every style searches with your slayer helmet or black mask (it had no melee role, so melee never
    tried it); the salve amulet likewise.
  - With a searched monster, your setup follows the Wiki's tiers in the slots its table covers (the Scorching bow at
    Doom, not the sunlight crossbow), DPS deciding within a tier. The Scorching bow's 30% demonbane is modelled.

- Progression trees (after the fourth in-client test):
  - Clicking a slot (or *Progression tree*) opens a window with that slot's whole path, weakest step to best in slot:
    DPS bands of items in your best set, or the Wiki's tiers for a searched monster. It marks where you are and what
    you own, and shows each item's price or how to get it and the levels or quests you still need. Clicking an owned
    item finds it in the bank; any other opens its Wiki page.
  - Ammo must fit the weapon everywhere, the Wiki's tables included: a Hunters' sunlight crossbow is offered only antler
    bolts. Antler, kebbit, bone and ascension bolts and bolt racks are ammo classes of their own.
  - An item only obtainable uncharged is suggested as that copy (Eye of Ayak (uncharged), dropped by Doom). Bounty
    Hunter copies never are.
  - The Fire cape and Infernal cape count as rewards from TzTok-Jad and TzKal-Zuk, so they're suggested.
  - The filter for stab/slash/crush, bows/crossbows/thrown and spellbooks is called *Attack style*.

- Fight-aware advice (after the third in-client test):
  - Ornamented copies are never suggested (*(or)*, *(o)*, *(g)*, *(t)*, recolours), nor damaged, broken or uncharged
    ones.
  - Arrows and bolts (and darts, knives, javelins, chinchompas) are separate ammo: one never makes the other redundant.
    Bolts must fit the crossbow (the Hunters' sunlight crossbow fires sunlight antler bolts only).
  - Hybrid armour counts for every style it helps: maxed Avernic treads and Barrows gloves no longer lose to climbing
    boots or Shayzien gloves.
  - Gear for a kind of fight is never on the sell list: an anti-dragon shield, a mirror shield, earmuffs, insulated
    boots and the like are only replaced by gear that does the same job, and an item that's still your best for some
    style against bosses, other monsters, demons, dragons, undead, kalphites or on a slayer task is kept, with why.
  - Untradeables are never suggested to sell.
  - Bosses come from the Wiki's Bosses category (170 of them: Vardorvis, the Maggot King and Doom of Mokhaiotl can now
    be found); the search matches whole words (*the doom*).
  - The Wiki's recommended equipment per monster (dataset `recs`, from each Strategies page) drives the upgrades when
    you pick that monster: only its styles and slots, ranked by its tiers above what you own.
  - DPS counts the salve amulet, black mask and slayer helmet on task, demon, dragon and kalphite weapons, elemental
    weaknesses, Ancient Magicks and Arceuus spells (purging staff with demonbane), and a filter for what you fight with:
    stab, slash, crush; bows, crossbows, thrown; powered staves, standard, Ancient or Arceuus spells.
  - New filters: monster type and *On a slayer task*.
  - Gear tab: only while the bank is open, most valuable first or by slot, filtered by kind; clicking an item scrolls
    the bank to it.
  - A slot keeps what you wear when an upgrade adds no DPS against the chosen monster (Oathplate legs no longer show an
    empty slot).

- Usable panel (after the second in-client test):
  - Item icons everywhere; a combat style shows your setup as the in-game equipment grid; upgrades are cards coloured
    by whether you can afford them, with the details a click away.
  - Filters: Combat or Skilling. Combat: bosses, monsters or both, a search box to pick one monster by name (every
    style is then judged on it; a style that can't hit it says so), and a style (All, Melee, Ranged, Magic). Skilling: a
    skill, then General or an activity (Motherlode Mine, Shooting stars, Tempoross, Barbarian fishing, Aerial fishing,
    Wintertodt, Tithe Farm, Mahogany Homes, axe or felling axe), which keeps only the gear that matters there.
  - The weapon-type filter is gone.
  - Finding items: **Find** on a Sell item, on a slot's sales and on Gear icons dims the rest of the bank and frames
    those items in yellow; the panel says which bank tab each is in.
  - The tier letters on bank items (E / M / L / X) are gone; the red sell mark is now a frame and off by default.
  - The Unlocks tab is folded into Upgrades ("Earned in game"); the Gear tab has a name filter.
  - Text wraps inside the sidebar (Swing HTML widths were a third too wide).

- Progression, not trading (after the first in-client test):
  - Upgrades tab: **Show** Overall / Melee / Ranged / Magic / Skilling, with filters that depend on it (weapon type and
    target for a combat style, skill for skilling). Overall lists each group's best next step, affordable first.
  - Slot tracks: what you wear now, then every step above it (each does more and costs more), so you can skip ahead;
    the best value you can afford is starred.
  - Each step says what it replaces, what it costs, what you can sell from that slot to pay for it, and whether your
    cash (coins and platinum tokens) covers it.
  - Mains buy the finished item; parts and crafting only when the item can't be bought (no more "buy 9 infernal
    plates").
  - Untradeables with a Dismantle option (faceguard, ornament kits, godswords) are dismantled and their parts sold,
    not alched. Dataset v5 reads the option from the Wiki.
  - Bank placeholders and fillers no longer count as items you own.
  - Turning the plugin on while logged in now reads your levels, account type and items at once (it used to wait for
    a login, so the Sell tab stayed empty).
  - Sell tab: most valuable first, with what each brings in and a total.
  - Monsters: target sets per content (bosses: Bossing, Raids, Wilderness bosses; non-boss: General and Slayer), the
    styles each can be hit with, and a chosen phase for multi-phase bosses (Verzik phase 3, Tekton, Vet'ion).
  - Tool tracks start above your best tool for the skill on any ladder (a dragon axe means no bronze felling axe).

- Phase 0: project structure in Plugin Hub layout (plugin at the repo root, `build=standard`, BSD-2 licence), separate
  Kotlin Wiki pipeline in `pipeline/` (throttled, cached), dataset v1 with stats and item flags for 5,318 equippable
  items, plugin that lists the gear you own (bank, inventory, worn) by slot, test guarding against Hub-forbidden APIs.
- Plan covers main and ironman accounts (all modes) and a community release on the Plugin Hub.
- Phase 1: dataset v2 (4,997 items; Leagues, Deadman, LMS, minigame and Echo copies removed).
  - Equip requirements from item pages, the skills' level-up tables, base items and a self-checking metal-tier rule.
  - Quests tied to items.
  - Where items come from: drops with chances, shops with prices, recipes.
  - 40 progression ladders: guide tiers plus 507 recommended-equipment tables combined by a Bradley–Terry fit; tool
    ladders for pickaxes, axes, felling axes and harpoons.
  - Curated tags: sets, slayer and undead gear, target-specific weapons, teleports, skilling outfits, special-attack
    weapons.
  - The pipeline checks itself and refuses to write a dataset that fails.
  - The plugin reads all of it in 62 ms using about 2 MB of heap.
- Phase 2: the engine.
  - Reads your account mode (main and every ironman mode; a setting can override it) and your real levels. It
    forgets both at the login screen.
  - Gives every item its purposes (combat style, melee attack style, prayer, tank, special attack, tool, outfit) and
    tags it with its place on a ladder, e.g. "Melee (slash) · Weapon · Mid 19/25". Items no ladder lists get an
    estimated tier.
  - Lists items made redundant by better ones you own and can wear, with the reason and how to get rid of them: GE
    for mains; alch or shop for ironmen; group storage for group ironmen; drop or store for untradeables. Items still
    needed to build something better are kept.
  - New curated tags: `charged` (an item that uses charges never retires a charge-free one) and `infernal`. Bronze and
    iron pickaxes are now on the pickaxe ladder.
  - The panel shows tiers and a "Could get rid of" list (the full UI comes in Phase 4).
  - Fixture banks (early, mid, late, skiller) are tested on every account mode. A 1,000-item bank is analysed in
    16 ms, and the dataset plus the engine use about 2.3 MB.
- Phase 3: upgrades with their full path and cost.
  - Dataset v3: high-alch values, 404 monsters (drop sources plus 6 reference monsters), recipe material ids, outfit
    XP flags. Gauntlet and Echo copies and Echo-boss drops are filtered out.
  - DPS model ported from the Wiki DPS calculator's formulas: melee, ranged (ammo must fit: arrow tiers per bow,
    bolts, javelins), magic (autocast spells by level, powered staves' built-in spells), void, the best potion and
    the best prayer you have unlocked.
  - Your best owned setup and its DPS per style, averaged over the reference monsters.
  - Upgrades per style and per skill, ranked by gain per million gp (mains) or per hour (ironmen):
    - mains: sell what the upgrade makes redundant (after GE tax, or alch when it pays more), then buy, use a coin
      shop, or buy the missing part and make it;
    - ironmen: expected kills × time per kill, coin shops, or recipes from parts you can get;
    - ammo and thrown weapons are priced per stack; identical items appear once; untradeable items with no known
      source are skipped.
  - Tools: one suggestion per ladder (the best you can use); outfits by XP % per piece.
  - Prices are RuneLite's own Wiki prices, read at most every 15 minutes; prayer unlocks are read from varbits (the
    Piety one is an assumption still to check in game).
  - A 1,000-item bank with upgrades is analysed in about 22 ms (main) and 15 ms (ironman).
  - DPS is checked against hand-worked cases, not yet side by side with the live calculator on 20 setups.
- Phase 4: the interface.
  - Side panel in four tabs: Upgrades (best setups, then ranked upgrade paths), Sell / Clear out (with Keep buttons
    and your keep-list), Unlocks (point-shop, minigame and untradeable upgrades and what they need), Gear (tiers).
  - Bank marks while the bank is open: tier letters (E, M, L, X) and a red corner on gear you could get rid of; each
    can be switched off.
  - Settings: a budget for mains and a time limit for ironmen, both applied before ranking; a keep-list.
  - Optional live prices from prices.runescape.wiki (off by default, with a warning when you switch it on): instant
    buy and sell prices and daily volume, at most every 5 minutes while the panel is open; slow sales are marked.
  - Quest hints: quests tied to an upgrade that you haven't finished come first in its path.
  - DPS checked against 22 cases from the Wiki DPS calculator's own test suite, all exact. Added Osmumten's fang
    (hits 15–85% of the max, accuracy rolled twice) and elite void's +5% magic damage.
  - Piety detection confirmed against the game's own client script.
- Release preparation: Plugin Hub icon, a README for the Hub listing, a Hub rules self-review and a release guide
  (docs/RELEASE.md).
- Data refresh: the pipeline now prints what a refresh changed (items added, removed and changed; ladders, monsters),
  and `--summary <file>` writes it as the text of the Plugin Hub update PR.
