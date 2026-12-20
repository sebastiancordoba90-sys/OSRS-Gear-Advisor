package gearadvisor.pipeline

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import kotlin.system.exitProcess

private const val USAGE = """Usage: gradlew -p pipeline run --args="build [--refresh] [--out <path>]"
  build      read the Wiki (through the 7-day cache) and write the dataset the plugin bundles
  --refresh  ignore cached Wiki responses"""

fun main(args: Array<String>) {
    val cmd = args.firstOrNull()
    if (cmd != "build") { println(USAGE); exitProcess(if (cmd == null || cmd == "help") 0 else 2) }
    val refresh = "--refresh" in args
    val out = Path.of(args.getOrNull(args.indexOf("--out") + 1)?.takeIf { "--out" in args } ?: "src/main/resources/com/gearadvisor/dataset.json")

    val t0 = System.nanoTime()
    val wiki = WikiClient(Path.of(System.getProperty("gearadvisor.cache", "pipeline/build/wiki-cache")), refresh = refresh)
    val bonuses = wiki.bucket("infobox_bonuses", BONUS_FIELDS)
    val items = wiki.bucket("infobox_item", ITEM_FIELDS)
    val joined = join(bonuses, items)
    writeDataset(out, joined)

    val secs = (System.nanoTime() - t0) / 1e9
    println("Wiki rows: ${bonuses.size} bonuses, ${items.size} items; ${wiki.requests} network requests")
    println("Wrote ${joined.size} equippable items to $out (${Files.size(out) / 1024} KiB) in ${"%.1f".format(secs)} s")
    println(joined.groupingBy { it.slot }.eachCount().toSortedMap().entries.joinToString("  ") { "${it.key} ${it.value}" })
}

/** One item per line so a Wiki change shows up as a readable diff in git. */
fun writeDataset(out: Path, items: List<Item>) {
    val json = Json { encodeDefaults = false }
    Files.createDirectories(out.toAbsolutePath().parent)
    val tmp = out.resolveSibling(out.fileName.toString() + ".tmp")
    Files.newBufferedWriter(tmp).use { w ->
        w.write("{\"version\":$DATASET_VERSION,\"generated\":\"${LocalDate.now()}\",")
        w.write("\"source\":\"oldschool.runescape.wiki (CC BY-NC-SA 3.0)\",\"count\":${items.size},\"items\":[\n")
        items.forEachIndexed { i, item ->
            w.write(json.encodeToString(item))
            w.write(if (i < items.size - 1) ",\n" else "\n")
        }
        w.write("]}\n")
    }
    Files.move(tmp, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
}
