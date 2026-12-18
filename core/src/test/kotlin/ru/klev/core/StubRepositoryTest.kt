package ru.klev.core

import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StubRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun failedFirstRequestKeepsSecondEditAndNotifiesOnce() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        val remote = object : TripService {
            override suspend fun fetch() = emptyList<FishingTrip>()
            override suspend fun send(trip: FishingTrip) {
                if (trip.note.isEmpty()) {
                    started.complete(Unit)
                    release.await()
                    throw IOException("offline")
                }
                done.complete(Unit)
            }
            override suspend fun remove(uid: UUID) = Unit
        }
        val cache = LocalRepository(FileStorage(File(folder.root, "trips.json")) {}, Dispatchers.IO)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val repo = StubRepository(cache, remote, scope) {}
            val trip = FishingTrip("Озеро", LocalDate.of(2026, 8, 2), Method.FEEDER)
            val edited = trip.copy(note = "Ветер")
            withTimeout(5000) {
                repo.load()
                repo.save(trip)
                started.await()
                repo.save(edited)
                assertEquals(edited, repo.get(trip.uid))
                release.complete(Unit)
                done.await()
                assertTrue(repo.notices.first().contains("телефоне"))
                assertNull(withTimeoutOrNull(100) { repo.notices.first() })
                cache.load()
                assertEquals(listOf(edited), repo.trips.first())
                cache.replace(emptyList())
                assertNull(repo.get(trip.uid))
            }
        } finally {
            scope.cancel()
        }
    }
}
