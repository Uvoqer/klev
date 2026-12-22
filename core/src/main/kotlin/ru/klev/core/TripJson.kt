package ru.klev.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

val FishingTrip.json: JSONObject
    get() = JSONObject().apply {
        put("uid", uid.toString())
        put("place", place)
        if (color != -1) put("color", color)
        put("date", date.toString())
        archiveOn?.let { put("archiveOn", it.toString()) }
        if (method != Method.SPINNING) put("method", method.name)
        put("finished", finished)
        put("note", note)
        put("catches", JSONArray().apply {
            for (entry in catches) put(JSONObject().apply {
                put("species", entry.species)
                put("count", entry.count)
                entry.totalGrams?.let { put("totalGrams", it) }
                entry.largestGrams?.let { put("largestGrams", it) }
                put("bait", entry.bait)
                if (entry.color != -1) put("color", entry.color)
            })
        })
    }

private fun JSONObject.string(key: String, default: String? = null): String {
    if (isNull(key) && default != null) return default
    return opt(key) as? String ?: throw JSONException(key)
}

private fun JSONObject.integer(key: String): Int {
    val number = opt(key)
    if (number !is Int && number !is Long) throw JSONException(key)
    return number.toString().toIntOrNull() ?: throw JSONException(key)
}

// Идентификатор генерируется только при создании, никогда при чтении.
fun FishingTrip.Companion.parse(json: JSONObject): FishingTrip? = try {
    with(json) {
        val rawId = string("uid")
        val id = UUID.fromString(rawId)
        require(id.toString().equals(rawId, ignoreCase = true))
        val rows = if (!has("catches")) JSONArray() else getJSONArray("catches")
        FishingTrip(
            uid = id,
            place = string("place"),
            color = if (has("color")) integer("color") else -1,
            date = LocalDate.parse(string("date")),
            archiveOn = if (isNull("archiveOn")) null else LocalDate.parse(string("archiveOn")),
            method = if (!has("method")) Method.SPINNING else Method.valueOf(string("method")),
            finished = if (!has("finished")) false else opt("finished") as? Boolean
                ?: throw JSONException("finished"),
            note = string("note", ""),
            catches = List(rows.length()) { i ->
                with(rows.getJSONObject(i)) {
                    CatchEntry(
                        species = string("species"),
                        count = integer("count"),
                        totalGrams = if (isNull("totalGrams")) null else integer("totalGrams"),
                        largestGrams = if (isNull("largestGrams")) null else integer("largestGrams"),
                        bait = string("bait", ""),
                        color = if (!has("color")) -1 else integer("color")
                    )
                }
            }
        )
    }
} catch (_: JSONException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: DateTimeParseException) {
    null
}
