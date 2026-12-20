package gearadvisor.pipeline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DiffTest {
    private val old = listOf(
        """{"version":3,"generated":"2026-12-13","count":3,"items":[""",
        """{"id":4151,"name":"Abyssal whip","slot":"weapon","atk":[0,82,0,0,0]},""",
        """{"id":1333,"name":"Rune scimitar","slot":"weapon","atk":[7,45,-2,0,0]},""",
        """{"id":11802,"name":"Armadyl godsword","slot":"2h"}""",
        """],"ladders":[""",
        """{"key":"melee/weapon","pages":["Rune scimitar","Abyssal whip"]}""",
        """],"monsters":[""",
        """{"name":"Hill Giant","cb":28}""",
        "]}",
    )

    @Test
    fun findsAddedRemovedAndChangedItems() {
        val new = old.toMutableList()
        new[2] = """{"id":1333,"name":"Rune scimitar","slot":"weapon","atk":[7,45,-2,0,0],"req":[[0,40]]},"""
        new.removeAt(3)
        new.add(3, """{"id":26219,"name":"Osmumten's fang","slot":"weapon"}""")
        new.add(8, """{"name":"Fire giant","cb":86}""")
        val d = datasetDiff(old, new)
        assertEquals(listOf("Osmumten's fang"), d.added)
        assertEquals(listOf("Armadyl godsword"), d.removed)
        assertEquals(listOf("Rune scimitar"), d.changed)
        assertEquals(1 to 1, d.ladderLines)
        assertEquals(1 to 2, d.monsterLines)
        val s = d.summary()
        assertTrue("**Added (1):** Osmumten's fang" in s, s)
        assertTrue("Monsters: 1 → 2" in s, s)
    }

    @Test
    fun anUnchangedRefreshSaysSo() {
        assertTrue(datasetDiff(old, old).empty)
        assertEquals("No item, ladder or monster changes.\n", datasetDiff(old, old).summary())
        assertEquals(15 + 2, datasetDiff(emptyList(), (1..17).map { """{"id":$it,"name":"Item $it"}""" })
            .added.size)
        assertTrue("and 2 more" in datasetDiff(emptyList(), (1..17).map { """{"id":$it,"name":"Item $it"}""" }).summary())
    }
}
