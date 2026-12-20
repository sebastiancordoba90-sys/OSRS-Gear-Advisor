package gearadvisor.pipeline

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CuratedTest {
    private val dir = Path.of("curated")   // tests run with the pipeline folder as working directory
    private fun item(page: String, slot: String, id: Int = 1) =
        Item(id, page, page, slot, List(5) { 0 }, List(5) { 0 }, 0, 0, 0.0, 0, tradeable = true, members = false)

    @Test fun metalRuleCoversOnlyRealMetalGear() {
        val rule = loadMetalRule(dir)
        assertEquals("Defence" to 30, rule.requirementFor(item("Adamant kiteshield", "shield")))
        assertEquals("Attack" to 40, rule.requirementFor(item("Rune mace", "weapon")))
        assertEquals("Defence" to 40, rule.requirementFor(item("Rune kiteshield (g)", "shield")))
        assertEquals("Defence" to 40, rule.requirementFor(item("Gilded platebody", "body")))
        assertEquals("Attack" to 60, rule.requirementFor(item("Dragon 2h sword", "2h")))
        assertNull(rule.requirementFor(item("Black d'hide body", "body")))
        assertNull(rule.requirementFor(item("Dragon hunter lance", "weapon")))
        assertNull(rule.requirementFor(item("Black salamander", "2h")))
        assertNull(rule.requirementFor(item("Rune javelin", "weapon")))
    }

    @Test fun metalRuleOnlyFillsGapsAndStopsWhenItDisagrees() {
        val rule = loadMetalRule(dir)
        val items = listOf(item("Rune platebody", "body", 1), item("Rune platelegs", "legs", 2), item("Adamant kiteshield", "shield", 3))
        val reqs = mutableMapOf<String, Map<String, Int>>("Rune platebody" to mapOf("Defence" to 40))
        val ok = applyMetalRule(items, reqs, rule)
        assertEquals(MetalReport(checked = 1, agreed = 1, filled = 2, disagreements = emptyList()), ok)
        assertEquals(mapOf("Defence" to 30), reqs["Adamant kiteshield"])

        val wrong = mutableMapOf<String, Map<String, Int>>("Rune platebody" to mapOf("Defence" to 45))
        val report = applyMetalRule(items, wrong, rule)
        assertEquals(0, report.filled)                       // 0% agreement: the rule is not used at all
        assertTrue(report.disagreements.single().startsWith("Rune platebody"))
    }

    @Test fun curatedTablesParse() {
        assertTrue(loadSkilling(dir).outfits.isNotEmpty())
        assertTrue(loadEffects(dir).tags.any { it.tag == "slayer-task" })
    }
}
