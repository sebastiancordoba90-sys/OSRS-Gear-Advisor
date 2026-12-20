# Releasing Gear Advisor and keeping it fresh

The Plugin Hub builds plugins from a **public** GitHub repository at a commit you name. Releasing is a PR to
[runelite/plugin-hub](https://github.com/runelite/plugin-hub); every update after it is another one-line PR.

## 1. Check it in game (needs your account)

```
set JAVA_HOME=%LOCALAPPDATA%\TitanTools\jdk\jdk-17.0.21.1+2
gradlew run
```

This starts a RuneLite developer client with Gear Advisor loaded. Log in, then:

- [ ] Open the bank once. The panel shows your account mode and gear count; the status line says "RuneLite Wiki prices".
- [ ] Turn the plugin on while already logged in: within a second the panel knows your levels (no "Waiting for your
  levels").
- [ ] **Upgrades → Combat → All:** three setups with item icons and DPS, the best starred; one pick per style,
  affordable ones first; your cash at the top.
- [ ] Type *zul* in the search: Zulrah appears (tagged boss); pick it. Melee says *can't hit it*; the hint reads "DPS
  judged against Zulrah". Clear the search (×): back to the averaged set. Against = Monsters: Zulrah no longer matches.
- [ ] **Melee:** the equipment grid shows your worn icons, arrows on slots with an upgrade; click a slot: "Now: X", the
  steps above it climbing in gain and cost, one ★, "You can sell for this slot" with bank tabs, and *Find these in your
  bank*. Piety only after Knight Waves (hover the DPS).
- [ ] A bank placeholder (0 of an item) is not treated as owned; untradeables (faceguard, defenders) never appear in
  Sell or in a slot's sales.
- [ ] Search *the doom*, *maggot*, *vard*: each boss is found. Pick Doom of Mokhaiotl: the hint names the Wiki tables
  (Ranged, Melee punish); Magic has no steps; each Ranged step says *Wiki's best* or *Wiki tier n of m vs Doom*.
  No ornamented item (*(or)*, *(o)*) anywhere.
- [ ] **Magic** with a purging staff and a trident against Doom: the purging staff is in the setup. *Casting* → Powered
  staves: the trident instead.
- [ ] Type *Dragons*: an anti-dragon shield is never in Sell; hybrid boots and gloves (Avernic treads (max), Barrows
  gloves) are never replaced by climbing boots or Shayzien gloves.
- [ ] A worn item stays in its slot (Oathplate legs vs the Maggot King), not an empty slot.
- [ ] **Skilling:** pick a skill; tools above your best one only. Pick an activity (Woodcutting → XP (felling axe)):
  the plain axe track goes, the felling axe and outfit stay.
  Paths read correctly: sales after tax, buys, "made from your …".
- [ ] **Sell:** press **Keep** on one item. It moves to "Your keep-list", and the setting "Items to keep" lists it.
  **Remove** brings it back.
- [ ] **Earned in game:** point-shop and untradeable items, with what they need, after the buyable steps.
- [ ] **Gear:** greyed and unclickable until the bank opens; then icons, most valuable first (or by slot), the kind and
  name filters narrow it; hover shows value, progression place and bank tab; a click scrolls the bank to the item
  (switch to its tab if it's in another one).
- [ ] **Find:** press Find on a Sell item, open the bank: the rest is dimmed, it has a yellow frame, the yellow bar
  names its tab, and it really is in that tab. **Stop** brings the bank back. With *Frame gear you could sell* on, the
  Sell items get a red frame.
- [ ] Settings: a budget shortens the Upgrades lists. Live prices: RuneLite asks to confirm; after confirming, the
  status line says "live Wiki prices, 0 min old" once the panel has been open a moment.
- [ ] Quests: an upgrade tied to a quest you haven't done starts with "Quest … (not done; may be needed)".
- [ ] Log out and into another account (or set Account mode to an ironman mode): ironman paths show kills and hours,
  never GE buys; the Sell tab is called "Clear out".
- [ ] Turn the plugin off and on: no errors in the client log.

Take 2 or 3 screenshots (the Upgrades tab, the Sell tab, the bank with marks) for the README.

## 2. Release

1. Add the screenshots to the README (an `images/` folder works).
2. Run both test suites (`gradlew build`, `gradlew -p pipeline test`) and push.
3. Make the repository public (GitHub → Settings → Danger zone → Change visibility).
4. Fork runelite/plugin-hub and add one file, `plugins/gear-advisor`:
   ```
   repository=https://github.com/sebastiancordoba90-sys/OSRS-Gear-Advisor.git
   commit=<full 40-character hash of the commit to release>
   ```
5. Open the PR. The Hub's CI builds the plugin with its own Gradle file (`build=standard`) and a reviewer checks it.
   Expect questions about network use: the only request is the optional live price mode, behind RuneLite's warning
   dialog, to prices.runescape.wiki with a User-Agent that names the plugin.

### Hub rules self-review (done for 0.1.0)

| Rule | How it's met |
|---|---|
| No third-party runtime jars | Only `compileOnly` RuneLite; jar 300 KB |
| Injected HTTP and JSON clients | `OkHttpClient` and `Gson` are injected; `HubRulesTest` fails the build on `new OkHttpClient`/`new Gson` |
| No reflection, file writes, `Thread.sleep`, processes, `System.getenv` | Scanned by `HubRulesTest` |
| Third-party network only with a warning | Live prices: off by default, `warning=` on the setting |
| No automation | The plugin only reads items, stats, varbits and quest states; no menu, click or key actions |
| Client thread for game state | Item ids canonicalised in the event; prices, varbits and quests read in one `clientThread.invokeLater`; everything else off it |
| Clean shutdown | Panel and overlay removed, pending work cancelled, dataset released |
| Licence and icon | BSD-2 `LICENSE` (Wiki data under CC BY-NC-SA, credited); `icon.png` 48×72 |

## 3. Refresh the Wiki data (after release)

One command, then one PR:

```
gradlew -p pipeline run --args="build --summary build/refresh.md"
gradlew build
```

- The pipeline reads the Wiki through its 7-day cache (add `--refresh` to skip it), checks itself and refuses to write a
  dataset that fails (item count down more than 5%, missing well-known items, curated rows that match nothing).
- It prints **what changed** (items added, removed and changed; ladder and monster counts) and writes the same
  Markdown to `build/refresh.md`.
- If the build is green: commit the new `dataset.json`, push, and open a plugin-hub PR that changes only the
  `commit=` line, with `build/refresh.md` as its description.
