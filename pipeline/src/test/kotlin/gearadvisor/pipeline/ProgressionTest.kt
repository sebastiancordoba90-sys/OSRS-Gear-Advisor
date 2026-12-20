package gearadvisor.pipeline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressionTest {
    private val known = listOf("Iron scimitar", "Rune scimitar", "Abyssal whip", "Abyssal tentacle", "Iron full helm",
        "Helm of neitiznot", "Dragon scimitar").associateBy { it.lowercase() }
    private val resolve = { n: String -> known[n.lowercase()] }

    // The shape of Guide:Melee Gear Progression: tier sections, each with {{Equipment}} setups from weaker to stronger.
    private val guide = """
{{Guide}}
== Early Game / Free-to-play ==
{| class="wikitable"
|-
|
{{Equipment
|head = Iron full helm
|weapon = Iron scimitar
}}
|
{{Equipment
|head = Iron full helm
|weapon = [[Rune scimitar|Rune scim]]
}}
|}
== Mid Game / Members ==
{{Equipment
|head = Helm of neitiznot
|weapon = Abyssal whip
}}
== Strength bonus / Cost ==
{{Equipment
|weapon = Iron scimitar
}}
"""

    @Test fun guideTiersAndOrder() {
        val p = parseGuide("melee", guide, resolve)
        val whip = p.single { it.page == "Abyssal whip" }
        assertEquals(1, whip.tier)
        assertEquals(listOf(1, 2), p.filter { it.page == "Iron full helm" }.map { it.order })
        assertTrue(p.none { it.order > 3 }, "the cost section is not a tier")
        val votes = guideVotes(p)
        assertTrue(Vote("melee", "weapon", "Abyssal whip", "Rune scimitar", 3.0) in votes)
        assertTrue(Vote("melee", "head", "Helm of neitiznot", "Iron full helm", 3.0) in votes)
        assertTrue(votes.none { it.better == "Iron full helm" })
    }

    @Test fun styles() {
        assertEquals("melee", normaliseStyle("Melee switch"))
        assertEquals("magic", normaliseStyle("Mage"))
        assertEquals("ranged", normaliseStyle("Range"))
        assertEquals("ranged", normaliseStyle("Tbow / Bowfa"))
        assertNull(normaliseStyle("Spiderlings"))
        assertNull(normaliseStyle(null))
    }

    @Test fun recommendedCells() {
        assertEquals("Torva full helm", recName("<span class=\"plink-template\">[[File:Torva full helm.png|link=Torva full helm]]</span>[[Torva full helm|Torva full helm]]"))
        assertEquals("Bloodbark helm", recName("[[File:Bloodbark helm.png]]"))
    }

    @Test fun recommendedTablesBecomeVotes() {
        val rows: List<JsonObject> = Json.parseToJsonElement("""[{"page_name":"X/Strategies","json":"{\"style\":\"Melee\",\"Recommended Equipment\":{\"weapon\":[\"[[Abyssal tentacle]]\",\"[[Abyssal whip]]\",\"[[Unknown thing]]\"]}}"},
          {"page_name":"Y","json":"{\"Recommended Equipment\":{\"weapon\":[\"[[Abyssal whip]]\"]}}"}]""").jsonArray.map { it.jsonObject }
        val (votes, unresolved) = recommendedVotes(rows, resolve)
        assertEquals(listOf(Vote("melee", "weapon", "Abyssal tentacle", "Abyssal whip", 1.0)), votes)
        assertEquals(1, unresolved)
    }

    private fun item(page: String, slot: String, atk: List<Int> = List(5) { 0 }, str: Int = 0, rstr: Int = 0, mdmg: Double = 0.0) =
        Item(1, page, page, slot, atk, List(5) { 0 }, str, rstr, mdmg, 0, tradeable = true, members = true)

    @Test fun ladderMembershipFollowsStatsAndSlot() {
        val whip = item("Abyssal whip", "weapon", listOf(0, 82, 0, 0, 0), str = 82)
        val tbow = item("Twisted bow", "2h", listOf(0, 0, 0, 0, 70), rstr = 20)
        val shadow = item("Tumeken's shadow", "2h", listOf(0, 0, 0, 35, 0), mdmg = 0.0)
        val ward = item("Dragonfire ward", "shield", listOf(0, 0, 0, -10, 30))
        val rune = item("Rune platebody", "body", listOf(0, 0, 0, -30, -10))
        assertTrue(fitsLadder(whip, "melee", "weapon"))
        assertTrue(fitsLadder(whip, "melee", "special"))
        assertTrue(!fitsLadder(tbow, "melee", "weapon"))
        assertTrue(fitsLadder(tbow, "ranged", "weapon"))         // two-handed weapons sit on the weapon ladder
        assertTrue(!fitsLadder(shadow, "melee", "weapon"))
        assertTrue(fitsLadder(shadow, "magic", "weapon"))
        assertTrue(!fitsLadder(ward, "ranged", "weapon"))         // a shield is not a weapon
        assertTrue(fitsLadder(ward, "ranged", "shield"))
        assertTrue(fitsLadder(rune, "melee", "body"))             // no offensive stats: melee armour
        assertTrue(!fitsLadder(rune, "magic", "body"))
    }

    @Test fun bradleyTerryOrdersByEvidence() {
        val votes = listOf(
            Vote("melee", "weapon", "Abyssal tentacle", "Abyssal whip", 1.0),
            Vote("melee", "weapon", "Abyssal whip", "Dragon scimitar", 1.0),
            Vote("melee", "weapon", "Dragon scimitar", "Rune scimitar", 1.0),
            Vote("melee", "weapon", "Abyssal whip", "Rune scimitar", 3.0),
            Vote("melee", "weapon", "Rune scimitar", "Abyssal whip", 1.0),   // one dissenting table
        )
        val placements = listOf(Placement("melee", "weapon", "Abyssal whip", 1, 3), Placement("melee", "weapon", "Rune scimitar", 0, 2))
        val ladder = buildLadders(votes, placements).single()
        assertEquals("melee/weapon", ladder.key)
        assertEquals(listOf("Rune scimitar", "Dragon scimitar", "Abyssal whip", "Abyssal tentacle"), ladder.pages)
        assertEquals("early", ladder.tier[0])
        assertEquals("mid", ladder.tier[2])
        assertEquals("mid", ladder.tier[3])   // not in a guide: takes the nearest placed item's tier
    }
}
