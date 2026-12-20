package gearadvisor.pipeline

/** Skills whose "<Skill>/Level up table" page lists what you can wear or wield at each level. */
val LEVEL_TABLE_SKILLS = listOf("Attack", "Strength", "Defence", "Ranged", "Magic", "Prayer")

/** "At [level] [skill], wear [target]", plus any other levels the same line names ("(with {{SCP|Attack|10}})"). */
data class LevelEntry(val skill: String, val level: Int, val target: String, val extra: Map<String, Int>)

private val BLOCK = Regex("""\|\s*(?:freeplay|members)(\d+)\s*=(.*?)(?=\n\|\s*(?:freeplay|members)(?:\d+|all)\s*=|\n}}|\z)""", RegexOption.DOT_MATCHES_ALL)
private val WEAR_LINE = Regex("""^\*\s*(Wear|Wield|Equip)\b""", RegexOption.IGNORE_CASE)
private val PLINK = Regex("""\{\{\s*plink\s*\|\s*([^|}]+)""", RegexOption.IGNORE_CASE)
private val SCP = Regex("""\{\{\s*SCP\s*\|\s*([A-Za-z]+)\s*\|\s*(\d+)""")
private val PROSE_LINK = Regex("""\[\[([^|\]#]+)(?:#[^|\]]*)?(?:\|[^\]]*)?]]""")

/** Reads one level-up table page. Only "Wear / Wield / Equip" lines count. */
fun parseLevelTable(skill: String, wikitext: String): List<LevelEntry> {
    val out = mutableListOf<LevelEntry>()
    for (block in BLOCK.findAll(wikitext)) {
        val level = block.groupValues[1].toInt()
        for (line in block.groupValues[2].lines().map { it.trim() }) {
            if (!WEAR_LINE.containsMatchIn(line)) continue
            val main = line.substringBefore("(with")
            val extra = SCP.findAll(line.substring(main.length)).mapNotNull { m ->
                SKILLS.firstOrNull { it.equals(m.groupValues[1], true) }?.let { it to m.groupValues[2].toInt() }
            }.toMap()
            PLINK.findAll(main).forEach { out += LevelEntry(skill, level, it.groupValues[1].trim(), extra) }
        }
    }
    return out
}

/** How many item pages each step filled. */
data class FillReport(val fromTables: Int, val fromSets: Int, val fromBase: Int)

/**
 * Fills requirements the item's own lead didn't give, in two careful steps:
 * 1. Level-up tables. A table entry naming the item's page applies directly. An entry naming a set or group page
 *    ("Wear Bandos armour") applies to an item only if the item's own lead links to that page ("part of the
 *    [[Bandos armour]] set"); [canonical] resolves redirects so "adamant armour" matches a link to "adamant equipment".
 *    Entries that name another item never spread to items that merely mention it.
 * 2. Variants: a page like "Black d'hide body (g)" with nothing found takes its base page's requirements.
 * A requirement read from the lead always wins; this only fills gaps.
 */
fun fillRequirements(
    pages: Collection<String>,
    leads: Map<String, String>,
    reqs: MutableMap<String, Map<String, Int>>,
    entries: List<LevelEntry>,
    canonical: Map<String, String>,
    slotOf: Map<String, String> = emptyMap(),
): FillReport {
    // A set page often covers weapons and armour alike ("dragon armour" redirects to "Dragon equipment"), so a set
    // entry only reaches slots its skill makes sense for: Defence for armour, Attack and Strength for weapons and
    // shields (defenders). Ranged, Magic and Prayer entries reach both.
    val weaponish = setOf("weapon", "2h", "shield")
    fun fits(e: LevelEntry, page: String): Boolean {
        val slot = slotOf[page] ?: return true
        return when (e.skill) {
            "Defence" -> slot != "weapon" && slot != "2h" && slot != "ammo"
            "Attack", "Strength" -> slot in weaponish
            else -> true
        }
    }
    val itemPages = pages.map { it.lowercase() }.toSet()
    fun key(name: String) = name.lowercase().replace('_', ' ').trim()
    val byTarget = HashMap<String, MutableList<LevelEntry>>()
    for (e in entries) {
        val names = setOf(key(e.target), key(canonical[e.target] ?: e.target))
        names.forEach { byTarget.getOrPut(it) { mutableListOf() } += e }
    }
    fun merge(into: MutableMap<String, Int>, es: List<LevelEntry>) {
        for (e in es) {
            into[e.skill] = maxOf(into[e.skill] ?: 0, e.level)
            e.extra.forEach { (s, l) -> into[s] = maxOf(into[s] ?: 0, l) }
        }
    }
    var direct = 0
    var sets = 0
    for (page in pages) {
        if (reqs.containsKey(page)) continue
        val found = LinkedHashMap<String, Int>()
        val own = byTarget[key(page)]
        if (own != null) {
            merge(found, own)
            direct++
        } else {
            val links = PROSE_LINK.findAll(leadProse(leads[page] ?: "")).map { key(it.groupValues[1]) }.toSet()
            val viaSets = links.filter { it !in itemPages }.flatMap { byTarget[it].orEmpty() }.filter { fits(it, page) }
            if (viaSets.isNotEmpty()) {
                merge(found, viaSets)
                sets++
            }
        }
        if (found.isNotEmpty()) reqs[page] = found
    }
    var base = 0
    val suffix = Regex("""\s*\([^()]*\)$""")
    for (page in pages) {
        if (reqs.containsKey(page)) continue
        var b = page
        while (suffix.containsMatchIn(b)) {
            b = b.replace(suffix, "")
            val r = reqs[b]
            if (r != null) {
                reqs[page] = r
                base++
                break
            }
        }
    }
    return FillReport(direct, sets, base)
}
