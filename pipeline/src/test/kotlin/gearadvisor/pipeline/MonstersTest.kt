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
        val m = pickMonsters(r, setOf("Abyssal demon", "Old giant", "Nothing", "Missing"), setOf("Old giant"))
        assertEquals(listOf("Abyssal demon", "Old giant"), m.map { it.name })
        assertEquals(150, m[0].hp)
        assertEquals(listOf("demon"), m[0].attr)
        assertEquals(listOf(0, 0, 0, 0, 5, 5, 5), m[1].def)
        assertTrue(m[1].ref)
    }

    @Test
    fun referenceTableLoads() {
        assertTrue(loadMonsterTable(Path.of("curated")).reference.size >= 4)
    }
}
