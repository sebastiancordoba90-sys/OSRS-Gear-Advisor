package gearadvisor.pipeline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MonstersTest {
    private fun rows(s: String): List<JsonObject> = Json.parseToJsonElement(s).jsonArray.map { it.jsonObject }

    @Test
    fun picksTheDefaultVersionAndFallsBackToTheOldRangedBonus() {
        val r = rows("""[
          {"page_name":"Abyssal demon","page_name_sub":"Abyssal demon#Standard","default_version":"","combat_level":124,
           "hitpoints":150,"defence_level":135,"magic_level":1,"stab_defence_bonus":20,"slash_defence_bonus":20,
           "crush_defence_bonus":20,"magic_defence_bonus":0,"light_range_defence_bonus":20,
           "standard_range_defence_bonus":20,"heavy_range_defence_bonus":20,"attribute":["demon"]},
          {"page_name":"Abyssal demon","page_name_sub":"Abyssal demon#Superior","combat_level":342,"hitpoints":400},
          {"page_name":"Old giant","page_name_sub":"Old giant","combat_level":28,"hitpoints":35,"defence_level":26,
           "range_defence_bonus":5},
          {"page_name":"Nothing","page_name_sub":"Nothing","combat_level":1},
          {"page_name":"Unwanted","page_name_sub":"Unwanted","hitpoints":10}
        ]""")
        val table = MonsterTable(
            focus = mapOf("General" to listOf("Old giant"), "Slayer" to listOf("Abyssal demon", "Old giant")),
            styles = mapOf("Abyssal demon" to listOf("ranged", "magic")),
        )
        val m = pickMonsters(r, setOf("Abyssal demon", "Old giant", "Nothing", "Missing"), table)
        assertEquals(listOf("Abyssal demon", "Old giant"), m.map { it.name })
        assertEquals(150, m[0].hp)
        assertEquals(listOf("demon"), m[0].attr)
        assertEquals(listOf(0, 0, 0, 0, 5, 5, 5), m[1].def)
        assertTrue(m[1].ref)
        assertEquals(listOf("Slayer"), m[0].focus)
        assertEquals(listOf("General", "Slayer"), m[1].focus)
        assertEquals(listOf("ranged", "magic"), m[0].styles)
        assertEquals(null, m[1].styles)
    }

    @Test
    fun picksTheVersionTheTableNames() {
        val r = rows("""[
          {"page_name":"Verzik Vitur","page_name_sub":"Verzik Vitur#Normal mode, Phase 1","default_version":"","hitpoints":2000,"defence_level":10},
          {"page_name":"Verzik Vitur","page_name_sub":"Verzik Vitur#Normal mode, Phase 3","hitpoints":3250,"defence_level":150}
        ]""")
        val table = MonsterTable(focus = mapOf("Raids" to listOf("Verzik Vitur#Normal mode, Phase 3")))
        val m = pickMonsters(r, table.all, table)
        assertEquals(listOf("Verzik Vitur"), m.map { it.name })
        assertEquals(150, m[0].lvl[0])
        assertEquals(listOf("Raids"), m[0].focus)
    }

    @Test
    fun focusTableLoads() {
        val t = loadMonsterTable(Path.of("curated"))
        assertTrue(t.reference.size >= 4)
        for (f in listOf("General", "Slayer", "Bossing", "Raids", "Wilderness")) assertTrue(t.focus[f].orEmpty().size >= 5, f)
        for ((name, styles) in t.styles) {
            assertTrue(name in t.all, name)
            assertTrue(styles.all { it in setOf("melee", "ranged", "magic") }, name)
        }
    }
}
