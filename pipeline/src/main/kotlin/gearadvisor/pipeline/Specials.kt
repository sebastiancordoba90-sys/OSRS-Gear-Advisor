package gearadvisor.pipeline

/** A weapon's special attack: the energy it takes (the least, when the Wiki gives a range) and what it does. */
data class Special(val energy: Int, val text: String)

/**
 * The Wiki's "Special attacks" page: one small table per weapon, headed `{{plink|Dragon warhammer}}`, with "Energy used"
 * and "Tooltip" (else "Description") rows. Weapons without an energy cost (non-combat ones like Lumber Up still have
 * one) are skipped; a table can head several weapons that share the attack.
 */
fun parseSpecials(raw: String): Map<String, Special> {
    val out = LinkedHashMap<String, Special>()
    for (table in raw.split("\n{|").drop(1)) {
        val body = table.substringBefore("\n|}")
        val lines = body.lines()
        val header = lines.takeWhile { !it.startsWith("|-") }.joinToString(" ")
        val names = Regex("""\{\{plink\|([^}|]+)""").findAll(header).map { it.groupValues[1].trim() }.toList()
        if (names.isEmpty()) continue
        val fields = HashMap<String, String>()
        var label: String? = null
        val value = StringBuilder()
        fun flush() {
            label?.let { fields.putIfAbsent(it, value.toString().trim()) }
            label = null
            value.setLength(0)
        }
        for (line in lines) {
            when {
                line.startsWith("|-") -> flush()
                line.startsWith("!") && !line.contains("plink") -> { flush(); label = line.removePrefix("!").trim().lowercase() }
                label != null && line.startsWith("|") && !line.contains("rowspan") -> value.append(line.removePrefix("|")).append(' ')
                label != null && value.isNotEmpty() -> value.append(line).append(' ')
            }
        }
        flush()
        val energy = Regex("""\d+""").find(fields["energy used"] ?: continue)?.value?.toIntOrNull() ?: continue
        val text = plain(fields["tooltip"]?.takeIf { it.isNotBlank() } ?: fields["description"].orEmpty())
        for (n in names) out.putIfAbsent(n, Special(energy, text))
    }
    return out
}

/** Wikitext to plain text: links to their words, templates and tags and bold dropped. */
private fun plain(s: String): String = s
    .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]*)]]"""), "$1")
    .replace(Regex("""\{\{[^}]*}}"""), "")
    .replace(Regex("""<[^>]+>"""), " ")
    .replace("'''", "").replace("''", "")
    .replace(Regex("""\s+"""), " ")
    .trim()
    .take(220)
