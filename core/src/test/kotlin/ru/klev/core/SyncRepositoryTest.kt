package ru.klev.core

import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SyncRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val trip = FishingTrip("Озеро", LocalDate.of(2026, 12, 1), Method.SPINNING)
    private fun repository(scope: CoroutineScope) = SyncRepository(
        LocalRepository(FileStorage(File(folder.root, "trips.json")) {}, Dispatchers.IO),
        Outbox(File(folder.root, "changes.json")), scope, Dispatchers.IO, Clock.systemUTC(), 30, {}
    )

    @Test fun retryIsFifoAndNetworkDoesNotBlockOrEraseEdits() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val start = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val requests = mutableListOf<String>()
        val edited = trip.copy(note = "Ветер")
        val remote = Backend { cmd ->
            val item = (cmd as? Change.Put)?.trip
            if (item != null) requests.add(item.note)
            when {
                item == null -> listOf(edited)
                requests.size == 1 -> {
                    start.complete(Unit)
                    resume.await()
                    throw IOException("offline")
                }
                item == trip -> listOf(trip)
                else -> {
                    second.complete(Unit)
                    finish.await()
                    listOf(edited)
                }
            }
        }
        try {
            withTimeout(5000) {
                val repo = repository(scope)
                repo.load()
                repo.save(trip)
                repo.connect(remote)
                start.await()
                repo.save(edited)
                resume.complete(Unit)
                second.await()
                assertEquals(edited, repo.get(trip.uid))
                assertEquals(listOf("", "", "Ветер"), requests)
                finish.complete(Unit)
                repo.sync.first { it == SyncStatus.CURRENT }
                assertEquals(listOf(edited), repo.trips.first())
                repo.disconnect()
            }
        } finally { scope.cancel() }
    }

    @Test fun deletionSurvivesProcessRestartWhileOffline() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            withTimeout(5000) {
                val repo = repository(scope)
                repo.load()
                repo.save(trip)
                repo.connect { throw IOException() }
                repo.notices.first()
                repo.disconnect()
                repo.delete(trip.uid)
                val restored = repository(scope)
                restored.load()
                assertNull(restored.get(trip.uid))
                val commands = mutableListOf<Change>()
                restored.connect { op ->
                    if (op != null) commands.add(op)
                    if (op is Change.Put) listOf(trip) else emptyList()
                }
                restored.sync.first { it == SyncStatus.CURRENT }
                assertTrue(commands.first() is Change.Put)
                assertEquals(trip.uid, (commands.last() as Change.Remove).uid)
                assertTrue(restored.trips.first().isEmpty())
            }
        } finally { scope.cancel() }
    }
}
