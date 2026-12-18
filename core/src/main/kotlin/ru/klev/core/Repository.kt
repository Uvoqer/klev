package ru.klev.core

import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface TripRepository {
    val notices: Flow<String> get() = emptyFlow()
    val trips: Flow<List<FishingTrip>>
    suspend fun load(): Int
    suspend fun get(uid: UUID): FishingTrip?
    suspend fun save(trip: FishingTrip)
    suspend fun delete(uid: UUID)
}

interface TripCache : TripRepository {
    suspend fun replace(items: List<FishingTrip>)
}

class LocalRepository(
    private val storage: FileStorage,
    private val io: CoroutineDispatcher
) : TripCache {
    private val mutex = Mutex()
    private val snapshot = MutableStateFlow<List<FishingTrip>>(emptyList())
    override val trips = snapshot.asStateFlow()
    private var loaded = false

    private suspend fun <T> access(block: () -> T) = withContext(io) {
        mutex.withLock { block() }
    }

    private fun publish() {
        snapshot.value = storage.items.sortedWith(
            compareBy<FishingTrip> { it.finished }.thenByDescending { it.date }
        )
    }

    override suspend fun load() = access {
        val skipped = storage.load()
        loaded = true
        publish()
        skipped
    }

    override suspend fun replace(items: List<FishingTrip>) = access {
        check(loaded)
        storage.save(items)
        publish()
    }

    override suspend fun get(uid: UUID) = access {
        check(loaded)
        storage.get(uid)
    }

    override suspend fun save(trip: FishingTrip) = access {
        check(loaded)
        storage.add(trip)
        publish()
    }

    override suspend fun delete(uid: UUID) = access {
        check(loaded)
        storage.delete(uid)
        publish()
    }
}
