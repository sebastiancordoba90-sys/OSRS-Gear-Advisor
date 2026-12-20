# CLAUDE.md: read this first

**Gear Advisor** is a private RuneLite plugin: it recognises the gear the owner has, tags its progression tier, suggests
upgrade chains with costs and flags redundant items to sell. Design, data sources and roadmap: [docs/PLAN.md](docs/PLAN.md).
Inspiration: `../OSRS Market Helper` (Titan); this project shares no code with it.

## Rules for every change

1. **Test before you ship.** `gradlew build` (all tests, about 30 s once warm) must be green before any commit or push.
   New engine behaviour needs a JUnit test with a fixture; new pipeline parsing needs a Kotlin test on recorded rows.
   Commit and push only when the user asks. Branch: `main`. Stage files by name.
2. **Update CHANGELOG.md** for functional changes; update docs/PLAN.md when a decision or phase changes.
3. **Footprint is a feature.** Respect the budgets in docs/PLAN.md section 7: no extra runtime jars in the plugin,
   no polling, no work on the client thread beyond copying item ids, compact data structures, lazy loading.
4. **No automation.** The plugin reads game state only. Never add clicking, typing, menu-invoking or offer handling.
   Never publish to the Plugin Hub unless the user asks.
5. **Be gentle with the Wiki.** All Wiki access goes through `WikiClient` (throttled, cached). Tests never hit the
   network. The User-Agent carries no personal or contact details; never send the user's identity anywhere.
6. **The dataset is a contract.** `pipeline/.../Dataset.kt` and `plugin/.../data/Dataset.java` change together, and
   `DATASET_VERSION`/`Dataset.VERSION` are bumped when fields change meaning.
7. **No clutter.** Scratch output goes to `build/` (ignored) or the session scratchpad; delete test leftovers. Build
   `clientJar` only when the user wants to launch (it is large); it can only be replaced while RuneLite is closed.
8. **Processes.** Stop only processes you started. Never stop the user's RuneLite (`javaw`) or Titan.

## Where things are

| Change | Look in |
|---|---|
| Wiki access, throttle, cache, User-Agent | `pipeline/src/main/kotlin/gearadvisor/pipeline/WikiClient.kt` |
| Bucket queries and JSON quirks (booleans present-as-true) | `Bucket.kt` |
| Dataset fields, joins | `Dataset.kt` (pipeline) and `plugin/src/main/java/com/gearadvisor/data/Dataset.java` |
| Pipeline commands | `Main.kt` |
| Item events, debounce, analysis trigger | `plugin/src/main/java/com/gearadvisor/GearAdvisorPlugin.java` |
| Owned gear grouping | `data/OwnedGear.java` |
| Side panel | `ui/GearPanel.java` |
| Bundling the dataset into the jar | `plugin/build.gradle.kts` (`packDataset`) |

## Tests

```
set JAVA_HOME=%LOCALAPPDATA%\TitanTools\jdk\jdk-17.0.21.1+2
gradlew build                       # everything
gradlew :pipeline:test              # pipeline only (no network)
gradlew :plugin:test                # plugin only; prints dataset load time and heap
```
