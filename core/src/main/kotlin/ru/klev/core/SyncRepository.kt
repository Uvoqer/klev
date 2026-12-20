package ru.klev.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

sealed interface Change {
    val time: Long
    data class Put(val trip: FishingTrip, override val time: Long) : Change
    data class Remove(val uid: UUID, override val time: Long) : Change
}

fun interface Backend {
    suspend fun synchronize(change: Change?): List<FishingTrip>
}

class LoginRequired : IOException()
enum class SyncStatus { LOCAL, SYNCING, CURRENT, RETRYING, SIGN_IN }

// An absent file means the user has never enabled sync. An empty array means caught up.
class Outbox(private val file: File) {
    fun read(): List<Change>? {
        if (!file.exists()) return null
        return try {
            val rows = JSONArray(file.readText())
            List(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                val time = row.getLong("time")
                if (row.has("remove")) Change.Remove(UUID.fromString(row.getString("remove")), time)
                else Change.Put(FishingTrip.parse(row.getJSONObject("put"))
                    ?: throw IOException("Invalid queued trip"), time)
            }
        } catch (e: JSONException) {
            throw IOException("Invalid queue", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid ID", e)
        }
    }

    fun write(items: List<Change>) {
        val rows = JSONArray()
        for (item in items) {
            val row = JSONObject().put("time", item.time)
            when (item) {
                is Change.Put -> row.put("put", item.trip.json)
                is Change.Remove -> row.put("remove", item.uid.toString())
            }
            rows.put(row)
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { it.write(rows.toString().toByteArray()); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}

private fun List<FishingTrip>.applying(changes: List<Change>): List<FishingTrip> {
    val byId = associateByTo(linkedMapOf()) { it.uid }
    for (change in changes) when (change) {
        is Change.Put -> byId[change.trip.uid] = change.trip
        is Change.Remove -> byId.remove(change.uid)
    }
    return byId.values.toList()
}

class SyncRepository(
    private val cache: TripCache,
    private val outbox: Outbox,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val clock: Clock,
    private val retryMillis: Long,
    private val log: LogSink
) : TripRepository by cache {
    private val lock = Mutex()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val messages = Channel<String>(Channel.UNLIMITED)
    override val notices = messages.receiveAsFlow()
    private val status = MutableStateFlow(SyncStatus.LOCAL)
    val sync = status.asStateFlow()
    private var queue: List<Change>? = null
    private var worker: Job? = null
    private var lastTime = 0L

    override suspend fun load(): Int = withContext(io) {
        lock.withLock {
            val skipped = cache.load()
            queue = outbox.read()
            val changes = queue.orEmpty()
            if (changes.isNotEmpty()) {
                lastTime = changes.maxOf { it.time }
                cache.replace(cache.trips.first().applying(changes))
            }
            skipped
        }
    }

    override suspend fun save(trip: FishingTrip) = record({ Change.Put(trip, it) }) { cache.save(trip) }

    override suspend fun delete(uid: UUID) = record({ Change.Remove(uid, it) }) { cache.delete(uid) }

    private suspend fun record(change: (Long) -> Change, write: suspend () -> Unit) = withContext(io) {
        lock.withLock {
            val previous = queue
            if (previous == null) return@withLock write()
            lastTime = maxOf(clock.instant().epochSecond, lastTime + 1)
            val next = previous + change(lastTime)
            // Persist first. If the process dies between writes, load() replays the intent.
            withContext(NonCancellable) {
                outbox.write(next)
                try {
                    write()
                } catch (error: IOException) {
                    outbox.write(previous)
                    throw error
                }
                queue = next
                wake.trySend(Unit)
                Unit
            }
        }
    }

    suspend fun connect(backend: Backend) = withContext(io) {
        lock.withLock {
            if (worker?.isActive == true) return@withLock
            if (queue == null) {
                lastTime = clock.instant().epochSecond
                val initial = cache.trips.first().map { Change.Put(it, lastTime) }
                outbox.write(initial)
                queue = initial
            }
            status.value = SyncStatus.SYNCING
            worker = scope.launch(io + CoroutineName("sync-journal")) {
                for (signal in wake) drain(backend)
            }
            wake.trySend(Unit)
            Unit
        }
    }

    fun refresh() { wake.trySend(Unit) }

    suspend fun disconnect() = withContext(io) {
        val previous = lock.withLock { worker }
        previous?.cancelAndJoin()
        lock.withLock {
            if (worker === previous) {
                worker = null
                status.value = SyncStatus.LOCAL
            }
        }
    }

    private suspend fun drain(backend: Backend) {
        var warned = false
        do {
            val head = lock.withLock { queue?.firstOrNull() }
            try {
                status.value = SyncStatus.SYNCING
                // Network waits never hold the local write lock.
                val remote = backend.synchronize(head)
                currentCoroutineContext().ensureActive()
                val empty = lock.withLock {
                    val pending = queue.orEmpty().drop(if (head == null) 0 else 1)
                    // Edits made during the request have not reached the server yet.
                    cache.replace(remote.applying(pending))
                    outbox.write(pending)
                    queue = pending
                    pending.isEmpty()
                }
                warned = false
                if (empty) {
                    status.value = SyncStatus.CURRENT
                    return
                }
            } catch (e: LoginRequired) {
                status.value = SyncStatus.SIGN_IN
                messages.send("Нужен повторный вход. Данные остались на телефоне.")
                throw CancellationException("Login required")
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                log.write("Sync failed: " + e.javaClass.simpleName)
                status.value = SyncStatus.RETRYING
                if (!warned) messages.send("Синхронизация отложена. Данные на телефоне.")
                warned = true
                delay(retryMillis)
            }
        } while (true)
    }
}
