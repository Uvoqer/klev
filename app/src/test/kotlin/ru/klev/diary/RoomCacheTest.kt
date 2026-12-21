package ru.klev.diary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.klev.core.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val trip = FishingTrip("Шарташ", LocalDate.of(2026, 12, 1), Method.FLOAT,
        catches = listOf(CatchEntry("Щука", 1, 1200), CatchEntry("Окунь", 3, 840, "Блесна", -20, 320)),
        archiveOn = LocalDate.of(2027, 1, 1))

    @Test fun importUpdateReplaceAndDelete() = runBlocking {
        val file = File(folder.root, "trips.json")
        val legacy = FileStorage(file) {}
        legacy.save(listOf(trip))
        val original = file.readText()
        val db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            val cache = RoomCache(db.trips(), legacy, Dispatchers.IO) {}
            withTimeout(10000) {
                cache.load()
                assertEquals(trip, cache.get(trip.uid))
                val edit = trip.copy(catches = trip.catches.drop(1), method = Method.FEEDER)
                cache.save(edit)
                assertEquals(listOf(edit), cache.trips.first())
                val another = trip.copy(uid = UUID.randomUUID(), finished = true)
                cache.replace(listOf(another, edit))
                assertEquals(listOf(edit, another), cache.trips.first())
                cache.delete(trip.uid)
                cache.load()
                assertNull(cache.get(trip.uid))
                assertEquals(listOf(another), cache.trips.first())
                assertEquals(original, file.readText())
            }
        } finally { db.close() }
    }

    @Test fun badFileDoesNotMarkImportAsComplete() = runBlocking {
        val file = File(folder.root, "trips.json")
        file.writeText("{broken")
        val db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        try {
            val cache = RoomCache(db.trips(), FileStorage(file) {}, Dispatchers.IO) {}
            try {
                cache.load()
                fail("Invalid journal was accepted")
            } catch (e: IOException) {
                assertNull(db.trips().imported())
            }
            file.writeText("[" + trip.json + ",{}]")
            assertEquals(1, cache.load())
            assertEquals(trip, cache.get(trip.uid))
        } finally { db.close() }
    }
}
