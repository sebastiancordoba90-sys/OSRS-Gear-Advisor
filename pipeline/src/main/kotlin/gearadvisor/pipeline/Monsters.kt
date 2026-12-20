package gearadvisor.pipeline

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.nio.file.Files
import java.nio.file.Path

/**
 * A monster's defensive side, for the plugin's DPS model and ironman time-to-kill. Contract with
 * src/main/java/com/gearadvisor/data/Dataset.java (bump [DATASET_VERSION] with it).
 */
@Serializable
data class Monster(
    val name: String,          // Wiki page, as drop sources name it
    val cb: Int,               // combat level
    val hp: Int,
    val lvl: List<Int>,        // defence level, magic level
    val def: List<Int>,        // defence bonuses: stab, slash, crush, magic, light ranged, standard ranged, heavy ranged
    val attr: List<String>? = null,   // demon, dragon, undead, kalphite, ...
    val ref: Boolean = false,  // one of the general reference monsters DPS is averaged over
)

@Serializable
data class MonsterTable(val reference: List<String>)

val MONSTER_FIELDS = listOf(
    "page_name", "page_name_sub", "default_version", "combat_level", "hitpoints", "defence_level", "magic_level",
    "stab_defence_bonus", "slash_defence_bonus", "crush_defence_bonus", "magic_defence_bonus", "range_defence_bonus",
    "light_range_defence_bonus", "standard_range_defence_bonus", "heavy_range_defence_bonus", "attribute",
)

fun loadMonsterTable(dir: Path): MonsterTable =
    Json { ignoreUnknownKeys = true }.decodeFromString(MonsterTable.serializer(), Files.readString(dir.resolve("monsters.json")))

/**
 * One row per wanted page: its default version when the page has several (e.g. a boss with phases), else the first.
 * Rows with no hitpoints are skipped. Ranged defence falls back to the old single bonus when the light/standard/heavy
 * split is missing.
 */
fun pickMonsters(rows: List<JsonObject>, wanted: Set<String>, reference: Set<String>): List<Monster> {
    val byPage = rows.groupBy { it.text("page_name") }
    val out = mutableListOf<Monster>()
    for (page in wanted.sorted()) {
        val versions = byPage[page] ?: continue
        val r = versions.firstOrNull { it.flag("default_version") } ?: versions.first()
        val hp = r.int("hitpoints")
        if (hp <= 0) continue
        val ranged = r.int("range_defence_bonus")
        fun split(f: String) = if (r.text(f) != null) r.int(f) else ranged
        out += Monster(
            name = page, cb = r.int("combat_level"), hp = hp,
            lvl = listOf(r.int("defence_level"), r.int("magic_level")),
            def = listOf(
                r.int("stab_defence_bonus"), r.int("slash_defence_bonus"), r.int("crush_defence_bonus"),
                r.int("magic_defence_bonus"), split("light_range_defence_bonus"), split("standard_range_defence_bonus"),
                split("heavy_range_defence_bonus"),
            ),
            attr = r.list("attribute").map { it.trim().lowercase() }.filter { it.isNotEmpty() }.ifEmpty { null },
            ref = page in reference,
        )
    }
    return out
}
