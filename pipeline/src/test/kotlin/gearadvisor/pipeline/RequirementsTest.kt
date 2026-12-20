package gearadvisor.pipeline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RequirementsTest {
    // Lead sentences as they appear on the Wiki (fetched 2026-12-19), with an infobox in front like the real pages.
    private fun lead(prose: String) = "{{Infobox Item\n|name = X\n|members = Yes\n}}\n[[File:X detail.png|130px|left]]\n$prose"

    @Test fun attackLevelOf() = assertEquals(
        mapOf("Attack" to 70),
        parseRequirements(lead("The '''abyssal whip''' is a one-handed [[melee weapon]] which requires an [[Attack]] level of 70 to wield. It can be obtained as a drop from [[abyssal demon]]s.")),
    )

    @Test fun oneLevelForTwoSkills() = assertEquals(
        mapOf("Defence" to 70, "Ranged" to 70),
        parseRequirements(lead("It is part of the [[Armadyl armour]] set, and requires 70 [[Defence]] and [[Ranged]] to wear. It penalises melee attack bonuses.")),
    )

    @Test fun levelBeforeSkill() = assertEquals(
        mapOf("Defence" to 60),
        parseRequirements(lead("It provides a good attack and strength bonus and is held in the shield slot. It requires level 60 [[Defence]] to equip.")),
    )

    @Test fun useAndWieldLevelsIgnoringCreation() = assertEquals(
        mapOf("Mining" to 61, "Attack" to 60),
        parseRequirements(lead("The '''infernal pickaxe''' is a special [[pickaxe]] that requires level 61 [[Mining]] to use and 60 [[Attack]] to wield. It is created by using a [[smouldering stone]] on a [[dragon pickaxe]], requiring level 85 [[Smithing]].")),
    )

    @Test fun skillsSharingALevelOf() = assertEquals(
        mapOf("Defence" to 70, "Ranged" to 70),
        parseRequirements(lead("It requires [[Defence]] and [[Ranged]] level of 70 to wear.")),
    )

    @Test fun pipedLinksAndRunecrafting() = assertEquals(
        mapOf("Runecraft" to 60),
        parseRequirements(lead("Wearing it requires level 60 [[Runecrafting|runecraft]].")),
    )

    @Test fun creationSentencesAreIgnored() = assertTrue(
        parseRequirements(lead("Creating it requires 90 [[Crafting]] and a [[chisel]].")).isEmpty()
    )

    @Test fun pricesAndPercentagesAreNotLevels() = assertTrue(
        parseRequirements(lead("It requires 1,000 coins and gives 10% more [[Mining]] experience.")).isEmpty()
    )

    // Cases found on the first full run (leads fetched 2026-12-19).
    @Test fun questLinksAreNotSkills() = assertEquals(
        mapOf("Defence" to 40),
        parseRequirements(lead("The '''rune platebody''' is an armour used in [[melee]]. It requires 40 [[Defence]] and completion of the [[quest]] [[Dragon Slayer I]] to equip.")),
    )

    @Test fun requiringPhrasing() = assertEquals(
        mapOf("Attack" to 40, "Woodcutting" to 41),
        parseRequirements(lead("The '''rune felling axe''' is a type of [[felling axe]] requiring an [[Attack]] level of 40 to be equipped, and a [[Woodcutting]] level of 41 to be used.")),
    )

    @Test fun mustHavePhrasing() = assertEquals(
        mapOf("Defence" to 70, "Magic" to 70),
        parseRequirements(lead("'''Ahrim's robetop''' is [[magic armour]] worn in the [[body slot]]. To wear Ahrim's robe top, a player must have 70 [[Defence]] and 70 [[Magic]].")),
    )

    @Test fun whoHavePhrasing() = assertEquals(
        mapOf("Attack" to 60),
        parseRequirements(lead("The '''dragon scimitar''' is the strongest [[scimitar]]. It can only be wielded by players who have 60 [[Attack]] and have completed the [[Monkey Madness I]] quest. It may be purchased from [[Daga]] for 100,000 coins.")),
    )

    @Test fun otherRequirementsInTheLeadAreIgnored() = assertEquals(
        mapOf("Strength" to 50, "Attack" to 50),
        parseRequirements(lead("The '''granite maul''' is a two-handed [[melee]] [[weapon]] that requires 50 [[Strength]] and [[Attack]] to wield. They are dropped by [[gargoyle]]s (75 [[Slayer]] required), which are in the [[Slayer Tower]].")),
    )

    @Test fun requirementWordAfterTheLevel() = assertEquals(
        mapOf("Defence" to 65),
        parseRequirements(lead("The '''3rd Age kiteshield''' is a part of the [[3rd Age armour|3rd Age melee set]]. Level 65 [[Defence]] is required to wield the kiteshield.")),
    )

    @Test fun lowercaseSkillAfterItsLevel() = assertEquals(
        mapOf("Defence" to 50, "Strength" to 50),
        parseRequirements(lead("'''Granite legs''' are [[platelegs]] which require 50 defence and 50 strength to be worn.")),
    )

    @Test fun upgradedVariantIsNotCreation() = assertEquals(
        mapOf("Ranged" to 70),
        parseRequirements(lead("The '''webweaver bow''' is an upgraded variant of [[Craw's bow]], requiring level 70 in [[Ranged]] to wield. It is created by combining Craw's bow with the [[Fangs of Venenatis]].")),
    )

    @Test fun levelTables() {
        val table = """{{Level up table
|freeplay1 =
* Wear {{plink|bronze armour|pic=Bronze platebody}}
|members10 =
* Wear {{plink|Black mask}}s (with {{SCP|Strength|20}} and {{SCP|Combat|40}} combat)
* Required to complete {{SCP|Diary}} [[hard Desert Diary]]
|freeplay65 =
|members65 =
* Use {{plink|Chivalry}} (with {{SCP|Prayer|60}})
* Wear {{plink|Bandos armour|pic=Bandos chestplate}}
}}"""
        val entries = parseLevelTable("Defence", table)
        assertEquals(
            listOf(
                LevelEntry("Defence", 1, "bronze armour", emptyMap()),
                LevelEntry("Defence", 10, "Black mask", mapOf("Strength" to 20)),
                LevelEntry("Defence", 65, "Bandos armour", emptyMap()),
            ),
            entries,
        )
        val pages = listOf("Black mask", "Bandos chestplate", "Bandos boots", "Bronze platebody", "Bronze platebody (g)", "Iron platebody")
        val leads = mapOf(
            "Bandos chestplate" to lead("It is a part of the [[Bandos armour]] set. It is dropped by [[General Graardor]]."),
            "Bandos boots" to lead("They are dropped by [[General Graardor]]. Unlike the [[Bandos chestplate]], they have no requirement."),
            "Bronze platebody" to lead("It is part of [[bronze equipment|bronze armour]]."),
            "Iron platebody" to lead("It is stronger than a [[bronze platebody]]."),
        )
        val reqs = mutableMapOf<String, Map<String, Int>>("Iron platebody" to mapOf("Defence" to 1))
        val report = fillRequirements(pages, leads, reqs, entries, mapOf("bronze armour" to "Bronze equipment"))
        assertEquals(mapOf("Defence" to 10, "Strength" to 20), reqs["Black mask"])            // named directly
        assertEquals(mapOf("Defence" to 65), reqs["Bandos chestplate"])                       // its lead links the set
        assertEquals(null, reqs["Bandos boots"])                                              // only mentions a set item
        assertEquals(mapOf("Defence" to 1), reqs["Bronze platebody"])                         // set via a redirect
        assertEquals(mapOf("Defence" to 1), reqs["Bronze platebody (g)"])                     // variant takes its base
        assertEquals(FillReport(fromTables = 1, fromSets = 2, fromBase = 1), report)
    }

    @Test fun unlinkedSkillWordsInProseAreNotRequirements() = assertEquals(
        mapOf("Ranged" to 80, "Agility" to 70),
        parseRequirements(lead("Requiring level 80 [[Ranged]] and 70 [[Agility]] to wield, it provides the highest Ranged Attack and Ranged Strength bonus out of any weapon for its [[attack speed]].")),
    )

    @Test fun setEntriesOnlyReachFittingSlots() {
        val entries = listOf(LevelEntry("Defence", 60, "dragon armour", emptyMap()), LevelEntry("Attack", 60, "dragon weapons", emptyMap()))
        val link = lead("It is part of the [[dragon equipment]] family.")
        val reqs = mutableMapOf<String, Map<String, Int>>()
        fillRequirements(
            listOf("Dragon dagger", "Dragon med helm"), mapOf("Dragon dagger" to link, "Dragon med helm" to link), reqs, entries,
            mapOf("dragon armour" to "Dragon equipment", "dragon weapons" to "Dragon equipment"),
            mapOf("Dragon dagger" to "weapon", "Dragon med helm" to "head"),
        )
        assertEquals(mapOf("Attack" to 60), reqs["Dragon dagger"])
        assertEquals(mapOf("Defence" to 60), reqs["Dragon med helm"])
    }

    @Test fun questsTiedToTheItem() = assertEquals(
        listOf("Recipe for Disaster"),
        relatedQuests(
            lead("Barrows gloves can be bought from the [[Culinaromancer's Chest]] after completing [[Recipe for Disaster]]. They look like [[gloves]]."),
            setOf("Recipe for Disaster", "Dragon Slayer I"),
        ),
    )
}
