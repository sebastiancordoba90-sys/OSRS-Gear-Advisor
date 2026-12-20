package gearadvisor.pipeline

/** Skills as the Wiki links them. Runecraft is also linked as Runecrafting. */
val SKILLS = listOf(
    "Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic", "Runecraft", "Hitpoints", "Crafting", "Mining",
    "Smithing", "Fishing", "Cooking", "Firemaking", "Woodcutting", "Agility", "Herblore", "Thieving", "Fletching",
    "Slayer", "Farming", "Construction", "Hunter", "Sailing",
)

private val SKILL_ALT = SKILLS.joinToString("|") + "|Runecrafting"
// A linked skill; an unlinked skill name only right next to its level ("Attack level of 60", "60 attack"); or a level.
// Unlinked names elsewhere ("the highest Ranged Attack bonus") are prose, not requirements.
private val TOKEN = Regex(
    """\[\[($SKILL_ALT)(?:\|[^\]]*)?]]|\b($SKILL_ALT)\b(?=\s+level\s+of\s+\d)|(?<![\d,.])(\d{1,2})(?![\d,.%])(?:\s+(?i:($SKILL_ALT))\b)?"""
)
private val LEVEL_OF = Regex("""^\s*level\s+of\s+(\d{1,2})\b""", RegexOption.IGNORE_CASE)
private val REQUIRES = Regex("""\b(requir(e|es|ed|ing)|must have|who have|needs?)\b""", RegexOption.IGNORE_CASE)
private val WEARING = Regex("""\b(wield|wear|worn|equip|use[ds]?\b|using|don)""", RegexOption.IGNORE_CASE)
private val SKILL_SET = (SKILLS + "Runecrafting").toSet()
private val CREATION = Regex("""\b(creat|made by|making|to make|smith|craft|fletch|assembl|combin|imbu)""", RegexOption.IGNORE_CASE)
private val LINK = Regex("""\[\[([^|\]#]+)(?:#[^|\]]*)?(?:\|[^\]]*)?]]""")

/** The lead's prose: templates (the infobox, notes), refs, comments and files removed. */
fun leadProse(wikitext: String): String {
    val sb = StringBuilder()
    var depth = 0
    var i = 0
    val t = wikitext.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""<ref[^>]*/>|<ref[^>]*>.*?</ref>""", RegexOption.DOT_MATCHES_ALL), "")
    while (i < t.length) {
        when {
            t.startsWith("{{", i) -> { depth++; i += 2 }
            t.startsWith("}}", i) && depth > 0 -> { depth--; i += 2 }
            else -> { if (depth == 0) sb.append(t[i]); i++ }
        }
    }
    return sb.toString().replace(Regex("""\[\[File:[^\]]*]]"""), "").trim()
}

private fun sentences(prose: String) = prose.split(Regex("""(?<=[.!?])\s+(?=[A-Z'\[])|\n+""")).filter { it.isNotBlank() }

/**
 * Skill levels needed to wear or use an item, read from sentences such as "requires an [[Attack]] level of 70",
 * "requires 70 [[Defence]] and [[Ranged]]" or "requires level 61 [[Mining]] to use and 60 [[Attack]] to wield".
 * Only sentences about wearing or using the item count; sentences about making it ("Creating it requires 90 Crafting")
 * or about something else ("dropped by gargoyles (75 Slayer required)") are ignored. Links to anything but a skill are
 * masked first, so "[[Dragon Slayer I]]" is never read as the Slayer skill.
 */
fun parseRequirements(lead: String): Map<String, Int> {
    val out = LinkedHashMap<String, Int>()
    for (raw in sentences(leadProse(lead))) {
        val s = LINK.replace(raw) { m -> if (m.groupValues[1].trim() in SKILL_SET) m.value else "‹link›" }
        if (!WEARING.containsMatchIn(s)) continue
        val req = REQUIRES.find(s) ?: continue
        if (CREATION.containsMatchIn(s.substring(0, req.range.first))) continue
        // Read the whole clause around the requirement word, so "Level 65 [[Defence]] is required to wield" counts too.
        val clauseStart = s.lastIndexOfAny(charArrayOf(',', ';', ':'), req.range.first).let { if (it < 0) 0 else it + 1 }
        val part = s.substring(clauseStart)
        var last: Int? = null
        val pending = mutableListOf<String>()
        for (m in TOKEN.findAll(part)) {
            val skill = (m.groupValues[1].ifEmpty { m.groupValues[2] }).let { if (it == "Runecrafting") "Runecraft" else it }
            if (skill.isNotEmpty()) {
                val after = LEVEL_OF.find(part.substring(m.range.last + 1))
                val level = after?.groupValues?.get(1)?.toInt() ?: last
                if (level != null) out.putIfAbsent(skill, level) else pending += skill
                if (after != null) {
                    last = after.groupValues[1].toInt()
                    pending.forEach { out.putIfAbsent(it, last!!) }
                    pending.clear()
                }
            } else {
                val n = m.groupValues[3].toInt()
                if (n !in 1..99) continue
                pending.forEach { out.putIfAbsent(it, n) }
                pending.clear()
                last = n
                val lower = m.groupValues[4]
                if (lower.isNotEmpty()) {
                    val name = SKILLS.firstOrNull { it.equals(lower, true) } ?: if (lower.equals("Runecrafting", true)) "Runecraft" else null
                    name?.let { out.putIfAbsent(it, n) }
                }
            }
        }
    }
    return out
}

/** Quests the lead ties to wearing or obtaining the item ("requires completion of [[Dragon Slayer I]]"). */
fun relatedQuests(lead: String, questNames: Set<String>): List<String> {
    val out = LinkedHashSet<String>()
    for (s in sentences(leadProse(lead))) {
        if (!Regex("""requir|complet|reward|after|during""", RegexOption.IGNORE_CASE).containsMatchIn(s)) continue
        LINK.findAll(s).map { it.groupValues[1].trim().replaceFirstChar(Char::uppercase) }
            .filter { it in questNames }.forEach { out += it }
    }
    return out.toList()
}
