package gearadvisor.pipeline

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * One way to obtain an item. [t] is "drop", "shop" or "make".
 * - drop: [from] monster or activity, [p] chance per kill (null when the Wiki gives words like "Rare"), [lvl] its combat level
 * - shop: [from] shop, [gp] price in [cur] (Coins, Tokkul, Marks of grace, ...)
 * - make: [mats] materials, [skills] levels needed
 */
@Serializable
data class Source(
    val t: String,
    val from: String? = null,
    val p: Double? = null,
    val lvl: Int? = null,
    val gp: Int? = null,
    val cur: String? = null,
    val mats: List<Mat>? = null,
    val skills: Map<String, Int>? = null,
)

@Serializable
/** A recipe material: name, quantity, and its item id (for prices and to see whether you own it). */
data class Mat(val n: String, val q: Int = 1, val id: Int? = null)

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

/** "1/512" -> 0.00195, "12/128" -> 0.09375, "Always" -> 1.0; words ("Rare") and unknown formats -> null. */
fun parseRarity(s: String?): Double? {
    if (s == null) return null
    val t = s.replace(",", "").replace("~", "").trim()
    if (t.equals("always", ignoreCase = true)) return 1.0
    val m = Regex("""(\d+(?:\.\d+)?)\s*/\s*(\d+(?:\.\d+)?)""").find(t) ?: return null
    val (a, b) = m.destructured
    return (a.toDouble() / b.toDouble()).takeIf { it > 0 && it <= 1 }
}

private fun JsonObject.inner(key: String): JsonObject? =
    text(key)?.let { runCatching { lenient.parseToJsonElement(it).jsonObject }.getOrNull() }

/**
 * Activity rewards the Wiki has no drop row for, by item: the boss that ends the activity, which always gives it. Without
 * a source these would look unobtainable and never be suggested.
 */
val REWARDS = mapOf("Fire cape" to "TzTok-Jad", "Infernal cape" to "TzKal-Zuk")

/** Achievement diary reward items ("Rada's blessing" 1 to 4) and the diary whose tier (easy to elite) gives each. */
val DIARY_ITEMS = mapOf(
    "Ardougne cloak" to "Ardougne", "Desert amulet" to "Desert", "Falador shield" to "Falador",
    "Fremennik sea boots" to "Fremennik", "Kandarin headgear" to "Kandarin", "Karamja gloves" to "Karamja",
    "Rada's blessing" to "Kourend & Kebos", "Explorer's ring" to "Lumbridge & Draynor", "Morytania legs" to "Morytania",
    "Varrock armour" to "Varrock", "Western banner" to "Western Provinces", "Wilderness sword" to "Wilderness",
)
val DIARY_TIERS = listOf("Easy", "Medium", "Hard", "Elite")

/** The diary tier that gives an item, as "Kourend & Kebos Elite"; null when it isn't a diary reward. */
fun diaryTier(item: String): String? {
    val tier = item.substringAfterLast(' ').toIntOrNull() ?: return null
    val diary = DIARY_ITEMS[item.substringBeforeLast(' ')] ?: return null
    return if (tier in 1..4) diary + " " + DIARY_TIERS[tier - 1] else null
}

/** Diary rewards have no source on the Wiki: free from the diary's reward NPC once the tier is done. */
val DIARY_REWARDS = DIARY_ITEMS.keys.flatMap { base -> (1..4).map { "$base $it" } }
    .associateWith { val t = diaryTier(it)!!; "${t.substringBeforeLast(' ')} Diary (${t.substringAfterLast(' ').lowercase()})" }

/** Quest items that vanish when you leave the quest's area: never gear to work towards. */
val TEMPORARY = setOf("Spine")

/** Drop sources keyed by the dropped item's name, with the [REWARDS] added and [TEMPORARY] items' removed. */
fun withRewards(drops: Map<String, List<Source>>): Map<String, List<Source>> =
    (drops + REWARDS.mapValues { (item, boss) -> drops[item].orEmpty() + Source(t = "drop", from = boss, p = 1.0) }) -
        TEMPORARY

/** Shop sources with the [DIARY_REWARDS] added (price 0) and [TEMPORARY] items' removed. */
fun withDiaryRewards(shops: Map<String, List<Source>>): Map<String, List<Source>> =
    (shops + DIARY_REWARDS.mapValues { (item, npc) ->
        shops[item].orEmpty() + Source(t = "shop", from = npc, gp = 0, cur = "Coins")
    }) - TEMPORARY

/** Drop sources keyed by the dropped item's name. */
fun dropSources(rows: List<JsonObject>): Map<String, List<Source>> {
    val out = HashMap<String, MutableList<Source>>()
    for (row in rows) {
        val item = row.text("item_name") ?: continue
        val d = row.inner("drop_json") ?: continue
        val from = (d.text("Dropped from") ?: row.text("page_name") ?: continue).substringBefore('#')
        out.getOrPut(item) { mutableListOf() } += Source(
            t = "drop", from = from, p = parseRarity(d.text("Rarity")), lvl = d.int("Drop level").takeIf { it > 0 },
        )
    }
    return out
}

/** Shop sources keyed by the sold item's name. The price is what you pay the shop. */
fun shopSources(rows: List<JsonObject>): Map<String, List<Source>> {
    val out = HashMap<String, MutableList<Source>>()
    for (row in rows) {
        val item = row.text("sold_item") ?: continue
        val j = row.inner("sold_item_json")
        val price = j?.int("Store sell price")?.takeIf { it > 0 } ?: continue
        out.getOrPut(item) { mutableListOf() } += Source(
            t = "shop", from = row.text("sold_by") ?: row.text("page_name"), gp = price,
            cur = row.text("store_currency") ?: j.text("Store currency") ?: "Coins",
        )
    }
    return out
}

/** Recipes keyed by the output item's name. */
fun makeSources(rows: List<JsonObject>): Map<String, List<Source>> {
    val out = HashMap<String, MutableList<Source>>()
    for (row in rows) {
        val j = row.inner("production_json") ?: continue
        val output = j["output"] as? JsonObject ?: continue
        val name = output.text("name") ?: continue
        val mats = j["materials"]?.let { runCatching { it.jsonArray }.getOrNull() }?.mapNotNull {
            val m = it as? JsonObject ?: return@mapNotNull null
            Mat(m.text("name") ?: return@mapNotNull null, m.int("quantity").coerceAtLeast(1))
        }.orEmpty()
        val skills = j["skills"]?.let { runCatching { it.jsonArray }.getOrNull() }?.mapNotNull {
            val s = it as? JsonObject ?: return@mapNotNull null
            val skill = s.text("name")?.replaceFirstChar(Char::uppercase) ?: return@mapNotNull null
            skill to s.int("level")
        }?.filter { it.second > 0 }?.toMap().orEmpty()
        if (mats.isEmpty()) continue
        out.getOrPut(name) { mutableListOf() } += Source(t = "make", mats = mats, skills = skills.ifEmpty { null })
    }
    return out
}

/**
 * The sources kept for one item: the 4 likeliest drops (one per monster), the 3 cheapest coin-or-other shops (one per
 * shop) and up to 2 recipes. Keeps the dataset small while covering the useful options.
 */
fun pickSources(drops: List<Source>, shops: List<Source>, makes: List<Source>): List<Source> {
    val d = drops.groupBy { it.from }.map { (_, v) -> v.maxBy { it.p ?: 0.0 } }.sortedByDescending { it.p ?: 0.0 }.take(4)
    val s = shops.groupBy { it.from }.map { (_, v) -> v.minBy { it.gp ?: Int.MAX_VALUE } }.sortedBy { it.gp ?: Int.MAX_VALUE }.take(3)
    val m = makes.distinct().take(2)
    return s + m + d
}
