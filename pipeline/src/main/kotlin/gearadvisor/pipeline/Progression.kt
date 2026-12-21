package gearadvisor.pipeline

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.math.abs
import kotlin.math.ln

val TIERS = listOf("early", "mid", "late", "end")

/** A ranked ladder for one style and slot, worst first. [tier] is parallel to [pages]; null where nothing places it. */
@Serializable
data class Ladder(val key: String, val pages: List<String>, val tier: List<String?>)

/** One piece of evidence: on some source page, [better] is preferred to [worse] for [style]/[slot]. */
data class Vote(val style: String, val slot: String, val better: String, val worse: String, val weight: Double)

/** An item placed in a guide setup: its tier and how far along the guide's progression it first appears. */
data class Placement(val style: String, val slot: String, val page: String, val tier: Int, val order: Int)

private val GUIDE_SLOT = mapOf(
    "head" to "head", "cape" to "cape", "neck" to "neck", "ammo" to "ammo", "weapon" to "weapon", "torso" to "body",
    "body" to "body", "legs" to "legs", "shield" to "shield", "gloves" to "hands", "hands" to "hands",
    "boots" to "feet", "feet" to "feet", "ring" to "ring", "2h" to "weapon", "special" to "special",
)

/** Dataset slots folded onto ladder slots: two-handed weapons compete with one-handed ones. */
fun ladderSlot(datasetSlot: String) = if (datasetSlot == "2h") "weapon" else datasetSlot

/** How much an item's own stats help each style: melee = best melee attack + strength, ranged = ranged attack + ranged strength, magic = magic attack + magic damage. */
fun styleScores(i: Item): Map<String, Double> = mapOf(
    "melee" to (maxOf(i.atk[0], i.atk[1], i.atk[2]) + i.str).toDouble(),
    "ranged" to (i.atk[4] + i.rstr).toDouble(),
    "magic" to i.atk[3] + i.mdmg * 3,
)

/**
 * Whether an item belongs on the [style]/[slot] ladder: it must be worn in that slot ("special" takes weapons) and its
 * stats must suit the style at least as well as any other style. Weapons must actually help the style. Armour with no
 * offensive stats (rune platebody) suits every style equally, so it can sit on any ladder.
 */
fun fitsLadder(item: Item, style: String, slot: String): Boolean {
    val itemSlot = ladderSlot(item.slot)
    val isWeapon = itemSlot == "weapon"
    if (slot == "special") { if (!isWeapon) return false } else if (itemSlot != slot) return false
    val scores = styleScores(item)
    val mine = scores[style] ?: return true
    if (mine < scores.values.max()) return false
    return !isWeapon || mine > 0
}

/**
 * Reads a "Guide:<Style> Gear Progression" page: each level-2 section is a tier (Early, Mid, Late, End) and each
 * {{Equipment}} block in it is a setup, ordered from weaker to stronger.
 */
fun parseGuide(style: String, wikitext: String, resolve: (String) -> String?): List<Placement> {
    val out = mutableListOf<Placement>()
    var order = 0
    for (section in Regex("""(?m)^==([^=].*?)==\s*$""").split(wikitext).zip(listOf("") + Regex("""(?m)^==([^=].*?)==\s*$""").findAll(wikitext).map { it.groupValues[1] }.toList())) {
        val (body, heading) = section
        val tier = when {
            Regex("early|free", RegexOption.IGNORE_CASE).containsMatchIn(heading) -> 0
            Regex("mid", RegexOption.IGNORE_CASE).containsMatchIn(heading) -> 1
            Regex("late", RegexOption.IGNORE_CASE).containsMatchIn(heading) -> 2
            Regex("end", RegexOption.IGNORE_CASE).containsMatchIn(heading) -> 3
            else -> continue
        }
        for (block in Regex("""\{\{\s*Equipment\b(.*?)\n\}\}""", RegexOption.DOT_MATCHES_ALL).findAll(body)) {
            order++
            for (line in Regex("""\|\s*([a-z0-9]+)\s*=\s*([^\n|]*)""").findAll(block.groupValues[1])) {
                val slot = GUIDE_SLOT[line.groupValues[1].trim()] ?: continue
                for (name in line.groupValues[2].split("/", "<br>", "<br/>", " or ")) {
                    val page = resolve(cleanName(name)) ?: continue
                    out += Placement(style, slot, page, tier, order)
                }
            }
        }
    }
    return out
}

/** Guide placements as votes: an item first placed in a later setup is preferred to one first placed earlier. */
fun guideVotes(placements: List<Placement>, weight: Double = 3.0): List<Vote> {
    val votes = mutableListOf<Vote>()
    for ((key, group) in placements.groupBy { it.style to it.slot }) {
        val first = group.groupBy { it.page }.mapValues { (_, v) -> v.minOf { it.order } }
        for ((a, oa) in first) for ((b, ob) in first) if (oa > ob) votes += Vote(key.first, key.second, a, b, weight)
    }
    return votes
}

/** The style a recommended-equipment table is for, folded onto melee, ranged or magic; null for other tables. */
fun normaliseStyle(style: String?): String? {
    val s = style?.lowercase() ?: return null
    return when {
        Regex("""melee|bulwark|staff of the dead""").containsMatchIn(s) -> "melee"
        Regex("""magic|mage|barrage""").containsMatchIn(s) -> "magic"
        Regex("""ranged?\b|range |crossbow|chinchompa|tbow|bowfa|atlatl""").containsMatchIn(s) -> "ranged"
        else -> null
    }
}

/** Recommended-equipment rows (ordered best first) as votes: each item beats every item listed after it. */
fun recommendedVotes(rows: List<JsonObject>, resolve: (String) -> String?): Pair<List<Vote>, Int> {
    val votes = mutableListOf<Vote>()
    var unresolved = 0
    for (row in rows) {
        val o = runCatching { Json.parseToJsonElement(row.text("json") ?: return@runCatching null).jsonObject }.getOrNull() ?: continue
        val style = normaliseStyle((o["style"] as? JsonPrimitive)?.content) ?: continue
        val table = o["Recommended Equipment"] as? JsonObject ?: continue
        for ((slotKey, list) in table) {
            val slot = GUIDE_SLOT[slotKey] ?: continue
            val pages = (list as? JsonArray)?.mapNotNull { cell ->
                val name = recName((cell as? JsonPrimitive)?.content ?: return@mapNotNull null) ?: return@mapNotNull null
                resolve(name).also { if (it == null) unresolved++ }
            }?.distinct() ?: continue
            for (i in pages.indices) for (j in i + 1 until pages.size) votes += Vote(style, slot, pages[i], pages[j], 1.0)
        }
    }
    return votes to unresolved
}

/**
 * One monster's recommended-equipment table, as its strategy page gives it: the style (melee, ranged, magic), the
 * table's own label when the page has several for a style, and per slot the tiers best first, each a list of item ids
 * that are alternatives ("Slayer helmet (i) / Oathplate helm").
 */
@Serializable
data class Rec(val m: String, val s: String, val l: String? = null, val t: Map<String, List<List<Int>>>)

/** Recommended-equipment tables of the monsters we keep, in page order. */
fun monsterRecs(rows: List<JsonObject>, idOf: (String) -> Int?, monsters: Set<String>): List<Rec> {
    val out = mutableListOf<Rec>()
    for (row in rows) {
        val page = row.text("page_name") ?: continue
        val monster = page.removeSuffix("/Strategies")
        if (monster !in monsters) continue
        val o = runCatching { Json.parseToJsonElement(row.text("json") ?: return@runCatching null).jsonObject }.getOrNull() ?: continue
        val raw = (o["style"] as? JsonPrimitive)?.content
        val style = normaliseStyle(raw) ?: continue
        val table = o["Recommended Equipment"] as? JsonObject ?: continue
        val slots = LinkedHashMap<String, MutableList<List<Int>>>()
        for ((slotKey, list) in table) {
            val slot = GUIDE_SLOT[slotKey] ?: continue   // "special": the spec weapon the Wiki brings
            for (cell in (list as? JsonArray).orEmpty()) {
                val text = (cell as? JsonPrimitive)?.content ?: continue
                val ids = Regex("""\[\[(?!File:)([^|\]]+)(?:\|[^\]]*)?]]""").findAll(text)
                    .mapNotNull { idOf(cleanName(it.groupValues[1])) }.distinct().toList()
                if (ids.isNotEmpty()) slots.getOrPut(slot) { mutableListOf() } += ids
            }
        }
        if (slots.isNotEmpty()) out += Rec(monster, style, raw?.let(::cleanName)?.takeIf { it.isNotBlank() }, slots)
    }
    return out
}

/** The item a recommended-equipment cell names: its last non-file link, else the file name of its icon. */
fun recName(cell: String): String? {
    val links = Regex("""\[\[(?!File:)([^|\]]+)(?:\|[^\]]*)?]]""").findAll(cell).map { it.groupValues[1] }.toList()
    links.lastOrNull()?.let { return cleanName(it) }
    return Regex("""File:([^|\]]+?)\.png""").find(cell)?.groupValues?.get(1)?.let(::cleanName)
}

fun cleanName(s: String) = s.replace(Regex("""\[\[|]]|\{\{[^}]*\}\}|'''|''"""), "").substringBefore('#').trim()

/**
 * Bradley–Terry strengths from weighted pairwise votes (Hunter's MM algorithm), with one virtual win and loss against
 * an average item so items with few votes stay finite and near the middle.
 */
fun bradleyTerry(votes: List<Vote>, iterations: Int = 300): Map<String, Double> {
    val items = votes.flatMap { listOf(it.better, it.worse) }.distinct()
    if (items.isEmpty()) return emptyMap()
    val idx = items.withIndex().associate { it.value to it.index }
    val n = items.size
    val wins = DoubleArray(n) { 1.0 }
    val pair = HashMap<Long, Double>()
    for (v in votes) {
        val a = idx.getValue(v.better); val b = idx.getValue(v.worse)
        wins[a] += v.weight
        val k = if (a < b) a.toLong() * n + b else b.toLong() * n + a
        pair[k] = (pair[k] ?: 0.0) + v.weight
    }
    val opponents = Array(n) { mutableListOf<Pair<Int, Double>>() }
    for ((k, w) in pair) { val a = (k / n).toInt(); val b = (k % n).toInt(); opponents[a] += b to w; opponents[b] += a to w }
    var p = DoubleArray(n) { 1.0 }
    repeat(iterations) {
        val next = DoubleArray(n)
        for (i in 0 until n) {
            var denom = 2.0 / (p[i] + 1.0)                       // the virtual games against an average (strength 1) item
            for ((j, w) in opponents[i]) denom += w / (p[i] + p[j])
            next[i] = wins[i] / denom
        }
        val g = Math.exp(next.sumOf { ln(it) } / n)
        p = DoubleArray(n) { next[it] / g }
    }
    return items.withIndex().associate { it.value to p[it.index] }
}

/**
 * One ladder per style and slot, worst first. Tiers come from the guides; an item the guides don't place takes the tier
 * of the guide-placed item nearest to it in strength.
 */
fun buildLadders(votes: List<Vote>, placements: List<Placement>): List<Ladder> {
    val tierOf = placements.groupBy { Triple(it.style, it.slot, it.page) }.mapValues { (_, v) -> v.minOf { it.tier } }
    return votes.groupBy { it.style to it.slot }.toSortedMap(compareBy({ it.first }, { it.second })).map { (key, vs) ->
        val strength = bradleyTerry(vs)
        val ordered = strength.entries.sortedWith(compareBy({ it.value }, { it.key })).map { it.key }
        val known = ordered.mapNotNull { pg -> tierOf[Triple(key.first, key.second, pg)]?.let { pg to it } }
        val tiers = ordered.map { pg ->
            val t = tierOf[Triple(key.first, key.second, pg)]
                ?: known.minByOrNull { abs(ln(strength.getValue(it.first)) - ln(strength.getValue(pg))) }?.second
            t?.let { TIERS[it] }
        }
        Ladder("${key.first}/${key.second}", ordered, tiers)
    }
}
