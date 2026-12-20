package gearadvisor.pipeline

/**
 * What a dataset refresh changed, for the refresh's console output and the Plugin Hub update PR: items added and
 * removed (by id), items whose row changed (stats, requirements, sources, tags), and the ladders and monsters.
 * Works on the dataset file's lines: one item, ladder or monster per line.
 */
data class DatasetDiff(
    val added: List<String>,
    val removed: List<String>,
    val changed: List<String>,
    val ladderLines: Pair<Int, Int>,
    val monsterLines: Pair<Int, Int>,
) {
    val empty get() = added.isEmpty() && removed.isEmpty() && changed.isEmpty() &&
        ladderLines.first == ladderLines.second && monsterLines.first == monsterLines.second

    /** Markdown, at most `limit` names per list. */
    fun summary(limit: Int = 15): String = buildString {
        if (empty) {
            append("No item, ladder or monster changes.\n")
            return@buildString
        }
        fun list(title: String, names: List<String>) {
            if (names.isEmpty()) return
            append("**$title (${names.size}):** ")
            append(names.take(limit).joinToString(", "))
            if (names.size > limit) append(", and ${names.size - limit} more")
            append("\n\n")
        }
        list("Added", added)
        list("Removed", removed)
        list("Changed", changed)
        append("Ladder rows: ${ladderLines.first} → ${ladderLines.second}. Monsters: ${monsterLines.first} → ${monsterLines.second}.\n")
    }
}

private val ITEM_LINE = Regex("""^\{"id":(\d+),"name":"((?:[^"\\]|\\.)*)"""")

fun datasetDiff(oldLines: List<String>, newLines: List<String>): DatasetDiff {
    fun items(lines: List<String>): Map<Int, Pair<String, String>> = lines.mapNotNull { l ->
        val row = l.trim().removeSuffix(",")
        ITEM_LINE.find(row)?.let { m -> m.groupValues[1].toInt() to (m.groupValues[2] to row) }
    }.toMap()
    fun count(lines: List<String>, marker: String) = lines.count { it.trimStart().startsWith(marker) }
    val old = items(oldLines)
    val new = items(newLines)
    val added = (new.keys - old.keys).sorted().map { new.getValue(it).first }
    val removed = (old.keys - new.keys).sorted().map { old.getValue(it).first }
    val changed = (new.keys intersect old.keys).sorted().filter { new.getValue(it).second != old.getValue(it).second }
        .map { new.getValue(it).first }
    return DatasetDiff(added, removed, changed,
        count(oldLines, "{\"key\":") to count(newLines, "{\"key\":"),
        count(oldLines, "{\"name\":") to count(newLines, "{\"name\":"))
}
