rootProject.name = "osrs-gear-advisor"

// pipeline: Kotlin CLI that reads the OSRS Wiki and writes data/dataset.json (runs on demand, never inside RuneLite)
// plugin:   Java 11 RuneLite plugin that bundles that dataset and analyses your bank
include("pipeline", "plugin")
