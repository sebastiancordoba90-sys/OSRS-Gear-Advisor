package gearadvisor.pipeline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpecialsTest {
    private val raw = """
Intro text
{| class="wikitable" style=width:750px;
! colspan="3" |{{plink|Dragon warhammer}}
|-
| rowspan="9" |[[File:Smash.gif|left|width=216x216]]
!Name
|Smash
|-
!Energy used
|50%
|-
!Description 
|Lowers the target's current [[Defence]] level by 30% on a [[successful hit]].
The effect is stackable.
|-
!Tooltip
|Deal an attack that inflicts 50% more damage and lowers your target's Defence level by 30%.
|}
{| class="wikitable"
!{{plink|Dragon hasta}}
|-
!Energy used
|5-100%
|-
!Description
|Unleash: more [[damage]] for more energy.
|}
""".trimIndent()

    @Test
    fun readsEachWeaponsEnergyAndWhatItDoes() {
        val s = parseSpecials(raw)
        assertEquals(50, s["Dragon warhammer"]?.energy)
        assertTrue(s["Dragon warhammer"]!!.text.startsWith("Deal an attack that inflicts 50% more damage"))
        assertEquals(5, s["Dragon hasta"]?.energy)
        assertEquals("Unleash: more damage for more energy.", s["Dragon hasta"]?.text)
    }
}
