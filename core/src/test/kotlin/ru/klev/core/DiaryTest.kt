package ru.klev.core

import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiaryTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "trips.json")
    private fun storage() = FileStorage(file) {}
    private val first = FishingTrip("Шарташ", LocalDate.of(2026, 6, 14), Method.SPINNING,
        catches = listOf(CatchEntry("Окунь", 3, 780, "Силикон"), CatchEntry("Щука", 1, null, "", -660511)))
    private val second = FishingTrip("Исетское", LocalDate.of(2026, 7, 1), Method.FLOAT,
        finished = true, note = "Ветер", catches = listOf(CatchEntry("окунь", 1, 200)))

    @Test fun roundTripAndDefaults() {
        assertFalse(first.json.has("method"))
        assertFalse(first.json.has("color"))
        assertFalse(first.json.getJSONArray("catches").getJSONObject(0).has("color"))
        listOf(first, second, first.copy(catches = emptyList(), color = -660511)).forEach {
            assertEquals(it, FishingTrip.parse(JSONObject(it.json.toString())))
        }
    }

    @Test fun malformedInputIsRejectedWithoutReplacingId() {
        listOf("place", "date", "uid").forEach { key ->
            assertNull(FishingTrip.parse(first.json.apply { remove(key) }))
        }
        assertNull(FishingTrip.parse(first.json.put("uid", "1-1-1-1-1")))
        assertNull(FishingTrip.parse(first.json.put("place", 33)))
        assertNull(FishingTrip.parse(first.json.put("date", "2026-02-29")))
        assertNull(FishingTrip.parse(first.json.put("finished", "false")))
        assertNull(FishingTrip.parse(first.json.put("method", "unknown")))
        assertNull(FishingTrip.parse(first.json.apply {
            getJSONArray("catches").getJSONObject(0).put("count", -2)
        }))
    }

    @Test fun explicitNullWeightIsAllowed() {
        val json = first.json
        json.getJSONArray("catches").getJSONObject(1).put("totalGrams", JSONObject.NULL)
        assertEquals(first, FishingTrip.parse(json))
    }

    @Test fun archiveUsesLocalDayAndKeepsHistoryAcrossRestarts() {
        val day = first.date.plusDays(2)
        val expiring = first.copy(archiveOn = day)
        storage().save(listOf(expiring, second))
        val restored = storage().apply { load() }
        assertEquals(listOf(expiring, second), restored.currentTrips(day.minusDays(1)))
        assertEquals(listOf(second), restored.currentTrips(day))
        assertEquals(expiring, restored.get(first.uid))
        assertEquals(5L, restored.items.summary().fish)
        assertFalse(second.json.has("archiveOn"))
        assertEquals(second, FishingTrip.parse(second.json.put("archiveOn", JSONObject.NULL)))
        assertNull(FishingTrip.parse(second.json.put("archiveOn", "2026-02-31")))
    }

    @Test fun firstStartAndDuplicateId() {
        val s = storage()
        assertEquals(0, s.load())
        assertTrue(s.items.isEmpty())
        s.add(first)
        s.add(first.copy(note = "Исправлено"))
        s.delete(UUID.randomUUID())
        val afterRestart = storage().apply { load() }
        assertEquals(listOf(first.copy(note = "Исправлено")), afterRestart.items)
        afterRestart.delete(first.uid)
        assertTrue(storage().apply { load() }.items.isEmpty())
    }

    @Test fun skipsDamagedRowAndKeepsOriginalBackup() {
        file.writeText(JSONArray().put(first.json).put(JSONObject()).put(second.json).toString())
        val s = storage()
        assertEquals(1, s.load())
        assertEquals(listOf(first, second), s.items)
        assertEquals(file.readText(), File(folder.root, "trips.json.bak").readText())
    }

    @Test fun brokenFileIsNotOverwritten() {
        file.writeText("{broken")
        assertThrows(IOException::class.java) { storage().load() }
        assertEquals("{broken", file.readText())
    }

    @Test fun failedWriteLeavesPreviousState() {
        val s = storage()
        s.add(first)
        val blocked = File(folder.root, "trips.json.tmp")
        blocked.mkdir()
        assertThrows(IOException::class.java) { s.add(second) }
        assertEquals(listOf(first), s.items)
        assertEquals(listOf(first), storage().apply { load() }.items)
    }

    @Test fun summaryCountsFishWithoutWeightAndMergesCase() {
        val result = listOf(first, second).summary()
        assertEquals(5L, result.fish)
        assertEquals(980L, result.knownGrams)
        assertTrue(result.missingWeights)
        assertEquals(listOf("Окунь" to 4L, "Щука" to 1L), result.species)
        assertEquals(0L, emptyList<FishingTrip>().summary().fish)
    }

    @Test fun reducerKeepsListWhileSaving() {
        val state = JournalState(listOf(first), Phase.READY)
        val writing = reduce(state, JournalAction.Save(first))
        assertEquals(state.copy(phase = Phase.SAVING), writing)
        assertEquals(state, reduce(writing, JournalAction.WriteFinished))
    }

    @Test fun delayedFirstResultCannotReplaceNewerData() = runBlocking {
        var state = reduce(reduce(JournalState(), JournalAction.Load), JournalAction.Load)
        var naive = emptyList<FishingTrip>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        fun reply(id: Long, trip: FishingTrip) {
            naive = listOf(trip)
            state = reduce(state, JournalAction.Loaded(id, 0, naive))
        }
        val slow = async { gate.await(); reply(1, first) }
        val fast = async { reply(2, second); gate.complete(Unit) }
        fast.await()
        slow.await()
        assertEquals(listOf(first), naive)
        assertEquals(listOf(second), state.trips)
        assertEquals(state, reduce(state, JournalAction.LoadFailed(1)))
    }

    @Test fun parallelWritesAreSerializedAndPersisted() = runBlocking {
        val repo = LocalRepository(storage(), Dispatchers.IO)
        repo.load()
        (1..12).map { async(Dispatchers.Default) { repo.save(first.copy(uid = UUID.randomUUID())) } }.awaitAll()
        assertEquals(12, repo.trips.value.size)
        val fresh = LocalRepository(storage(), Dispatchers.IO)
        fresh.load()
        assertEquals(repo.trips.value, fresh.trips.value)
        fresh.delete(fresh.trips.value.first().uid)
        assertEquals(11, fresh.trips.value.size)
    }
}
