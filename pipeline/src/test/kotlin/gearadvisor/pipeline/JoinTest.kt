package gearadvisor.pipeline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JoinTest {
    private fun rows(s: String): List<JsonObject> = Json.parseToJsonElement(s).jsonArray.map { it.jsonObject }

    // Shapes copied from real Bucket answers (booleans present as "" when true, ids as string arrays).
    private val bonuses = rows("""[
      {"page_name":"Abyssal whip","page_name_sub":"Abyssal whip","equipment_slot":"weapon","combat_style":"Whip",
       "slash_attack_bonus":82,"strength_bonus":82,"weapon_attack_speed":4},
      {"page_name":"Black mask","page_name_sub":"Black mask#(3)","equipment_slot":"head","stab_attack_bonus":"+16"},
      {"page_name":"Black mask","page_name_sub":"Black mask#Uncharged","equipment_slot":"head","stab_attack_bonus":0},
      {"page_name":"Amulet of glory","page_name_sub":"Amulet of glory","equipment_slot":"neck","prayer_bonus":3}
    ]""")
    private val items = rows("""[
      {"page_name":"Abyssal whip","page_name_sub":"Abyssal whip","item_name":"Abyssal whip","item_id":["4151"],
       "tradeable":"","is_members_only":"","buy_limit":70},
      {"page_name":"Black mask","page_name_sub":"Black mask#(3)","item_name":"Black mask (3)","item_id":["8915"]},
      {"page_name":"Black mask","page_name_sub":"Black mask#Uncharged","item_name":"Black mask","item_id":["8921"]},
      {"page_name":"Amulet of glory","page_name_sub":"Amulet of glory#(4)","item_name":"Amulet of glory(4)",
       "item_id":["1712","11978"],"tradeable":""},
      {"page_name":"Old thing","page_name_sub":"Old thing","item_name":"Old thing","item_id":["1"],"removal_date":"2010"},
      {"page_name":"Lobster","page_name_sub":"Lobster","item_name":"Lobster","item_id":["379"]}
    ]""")

    @Test fun joinsItemsToTheirStats() {
        val byId = join(bonuses, items).associateBy { it.id }
        val whip = byId.getValue(4151)
        assertEquals("weapon", whip.slot)
        assertEquals(listOf(0, 82, 0, 0, 0), whip.atk)
        assertEquals(82, whip.str)
        assertEquals(4, whip.speed)
        assertEquals(70, whip.buyLimit)
        assertTrue(whip.tradeable && whip.members)
    }

    @Test fun matchesVersionsBySubpage() {
        val byId = join(bonuses, items).associateBy { it.id }
        assertEquals(16, byId.getValue(8915).atk[0])   // "+16" parses
        assertEquals(0, byId.getValue(8921).atk[0])
        assertFalse(byId.getValue(8915).tradeable)    // absent boolean = false
    }

    @Test fun singleBonusRowCoversEveryVersionAndId() {
        val byId = join(bonuses, items).associateBy { it.id }
        assertEquals(3, byId.getValue(1712).prayer)
        assertEquals(3, byId.getValue(11978).prayer)
    }

    @Test fun skipsRemovedAndUnequippableItems() {
        val ids = join(bonuses, items).map { it.id }
        assertFalse(1 in ids)
        assertFalse(379 in ids)
        assertEquals(ids.sorted(), ids)
    }
}
