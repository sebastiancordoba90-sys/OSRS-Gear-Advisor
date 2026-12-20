package gearadvisor.pipeline

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

@Serializable
data class Tool(
    val skill: String, val tool: String, val match: String, val exclude: String? = null, val wiki: String,
    /** Pages that need level 1, which the Wiki leaves unstated (bronze and iron tools). */
    val level1: List<String> = emptyList(),
)

@Serializable
data class Outfit(
    val skill: String, val name: String, val wiki: String,
    val pieces: List<String> = emptyList(), val match: List<String> = emptyList(),
    /** The standard skilling-outfit XP bonus: 0.4% hat, 0.8% top, 0.6% legs, 0.2% boots, plus 0.5% for the set. */
    val xp: Boolean = false,
)

@Serializable
data class Skilling(val tools: List<Tool>, val outfits: List<Outfit>)

@Serializable
data class EffectTag(val tag: String, val wiki: String, val match: List<String>)

@Serializable
data class Effects(val tags: List<EffectTag>)

@Serializable
data class MetalRule(
    val wiki: String,
    @kotlinx.serialization.SerialName("metal_tiers") val tiers: Map<String, Int>,
    @kotlinx.serialization.SerialName("armour_types") val armourTypes: List<String>,
    @kotlinx.serialization.SerialName("weapon_types") val weaponTypes: List<String>,
)

fun loadMetalRule(dir: Path) = curatedJson.decodeFromString<MetalRule>(Files.readString(dir.resolve("requirements.json")))

/**
 * What the metal-tier rule says an item needs, or null when the rule doesn't cover it. The page must be exactly
 * "<metal> <type>", optionally followed by variant suffixes such as " (g)" or " (h1)".
 */
fun MetalRule.requirementFor(item: Item): Pair<String, Int>? {
    fun alt(xs: Collection<String>) = xs.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    val m = Regex("""^(${alt(tiers.keys)}) (${alt(armourTypes + weaponTypes)})(\s*\([^()]*\))*$""", RegexOption.IGNORE_CASE)
        .find(item.page) ?: return null
    val metal = tiers.keys.first { it.equals(m.groupValues[1], ignoreCase = true) }
    val type = m.groupValues[2].lowercase()
    val skill = if (weaponTypes.any { it.equals(type, true) }) "Attack" else "Defence"
    return skill to tiers.getValue(metal)
}

/** Agreement of the rule with pages that state a requirement, and how many gaps it filled (only when it agrees >= 90%). */
data class MetalReport(val checked: Int, val agreed: Int, val filled: Int, val disagreements: List<String>)

fun applyMetalRule(items: List<Item>, reqs: MutableMap<String, Map<String, Int>>, rule: MetalRule): MetalReport {
    val families = items.groupBy { it.page }.mapValues { it.value.first() }
    var checked = 0
    var agreed = 0
    val disagree = mutableListOf<String>()
    for ((page, item) in families) {
        val (skill, level) = rule.requirementFor(item) ?: continue
        val stated = reqs[page]?.get(skill) ?: continue
        checked++
        if (stated == level) agreed++ else disagree += "$page: page says $skill $stated, rule says $level"
    }
    var filled = 0
    if (checked == 0 || agreed * 10 >= checked * 9) {
        for ((page, item) in families) {
            if (reqs.containsKey(page)) continue
            val (skill, level) = rule.requirementFor(item) ?: continue
            reqs[page] = mapOf(skill to level)
            filled++
        }
    }
    return MetalReport(checked, agreed, filled, disagree)
}

private val curatedJson = Json { ignoreUnknownKeys = true }

fun loadSkilling(dir: Path) = curatedJson.decodeFromString<Skilling>(Files.readString(dir.resolve("skilling.json")))
fun loadEffects(dir: Path) = curatedJson.decodeFromString<Effects>(Files.readString(dir.resolve("effects.json")))

/** What the curated tables add to the dataset: tags per page and the skilling tool ladders. */
class CuratedResult(val tags: Map<String, Set<String>>, val ladders: List<Ladder>, val problems: List<String>)

/**
 * Applies the curated tables to the dataset's pages. Every exact page and every pattern must match at least one page;
 * anything that doesn't is reported in [CuratedResult.problems] (the pipeline stops on problems).
 */
fun applyCurated(items: List<Item>, reqs: Map<String, Map<String, Int>>, skilling: Skilling, effects: Effects): CuratedResult {
    val pages = items.map { it.page }.distinct()
    val byLower = pages.associateBy { it.lowercase() }
    val tags = HashMap<String, MutableSet<String>>()
    val problems = mutableListOf<String>()
    fun tag(page: String, t: String) { tags.getOrPut(page) { sortedSetOf() } += t }
    fun matching(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).let { r -> pages.filter { r.containsMatchIn(it) } }

    for (e in effects.tags) for (p in e.match) {
        val hit = matching(p)
        if (hit.isEmpty()) problems += "effects.json ${e.tag}: pattern '$p' matches no item"
        hit.forEach { tag(it, e.tag) }
    }
    for (o in skilling.outfits) {
        val t = "outfit:${o.skill}"
        fun tagPiece(page: String) { tag(page, t); if (o.xp) tag(page, "xp:${o.skill}") }
        for (piece in o.pieces) byLower[piece.lowercase()]?.let { tagPiece(it) } ?: run { problems += "skilling.json ${o.name}: no item '$piece'" }
        for (p in o.match) matching(p).ifEmpty { problems += "skilling.json ${o.name}: pattern '$p' matches no item"; emptyList() }.forEach { tagPiece(it) }
    }
    val ladders = skilling.tools.mapNotNull { tool ->
        val ex = tool.exclude?.let { Regex(it, RegexOption.IGNORE_CASE) }
        val ranked = matching(tool.match).filter { ex?.containsMatchIn(it) != true }
            .mapNotNull { pg -> (reqs[pg]?.get(tool.skill) ?: if (pg in tool.level1) 1 else null)?.let { pg to it } }
            .sortedWith(compareBy({ it.second }, { it.first }))
        tool.level1.filter { it !in pages }.forEach { problems += "skilling.json tool ${tool.tool}: no item '$it'" }
        if (ranked.isEmpty()) { problems += "skilling.json tool ${tool.tool}: no matching item with a ${tool.skill} requirement"; null }
        else {
            ranked.forEach { tag(it.first, "tool:${tool.skill}") }
            Ladder("skill:${tool.skill}/${tool.tool}", ranked.map { it.first }, ranked.map { null })
        }
    }
    return CuratedResult(tags, ladders, problems)
}
