package gearadvisor.pipeline

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * One equippable item, keyed by its game item id. This is the contract with the plugin
 * (src/main/java/com/gearadvisor/data/Dataset.java reads exactly these fields): change both together and bump
 * [DATASET_VERSION].
 */
@Serializable
data class Item(
    val id: Int,
    val name: String,
    val page: String,          // Wiki page, for links and joins
    val slot: String,          // head, cape, neck, ammo, weapon, 2h, shield, body, legs, hands, feet, ring
    val atk: List<Int>,        // attack bonuses: stab, slash, crush, magic, ranged
    val def: List<Int>,        // defence bonuses: stab, slash, crush, magic, ranged
    val str: Int,              // melee strength
    val rstr: Int,             // ranged strength
    val mdmg: Double,          // magic damage %
    val prayer: Int,
    val speed: Int = 0,        // weapon attack speed in ticks
    val range: Int = 0,        // weapon attack range in tiles
    val style: String = "",    // weapon category from the Wiki (Whip, Bow, Staff, ...)
    val tradeable: Boolean,
    val members: Boolean,
    val buyLimit: Int = 0,
    val alch: Int = 0,         // high alchemy value in coins
    val req: Map<String, Int>? = null,       // skill levels needed to wear or use it (from the Wiki page lead)
    val quests: List<String>? = null,        // quests the Wiki ties to wearing or obtaining it
    val src: List<Source>? = null,           // ways to obtain it: drops, shops, recipes
    val tags: List<String>? = null,          // curated: set effects, task bonuses, teleports, outfits, tools, special
    val dis: Boolean = false,                // has a Dismantle option that gives back its recipe's parts
    val spe: Int? = null,                    // special attack energy, % (the Wiki's Special attacks page)
    val spt: String? = null,                 // what the special attack does
)

const val DATASET_VERSION = 5

/** Items and monsters that only exist in other game modes: Leagues (incl. Echo bosses), Deadman, LMS, minigame loan copies, Gauntlet gear. */
val OTHER_MODE = Regex(
    """League|Trailblazer|Deadman|Emir's Arena|Soul Wars|Last Man Standing|Pete Kayer's Challenges|\(The Gauntlet\)|^Echo |\(Echo\)|\((basic|attuned|perfected)\)""",
    RegexOption.IGNORE_CASE,
)

val BONUS_FIELDS = listOf(
    "page_name", "page_name_sub", "equipment_slot", "combat_style", "weapon_attack_speed", "weapon_attack_range",
    "stab_attack_bonus", "slash_attack_bonus", "crush_attack_bonus", "magic_attack_bonus", "range_attack_bonus",
    "stab_defence_bonus", "slash_defence_bonus", "crush_defence_bonus", "magic_defence_bonus", "range_defence_bonus",
    "strength_bonus", "ranged_strength_bonus", "magic_damage_bonus", "prayer_bonus",
)

val ITEM_FIELDS = listOf(
    "page_name", "page_name_sub", "item_name", "item_id", "tradeable", "is_members_only", "buy_limit", "removal_date",
    "high_alchemy_value",
)

/**
 * Joins Wiki item rows (names, ids, flags) to their equipment bonus rows. The join key is page_name_sub (the page plus
 * its version, e.g. "Black mask#(3)"); an item version whose page has a single bonuses row uses that row.
 * Removed items and rows with no game id are skipped; when two rows claim one id, the first wins.
 */
fun join(bonusRows: List<JsonObject>, itemRows: List<JsonObject>): List<Item> {
    val bySub = bonusRows.associateBy { it.text("page_name_sub") ?: it.text("page_name") }
    val byPage = bonusRows.groupBy { it.text("page_name") }
    val out = LinkedHashMap<Int, Item>()
    for (row in itemRows) {
        if (row.text("removal_date") != null) continue
        val page = row.text("page_name") ?: continue
        if (listOfNotNull(page, row.text("page_name_sub"), row.text("item_name")).any { OTHER_MODE.containsMatchIn(it) }) continue
        val b = bySub[row.text("page_name_sub") ?: page] ?: byPage[page]?.singleOrNull() ?: continue
        val slot = b.text("equipment_slot")?.lowercase() ?: continue
        for (id in row.list("item_id").mapNotNull { it.trim().toIntOrNull() }) {
            out.putIfAbsent(
                id, Item(
                    id = id,
                    name = row.text("item_name") ?: page,
                    page = page,
                    slot = slot,
                    atk = listOf("stab", "slash", "crush", "magic", "range").map { b.int("${it}_attack_bonus") },
                    def = listOf("stab", "slash", "crush", "magic", "range").map { b.int("${it}_defence_bonus") },
                    str = b.int("strength_bonus"),
                    rstr = b.int("ranged_strength_bonus"),
                    mdmg = b.double("magic_damage_bonus"),
                    prayer = b.int("prayer_bonus"),
                    speed = b.int("weapon_attack_speed"),
                    range = b.int("weapon_attack_range"),
                    style = b.text("combat_style") ?: "",
                    tradeable = row.flag("tradeable"),
                    members = row.flag("is_members_only"),
                    buyLimit = row.int("buy_limit"),
                    alch = row.int("high_alchemy_value"),
                )
            )
        }
    }
    return out.values.sortedBy { it.id }
}

/**
 * Item name (lower case) → game id for every current item: a tradeable version first, then the one on its own page, and
 * never a copy from another game mode. Recipe materials carry the id so the plugin can price them and see whether you
 * own them.
 */
fun materialIds(itemRows: List<JsonObject>): Map<String, Int> {
    val best = HashMap<String, Pair<Int, Int>>()   // name -> (rank, id); rank: tradeable 2, own page 1
    for (row in itemRows) {
        if (row.text("removal_date") != null) continue
        val name = row.text("item_name") ?: continue
        val page = row.text("page_name") ?: continue
        if (listOfNotNull(name, page, row.text("page_name_sub")).any { OTHER_MODE.containsMatchIn(it) }) continue
        val id = row.list("item_id").firstNotNullOfOrNull { it.trim().toIntOrNull() } ?: continue
        val rank = (if (row.flag("tradeable")) 2 else 0) + (if (page.equals(name, ignoreCase = true)) 1 else 0)
        val key = name.lowercase()
        if ((best[key]?.first ?: -1) < rank) best[key] = rank to id
    }
    return best.mapValues { it.value.second }
}
