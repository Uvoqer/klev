package ru.klev.diary

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.room.Room
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import ru.klev.core.*
import timber.log.Timber

class KlevApp : Application() {
    val graph by lazy { AppGraph(this) }
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
    }
}

class AppGraph(context: Context) {
    private val storage = FileStorage(File(context.filesDir, "trips.json")) { Timber.d(it) }
    private val database = Room.databaseBuilder(context, JournalDatabase::class.java, "journal.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("klev"))
    private val log = LogSink { Timber.d(it) }
    private val cache = RoomCache(database.trips(), storage, Dispatchers.IO, log)
    private val repository = SyncRepository(cache, Outbox(File(context.filesDir, "changes.json")),
        scope, Dispatchers.IO, java.time.Clock.systemUTC(), retryMillis = 15_000, log = log)
    private val createBackend: (Scheme, String) -> Backend = { scheme, token ->
        val prefs = context.getSharedPreferences("installation", Context.MODE_PRIVATE)
        val device = prefs.getString("device", null)?.let(UUID::fromString)
            ?: UUID.randomUUID().also { prefs.edit { putString("device", it.toString()) } }
        val failures = if (BuildConfig.DEBUG) BuildConfig.FAIL_PERCENT else 0
        CourseBackend(courseApi(scheme, token, failPercent = failures), device)
    }
    val factory = viewModelFactory { initializer { JournalViewModel(repository, createBackend) } }
}

sealed interface Event {
    data object Saved : Event
    data class Message(val text: String) : Event
}

class JournalViewModel(
    private val repository: SyncRepository,
    private val createBackend: (Scheme, String) -> Backend
) : ViewModel() {
    private val current = MutableStateFlow(JournalState())
    val state = current.asStateFlow()
    private val messages = Channel<Event>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()

    init {
        viewModelScope.launch(CoroutineName("network-notices")) {
            repository.notices.collect { messages.send(Event.Message(it)) }
        }
        viewModelScope.launch(CoroutineName("sync-status")) {
            repository.sync.collect { dispatch(JournalAction.Sync(it)) }
        }
        load()
    }

    fun connect(scheme: Scheme, token: String) {
        viewModelScope.launch(CoroutineName("connect")) {
            try {
                repository.connect(createBackend(scheme, token))
            } catch (e: IOException) {
                Timber.w(e, "Could not start sync")
                messages.send(Event.Message("Не удалось открыть очередь синхронизации"))
            }
        }
    }

    fun refresh() = repository.refresh()

    fun disconnect() {
        viewModelScope.launch { repository.disconnect() }
    }

    fun dispatch(action: JournalAction) {
        current.update { reduce(it, action) }
    }

    fun load() {
        dispatch(JournalAction.Load)
        val id = current.value.request
        viewModelScope.launch(CoroutineName("load-trips")) {
            try {
                val skipped = repository.load()
                repository.trips
                    .catch { failure ->
                        Timber.e(failure, "Observing journal")
                        dispatch(JournalAction.LoadFailed(id))
                    }
                    .takeWhile { id == current.value.request }
                    .collect { trips ->
                        if (current.value.phase == Phase.LOADING) dispatch(JournalAction.Loaded(id, skipped, trips))
                        else dispatch(JournalAction.Received(trips))
                    }
            } catch (e: IOException) {
                Timber.e(e, "Reading journal")
                dispatch(JournalAction.LoadFailed(id))
            }
        }
    }

    fun save(trip: FishingTrip) = write(JournalAction.Save(trip), Event.Saved) { repository.save(trip) }

    fun delete(id: UUID) = write(JournalAction.Delete(id), Event.Message("Рыбалка удалена")) { repository.delete(id) }

    private fun write(action: JournalAction, success: Event, operation: suspend () -> Unit) {
        if (current.value.phase != Phase.READY) return
        dispatch(action)
        viewModelScope.launch(CoroutineName("write-trip")) {
            val result = try {
                operation()
                dispatch(JournalAction.WriteFinished)
                success
            } catch (e: IOException) {
                dispatch(JournalAction.WriteFailed)
                Timber.e(e, "Writing journal")
                Event.Message("Не удалось сохранить изменения. Проверьте свободное место.")
            }
            messages.send(result)
        }
    }
}
