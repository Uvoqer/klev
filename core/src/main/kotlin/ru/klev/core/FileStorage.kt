package ru.klev.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException

fun interface LogSink { fun write(message: String) }

/** Вызывается последовательно из репозитория. Сначала заменяем файл, затем снимок в памяти. */
class FileStorage(private val file: File, private val log: LogSink) {
    private val byId = linkedMapOf<UUID, FishingTrip>()
    val items: List<FishingTrip> get() = byId.values.toList()

    // Снимок для дневника. Полная история остаётся доступной для статистики.
    fun currentTrips(on: java.time.LocalDate) = items.filterNot { it.archivedOn(on) }

    fun get(uid: UUID): FishingTrip? = byId[uid]

    fun load(): Int {
        val restored = linkedMapOf<UUID, FishingTrip>()
        var skipped = 0
        log.write(if (file.exists()) "Reading journal" else "First start: empty journal")
        if (file.exists()) {
            val rows = try {
                JSONArray(file.readText())
            } catch (e: JSONException) {
                throw IOException("Повреждён файл дневника", e)
            }
            for (i in 0 until rows.length()) {
                val trip = rows.optJSONObject(i)?.let { FishingTrip.parse(it) }
                if (trip != null) restored[trip.uid] = trip else skipped++
            }
            if (skipped > 0) {
                val backup = File(file.parentFile, file.name + ".bak")
                if (!backup.exists()) file.copyTo(backup)
            }
        }
        byId.clear()
        byId.putAll(restored)
        log.write("Loaded ${byId.size} trips, skipped $skipped")
        return skipped
    }

    fun add(trip: FishingTrip) = save(items.filterNot { it.uid == trip.uid } + trip)

    fun delete(uid: UUID) {
        if (uid in byId) save(items.filterNot { it.uid == uid })
    }

    fun save(trips: List<FishingTrip>) {
        log.write("Saving ${trips.size} trips")
        val unique = trips.associateBy { it.uid }
        val rows = JSONArray()
        unique.values.forEach { rows.put(it.json) }
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            temp.outputStream().use {
                it.write(rows.toString().toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        byId.clear()
        byId.putAll(unique)
        log.write("Saved ${unique.size} trips")
    }
}
