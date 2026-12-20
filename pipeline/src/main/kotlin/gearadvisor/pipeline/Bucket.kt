package gearadvisor.pipeline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Rows per Bucket request; the Wiki serves at most 5,000. */
const val BUCKET_PAGE = 5_000

/**
 * Reads every row of a Wiki Bucket (the Wiki's structured data tables, e.g. infobox_bonuses), paging in a stable order.
 * [where] is an optional chain such as ".where('equipment_slot','head')".
 */
fun WikiClient.bucket(name: String, fields: List<String>, where: String = ""): List<JsonObject> {
    // The Wiki only sorts by a selected field, and stable paging needs the sort.
    val select = (fields + "page_name_sub").distinct().joinToString(",") { "'$it'" }
    val rows = mutableListOf<JsonObject>()
    var offset = 0
    while (true) {
        val query = "bucket('$name').select($select)$where" +
            ".orderBy('page_name_sub','asc').limit($BUCKET_PAGE).offset($offset).run()"
        val root = Json.parseToJsonElement(get(mapOf("action" to "bucket", "format" to "json", "query" to query))).jsonObject
        root["error"]?.let { error("Bucket query failed: ${it.jsonPrimitive.content}\n  $query") }
        val page = root["bucket"]?.jsonArray?.map { it.jsonObject } ?: emptyList()
        rows += page
        if (page.size < BUCKET_PAGE) return rows
        offset += BUCKET_PAGE
    }
}

// Bucket JSON conventions: a BOOLEAN field is present (as "") when true and absent when false; numbers may arrive as
// numbers or strings; repeated fields arrive as arrays.

fun JsonObject.flag(key: String): Boolean = containsKey(key)

fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

fun JsonObject.int(key: String): Int = text(key)?.trim()?.removePrefix("+")?.toDoubleOrNull()?.toInt() ?: 0

fun JsonObject.double(key: String): Double = text(key)?.trim()?.removePrefix("+")?.toDoubleOrNull() ?: 0.0

fun JsonObject.list(key: String): List<String> = when (val v = this[key]) {
    is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.content }
    is JsonPrimitive -> listOf(v.content)
    else -> emptyList()
}
