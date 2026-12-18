package ru.klev.core

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface TripService {
    suspend fun fetch(): List<FishingTrip>
    suspend fun send(trip: FishingTrip)
    suspend fun remove(uid: UUID)
}

class StubService(private val log: LogSink, private val latency: Long, private val failEvery: Int) : TripService {
    private val data = mutableMapOf<UUID, FishingTrip>()
    private var writes = 0

    override suspend fun fetch(): List<FishingTrip> {
        log.write("GET trips")
        delay(latency)
        return data.values.toList()
    }

    override suspend fun send(trip: FishingTrip) {
        log.write("PUT trip " + trip.uid)
        delay(latency)
        if (failEvery > 0 && ++writes % failEvery == 0) throw IOException("Simulated outage")
        data[trip.uid] = trip
    }

    override suspend fun remove(uid: UUID) {
        log.write("DELETE trip " + uid)
        delay(latency)
        data.remove(uid)
    }
}

// The in-memory backend is a mirror. A failed request never rolls back the file.
class StubRepository(
    private val cache: TripCache,
    private val service: TripService,
    scope: CoroutineScope,
    private val log: LogSink
) : TripRepository by cache {
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val messages = Channel<String>(Channel.UNLIMITED)
    override val notices = messages.receiveAsFlow()
    private val lock = Mutex()

    init {
        scope.launch(CoroutineName("stub-requests")) {
            for (command in commands) {
                try {
                    command()
                } catch (e: IOException) {
                    log.write("Network: " + e.message)
                    messages.send("Нет связи. Данные сохранены на телефоне.")
                }
            }
        }
    }

    override suspend fun load(): Int = lock.withLock {
        val skipped = cache.load()
        commands.send { log.write("Remote count: " + service.fetch().size) }
        skipped
    }

    override suspend fun save(trip: FishingTrip) = lock.withLock {
        cache.save(trip)
        commands.send { service.send(trip) }
    }

    override suspend fun delete(uid: UUID) = lock.withLock {
        cache.delete(uid)
        commands.send { service.remove(uid) }
    }
}
