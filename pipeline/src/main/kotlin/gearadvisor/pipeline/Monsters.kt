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
    val ref: Boolean = false,  // one of the General focus monsters
    val focus: List<String>? = null,  // content focuses DPS is judged against it for: General, Slayer, Bossing, ...
    val styles: List<String>? = null, // the only styles that can hit it (melee, ranged, magic); null = all
    val boss: Boolean = false, // in the Wiki's Bosses category
    val weak: String? = null,  // elemental weakness: air, water, earth, fire
    val weakPct: Int = 0,      // its size, in percent
    val part: String? = null,  // the raid or minigame it's fought in, when it's not a fight of its own
    val task: Boolean? = null, // a slayer master assigns it (the Wiki's "assigned by"); null when none does
)

@Serializable
data class MonsterTable(
    val focus: Map<String, List<String>>,
    val styles: Map<String, List<String>> = emptyMap(),
    val parts: Map<String, List<String>> = emptyMap(),   // encounter → the monsters inside it
) {
    /** The General focus: the default reference set. */
    val reference: List<String> get() = focus["General"].orEmpty().map(::pageOf)
    /** Every listed page (a "Page#Version" entry counts as its page). */
    val all: Set<String> get() = focus.values.flatten().map(::pageOf).toSet() + parts.values.flatten()
    /** The encounter a monster is part of ("Skeletal Mystic" → "Chambers of Xeric"), or null. */
    fun partOf(page: String): String? = parts.entries.firstOrNull { page in it.value }?.key
    /** Page → the version the table asks for ("Verzik Vitur" → "Verzik Vitur#Normal mode, Phase 3"). */
    val versions: Map<String, String> get() = focus.values.flatten().filter { '#' in it }.associateBy(::pageOf)
    fun focusOf(page: String): List<String> = focus.filterValues { l -> l.any { pageOf(it) == page } }.keys.toList()
}

private fun pageOf(entry: String) = entry.substringBefore('#')

val MONSTER_FIELDS = listOf(
    "page_name", "page_name_sub", "default_version", "combat_level", "hitpoints", "defence_level", "magic_level",
    "stab_defence_bonus", "slash_defence_bonus", "crush_defence_bonus", "magic_defence_bonus", "range_defence_bonus",
    "light_range_defence_bonus", "standard_range_defence_bonus", "heavy_range_defence_bonus", "attribute",
    "elemental_weakness", "elemental_weakness_percent", "assigned_by",
)

private val ELEMENTS = setOf("air", "water", "earth", "fire")

fun loadMonsterTable(dir: Path): MonsterTable =
    Json { ignoreUnknownKeys = true }.decodeFromString(MonsterTable.serializer(), Files.readString(dir.resolve("monsters.json")))

/**
 * One row per wanted page: the version the curated table names ("Verzik Vitur#Normal mode, Phase 3"), else its
 * default version when the page has several (e.g. a boss with phases), else the first.
 * Rows with no hitpoints are skipped. Ranged defence falls back to the old single bonus when the light/standard/heavy
 * split is missing.
 */
fun pickMonsters(rows: List<JsonObject>, wanted: Set<String>, table: MonsterTable, bosses: Set<String> = emptySet()): List<Monster> {
    val byPage = rows.groupBy { it.text("page_name") }
    val out = mutableListOf<Monster>()
    for (page in wanted.sorted()) {
        val versions = byPage[page] ?: continue
        val asked = table.versions[page]
        val r = asked?.let { v -> versions.firstOrNull { it.text("page_name_sub") == v } }
            ?: versions.firstOrNull { it.flag("default_version") } ?: versions.first()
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
            ref = page in table.reference,
            focus = table.focusOf(page).ifEmpty { null },
            styles = table.styles[page],
            boss = page in bosses,
            weak = r.text("elemental_weakness")?.lowercase()?.takeIf { it in ELEMENTS },
            weakPct = if (r.text("elemental_weakness")?.lowercase() in ELEMENTS) r.int("elemental_weakness_percent") else 0,
            part = table.partOf(page),
            task = versions.any { v -> v.list("assigned_by").any { it.isNotBlank() } }.takeIf { it },
        )
    }
    return out
}
