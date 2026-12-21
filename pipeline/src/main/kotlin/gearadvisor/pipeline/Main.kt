package gearadvisor.pipeline

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import kotlin.system.exitProcess

private const val USAGE = """Usage: gradlew -p pipeline run --args="build [--refresh] [--out <path>] [--summary <path>]"
  build      read the Wiki (through the 7-day cache) and write the dataset the plugin bundles
  --refresh  ignore cached Wiki responses
  --summary  also write what changed (Markdown) to this file, for the Plugin Hub update PR"""

/** Item pages whose infobox options include Dismantle. */
const val BOSS_SEARCH = "incategory:Bosses"
const val DISMANTLE_SEARCH = """insource:"Dismantle" insource:/options[0-9]* *= *[^|}]*Dismantle/"""

private val GUIDES = mapOf(
    "melee" to "Guide:Melee Gear Progression",
    "ranged" to "Guide:Ranged Gear Progression",
    "magic" to "Guide:Magic Gear Progression",
)

fun main(args: Array<String>) {
    val cmd = args.firstOrNull()
    if (cmd != "build") { println(USAGE); exitProcess(if (cmd == null || cmd == "help") 0 else 2) }
    val refresh = "--refresh" in args
    val out = Path.of(args.getOrNull(args.indexOf("--out") + 1)?.takeIf { "--out" in args } ?: "src/main/resources/com/gearadvisor/dataset.json")
    val t0 = System.nanoTime()
    val wiki = WikiClient(Path.of(System.getProperty("gearadvisor.cache", "pipeline/build/wiki-cache")), refresh = refresh)

    // 1. Items and their stats
    val itemRows = wiki.bucket("infobox_item", ITEM_FIELDS)
    val base = join(wiki.bucket("infobox_bonuses", BONUS_FIELDS), itemRows)
    val idByName = materialIds(itemRows)
    val pages = base.map { it.page }.distinct()
    val byName = HashMap<String, String>()
    base.forEach { byName.putIfAbsent(it.page.lowercase(), it.page) }
    base.forEach { byName.putIfAbsent(it.name.lowercase(), it.page) }
    val resolve = { name: String -> byName[name.lowercase()] }
    step(t0, wiki, "items", "${base.size} items on ${pages.size} pages")

    // 2. Requirements and quests from each page's lead
    val questNames = wiki.bucket("quest", listOf("page_name")).mapNotNull { it.text("page_name") }.toSet()
    val leads = wiki.leads(pages)
    val reqs: MutableMap<String, Map<String, Int>> = leads.mapValues { parseRequirements(it.value) }.filterValues { it.isNotEmpty() }.toMutableMap()
    val quests = leads.mapValues { relatedQuests(it.value, questNames) }.filterValues { it.isNotEmpty() }
    val fromLeads = reqs.size
    val tables = LEVEL_TABLE_SKILLS.flatMap { s -> wiki.wikitext("$s/Level up table")?.let { parseLevelTable(s, it) }.orEmpty() }
    val filled = fillRequirements(pages, leads, reqs, tables, wiki.canonical(tables.map { it.target }), base.associate { it.page to it.slot })
    val metal = applyMetalRule(base, reqs, loadMetalRule(Path.of("pipeline/curated")))
    step(t0, wiki, "leads", "${leads.size}/${pages.size} leads: requirements from leads $fromLeads, level tables ${filled.fromTables} " +
        "direct + ${filled.fromSets} via sets, base items ${filled.fromBase}, metal rule ${metal.filled} " +
        "(agrees with ${metal.agreed}/${metal.checked} stated pages); ${quests.size} with quests")
    if (metal.disagreements.isNotEmpty()) println("         metal rule disagrees: " + metal.disagreements.take(12).joinToString("; "))

    // 3. Where items come from
    val drops = withRewards(dropSources(wiki.bucket("dropsline", listOf("page_name", "item_name", "drop_json")))
        .mapValues { (_, l) -> l.filter { s -> s.from == null || !OTHER_MODE.containsMatchIn(s.from) } })
    val shops = withDiaryRewards(shopSources(wiki.bucket("storeline", listOf("page_name", "sold_by", "sold_item", "store_currency", "sold_item_json"))))
    val makes = makeSources(wiki.bucket("recipe", listOf("page_name", "production_json")))
    // pages whose infobox offers "Dismantle" (faceguard, godswords, ornament kits): the parts can be sold instead
    val dismantle = wiki.searchTitles(DISMANTLE_SEARCH)
    step(t0, wiki, "sources", "${drops.size} dropped, ${shops.size} sold, ${makes.size} made item names; ${dismantle.size} pages can be dismantled")

    // 4. Progression ladders
    val placements = GUIDES.flatMap { (style, title) -> parseGuide(style, wiki.wikitext(title) ?: error("missing $title"), resolve) }
    val (recVotes, unresolved) = recommendedVotes(wiki.bucket("recommended_equipment", listOf("page_name", "json")), resolve)
    val family = base.groupBy { it.page }.mapValues { it.value.first() }
    fun fits(style: String, slot: String, page: String) = family[page]?.let { fitsLadder(it, style, slot) } ?: false
    val fitPlacements = placements.filter { fits(it.style, it.slot, it.page) }
    val votes = (guideVotes(fitPlacements) + recVotes).filter { fits(it.style, it.slot, it.better) && fits(it.style, it.slot, it.worse) }
    val ladders = buildLadders(votes, fitPlacements)
    val curated = applyCurated(base, reqs, loadSkilling(Path.of("pipeline/curated")), loadEffects(Path.of("pipeline/curated")))
    val special = ladders.filter { it.key.endsWith("/special") }.flatMap { it.pages }.toSet()
    step(t0, wiki, "ladders", "${fitPlacements.size}/${placements.size} guide placements and ${votes.size}/${recVotes.size + guideVotes(placements).size} " +
        "votes fit their style and slot ($unresolved names not matched), ${ladders.size + curated.ladders.size} ladders")

    // 5. Assemble
    val specials = parseSpecials(wiki.wikitext("Special attacks").orEmpty())
    val items = base.map { item ->
        val src = pickSources(
            drops[item.name] ?: drops[item.page].orEmpty(),
            shops[item.name] ?: shops[item.page].orEmpty(),
            makes[item.name] ?: makes[item.page].orEmpty(),
        )
        val tags = (curated.tags[item.page].orEmpty() + (if (item.page in special) setOf("special") else emptySet()) +
            listOfNotNull(diaryTier(item.name)?.let { "diary:$it" })).sorted()
        val withIds = src.map { s -> s.copy(mats = s.mats?.map { m -> m.copy(id = idByName[m.n.lowercase()]) }) }
        item.copy(
            req = reqs[item.page], quests = quests[item.page],
            src = withIds.ifEmpty { null }, tags = tags.ifEmpty { null },
            dis = item.page in dismantle && withIds.any { it.t == "make" },
            spe = (specials[item.name] ?: specials[item.page])?.energy?.takeIf { item.slot == "weapon" || item.slot == "2h" },
            spt = (specials[item.name] ?: specials[item.page])?.text?.takeIf { item.slot == "weapon" || item.slot == "2h" },
        )
    }
    println("  specials       ${specials.size} on the Wiki's page; ${items.count { it.spe != null }} items carry one")
    val allLadders = ladders + curated.ladders

    // 6. Monsters: the reference set for DPS, and every monster a kept drop source names (ironman time to kill)
    val table = loadMonsterTable(Path.of("pipeline/curated"))
    // every boss too, so the panel's search finds each one as a boss (Vardorvis, Doom of Mokhaiotl, ...)
    val bosses = wiki.searchTitles(BOSS_SEARCH)
    val wanted = items.flatMap { it.src.orEmpty() }.filter { it.t == "drop" }.mapNotNull { it.from }.toSet() + table.all +
        bosses
    val monsters = pickMonsters(wiki.bucket("infobox_monster", MONSTER_FIELDS), wanted, table, bosses)
    // the item a table names: that exact name, else its page's working version (not damaged, broken or uncharged)
    val worn = Regex("""\((damaged|broken|uncharged|inactive|empty|deadman)\)""", RegexOption.IGNORE_CASE)
    val idOfPage = items.groupBy { it.page }.mapValues { (_, l) -> (l.firstOrNull { !worn.containsMatchIn(it.name) } ?: l.first()).id }
    // A link straight to a damaged or uncharged copy still means the working item on the same page.
    val idOfName = items.groupBy { it.name.lowercase() }.mapValues { (_, l) ->
        l.first().let { if (worn.containsMatchIn(it.name)) idOfPage[it.page] ?: it.id else it.id } }
    val recs = monsterRecs(wiki.bucket("recommended_equipment", listOf("page_name", "json")),
        { n -> idOfName[n.lowercase()] ?: resolve(n)?.let { idOfPage[it] } }, monsters.map { it.name }.toSet())
    println("         ${recs.size} recommended-equipment tables for ${recs.map { it.m }.distinct().size} monsters; " +
        "${monsters.count { it.weak != null }} monsters with an elemental weakness")
    step(t0, wiki, "monsters", "${monsters.size} monsters (${monsters.count { it.boss }} bosses) for ${wanted.size} names; focus sets " +
        table.focus.entries.joinToString { (f, l) -> "$f ${monsters.count { f in it.focus.orEmpty() }}/${l.size}" })

    val problems = curated.problems + check(items, allLadders, previousCount(out)) +
        table.all.filter { r -> monsters.none { it.name == r } }.map { "monsters.json: no infobox_monster row for '$it'" } +
        table.styles.keys.filter { it !in table.all }.map { "monsters.json: styles given for '$it', which no focus lists" }
    report(items, allLadders)
    if (problems.isNotEmpty()) {
        System.err.println("\nNot written: ${problems.size} problem(s)\n  " + problems.joinToString("\n  "))
        exitProcess(1)
    }
    val before = if (Files.exists(out)) Files.readAllLines(out) else emptyList()
    writeDataset(out, items, allLadders, monsters, recs)
    step(t0, wiki, "written", "$out (${Files.size(out) / 1024} KiB)")
    val diff = datasetDiff(before, Files.readAllLines(out)).summary()
    println("\nWhat changed:\n$diff")
    args.getOrNull(args.indexOf("--summary") + 1)?.takeIf { "--summary" in args }?.let {
        val file = Path.of(it)
        file.toAbsolutePath().parent?.let { dir -> Files.createDirectories(dir) }
        Files.writeString(file, "Dataset refresh (${items.size} items)\n\n$diff")
    }
}

private fun step(t0: Long, wiki: WikiClient, name: String, what: String) =
    println("%-8s %6.1f s  %3d req  %s".format(name, (System.nanoTime() - t0) / 1e9, wiki.requests, what))

/** The item count of the dataset being replaced, if it has the same format version (a new version may filter differently). */
private fun previousCount(out: Path): Int? {
    if (!Files.exists(out)) return null
    val header = Files.newBufferedReader(out).use { it.readLine() ?: "" }
    if (Regex(""""version":(\d+)""").find(header)?.groupValues?.get(1)?.toInt() != DATASET_VERSION) return null
    return Regex(""""count":(\d+)""").find(header)?.groupValues?.get(1)?.toInt()
}

/** Invariants the dataset must meet before it replaces the old one. */
fun check(items: List<Item>, ladders: List<Ladder>, previous: Int?): List<String> {
    val p = mutableListOf<String>()
    items.groupBy { it.id }.filterValues { it.size > 1 }.keys.take(5).forEach { p += "duplicate id $it" }
    if (previous != null && items.size < previous * 0.95) p += "item count fell from $previous to ${items.size}"
    val byName = items.associateBy { it.name }
    fun expect(name: String, what: String, test: (Item) -> Boolean) {
        val it = byName[name]
        if (it == null) p += "missing $name"
        else if (!test(it)) p += "$name: expected $what; got req=${it.req} tradeable=${it.tradeable} src=${it.src?.size}"
    }
    expect("Abyssal whip", "Attack 70, slash 82") { it.req?.get("Attack") == 70 && it.atk[1] == 82 }
    expect("Armadyl chestplate", "Defence 70 and Ranged 70") { it.req?.get("Defence") == 70 && it.req["Ranged"] == 70 }
    expect("Dragon defender", "Defence 60") { it.req?.get("Defence") == 60 }
    expect("Barrows gloves", "untradeable") { !it.tradeable }
    expect("Rune scimitar", "a shop source") { it.src?.any { s -> s.t == "shop" } == true }
    expect("Neitiznot faceguard", "a Dismantle option") { it.dis }
    expect("Abyssal whip", "dropped by Abyssal demon") { it.src?.any { s -> s.t == "drop" && s.from == "Abyssal demon" } == true }
    val melee = ladders.find { it.key == "melee/weapon" }
    if (melee == null || "Abyssal whip" !in melee.pages) p += "melee/weapon ladder missing or has no Abyssal whip"
    else if (melee.pages.indexOf("Abyssal whip") < melee.pages.indexOf("Rune scimitar")) p += "melee/weapon ranks Rune scimitar above Abyssal whip"
    return p
}

private fun report(items: List<Item>, ladders: List<Ladder>) {
    val combat = items.filter { i -> (i.atk + i.def).any { it > 0 } || i.str > 0 || i.rstr > 0 }
    fun pct(n: Int, of: Int) = "%d/%d (%.0f%%)".format(n, of, 100.0 * n / of.coerceAtLeast(1))
    println("\nCoverage")
    println("  requirements   ${pct(combat.count { it.req != null }, combat.size)} items with combat stats; ${pct(items.count { it.req != null }, items.size)} overall")
    val strongNoReq = combat.filter { it.req == null && it.tradeable }
        .sortedByDescending { i -> (i.atk + i.def).sum() + i.str + i.rstr }.map { it.page }.distinct().take(25)
    println("  strongest tradeable items with no requirement found (check these by hand):\n    " + strongNoReq.joinToString("; "))
    println("  sources        ${pct(items.count { it.src != null }, items.size)}  (tradeable ${pct(items.count { it.tradeable && it.src != null }, items.count { it.tradeable })})")
    println("  tagged         ${items.count { it.tags != null }}")
    val laddered = ladders.flatMap { it.pages }.toSet()
    println("  on a ladder    ${pct(items.count { it.page in laddered }, items.size)}")
    println("  ladders        " + ladders.joinToString("  ") { "${it.key} ${it.pages.size}" })
}

/** One item, ladder or monster so a Wiki change shows up as a readable diff in git. */
fun writeDataset(out: Path, items: List<Item>, ladders: List<Ladder>, monsters: List<Monster>, recs: List<Rec> = emptyList()) {
    val json = Json { encodeDefaults = false }
    Files.createDirectories(out.toAbsolutePath().parent)
    val tmp = out.resolveSibling(out.fileName.toString() + ".tmp")
    Files.newBufferedWriter(tmp).use { w ->
        w.write("{\"version\":$DATASET_VERSION,\"generated\":\"${LocalDate.now()}\",")
        w.write("\"source\":\"oldschool.runescape.wiki (CC BY-NC-SA 3.0)\",\"count\":${items.size},\"items\":[\n")
        items.forEachIndexed { i, item -> w.write(json.encodeToString(item)); w.write(if (i < items.size - 1) ",\n" else "\n") }
        w.write("],\"ladders\":[\n")
        ladders.forEachIndexed { i, l -> w.write(json.encodeToString(l)); w.write(if (i < ladders.size - 1) ",\n" else "\n") }
        w.write("],\"monsters\":[\n")
        monsters.forEachIndexed { i, m -> w.write(json.encodeToString(m)); w.write(if (i < monsters.size - 1) ",\n" else "\n") }
        w.write("],\"recs\":[\n")
        recs.forEachIndexed { i, r -> w.write(json.encodeToString(r)); w.write(if (i < recs.size - 1) ",\n" else "\n") }
        w.write("]}\n")
    }
    Files.move(tmp, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
}
