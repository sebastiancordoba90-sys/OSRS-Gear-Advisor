package gearadvisor.pipeline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourcesTest {
    private fun rows(s: String): List<JsonObject> = Json.parseToJsonElement(s).jsonArray.map { it.jsonObject }

    @Test fun rarities() {
        assertEquals(1.0 / 512, parseRarity("1/512"))
        assertEquals(12.0 / 128, parseRarity("12/128"))
        assertEquals(1.0 / 1000, parseRarity("~1/1,000"))
        assertEquals(1.0, parseRarity("Always"))
        assertNull(parseRarity("Rare"))
        assertNull(parseRarity(null))
    }

    // Shapes copied from real Bucket answers (the *_json fields are JSON inside a string).
    @Test fun dropsShopsAndRecipes() {
        val drops = dropSources(rows("""[{"item_name":"Abyssal whip","page_name":"Abyssal demon",
          "drop_json":"{\"Rarity\":\"1/512\",\"Drop level\":\"124\",\"Dropped from\":\"Abyssal demon#Standard\"}"}]"""))
        assertEquals(Source("drop", from = "Abyssal demon", p = 1.0 / 512, lvl = 124), drops.getValue("Abyssal whip").single())

        val shops = shopSources(rows("""[{"sold_item":"Rune scimitar","sold_by":"Iorwerth's Arms","store_currency":"Coins",
          "sold_item_json":"{\"Store sell price\":38400,\"Store buy price\":6400}"}]"""))
        assertEquals(Source("shop", from = "Iorwerth's Arms", gp = 38400, cur = "Coins"), shops.getValue("Rune scimitar").single())

        val makes = makeSources(rows("""[{"page_name":"Avernic defender","production_json":"{\"materials\":[{\"quantity\":\"1\",\"name\":\"Dragon defender\"},{\"quantity\":\"1\",\"name\":\"Avernic defender hilt\"}],\"skills\":[],\"output\":{\"name\":\"Avernic defender\"}}"},
          {"page_name":"Rune platebody","production_json":"{\"materials\":[{\"quantity\":\"5\",\"name\":\"Runite bar\"}],\"skills\":[{\"name\":\"Smithing\",\"level\":\"99\"}],\"output\":{\"name\":\"Rune platebody\"}}"}]"""))
        assertEquals(listOf(Mat("Dragon defender"), Mat("Avernic defender hilt")), makes.getValue("Avernic defender").single().mats)
        assertEquals(mapOf("Smithing" to 99), makes.getValue("Rune platebody").single().skills)
    }

    @Test fun keepsTheMostUsefulFew() {
        val drops = (1..6).map { Source("drop", from = "M$it", p = it / 100.0) } + Source("drop", from = "M6", p = 0.001)
        val shops = listOf(Source("shop", from = "A", gp = 300), Source("shop", from = "B", gp = 100), Source("shop", from = "A", gp = 200))
        val picked = pickSources(drops, shops, emptyList())
        assertEquals(listOf("B", "A"), picked.filter { it.t == "shop" }.map { it.from })
        assertEquals(200, picked.first { it.from == "A" }.gp)
        assertEquals(listOf("M6", "M5", "M4", "M3"), picked.filter { it.t == "drop" }.map { it.from })
        assertEquals(0.06, picked.first { it.from == "M6" }.p)
    }
}
