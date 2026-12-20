# Gear Advisor (private RuneLite plugin)

Recognises the gear in your bank, tags where each item sits on the gear progression (combat styles and skilling),
recommends upgrades with the full sell/buy chain and its cost, and suggests selling items made redundant by better
ones. Data comes from the OSRS Wiki; prices come from the Wiki price API through RuneLite. The plugin only reads game
state: it never clicks or automates anything. It is not published to the Plugin Hub.

The full design and roadmap: [docs/PLAN.md](docs/PLAN.md).

## Layout

- `pipeline/`: Kotlin CLI that reads the Wiki and writes `data/dataset.json`
- `plugin/`: Java 11 RuneLite plugin that bundles that dataset (gzipped) and analyses your items
- `data/dataset.json`: the current dataset, one item per line, committed so Wiki changes show as diffs

## Build and test

Needs a JDK 17 (the portable Temurin in `%LOCALAPPDATA%\TitanTools\jdk` works).

```
set JAVA_HOME=%LOCALAPPDATA%\TitanTools\jdk\jdk-17.0.21.1+2
gradlew build                              :: compile + all tests (pipeline and plugin)
gradlew :pipeline:run --args="build"       :: refresh data/dataset.json from the Wiki (cached 7 days; add --refresh)
gradlew :plugin:run                        :: start a RuneLite developer client with Gear Advisor loaded
gradlew :plugin:clientJar                  :: build plugin/build/libs/gear-advisor-client.jar (client + plugin)
```

Builds run without a Gradle daemon and with small heaps, so nothing stays in memory afterwards.

## Run

As with Titan Bridge, start the developer client (`gradlew :plugin:run`, or `java -jar gear-advisor-client.jar`), not
the Jagex launcher: the Jagex launcher turns developer mode off. Log in to Jagex accounts from the RuneLite sidebar's
account panel. Open the Gear Advisor panel (the gold shield icon), then open your bank.

## Data and credits

Item data is from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki), licensed CC BY-NC-SA 3.0.
Requests are throttled and cached; the User-Agent carries no personal details.
