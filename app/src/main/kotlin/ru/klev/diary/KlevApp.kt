package ru.klev.diary

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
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
    private val cache = LocalRepository(storage, Dispatchers.IO)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("klev"))
    private val log = LogSink { Timber.d(it) }
    private val service = StubService(log, latency = 450, failEvery = 3)
    private val repository = StubRepository(cache, service, scope, log)
    val factory = viewModelFactory { initializer { JournalViewModel(repository) } }
}

sealed interface Event {
    data object Saved : Event
    data class Message(val text: String) : Event
}

class JournalViewModel(private val repository: TripRepository) : ViewModel() {
    private val current = MutableStateFlow(JournalState())
    val state = current.asStateFlow()
    private val messages = Channel<Event>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()

    init {
        viewModelScope.launch(CoroutineName("observe-trips")) {
            repository.trips.collect { if (current.value.phase != Phase.LOADING) dispatch(JournalAction.Received(it)) }
        }
        viewModelScope.launch(CoroutineName("network-notices")) {
            repository.notices.collect { messages.send(Event.Message(it)) }
        }
        load()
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
                dispatch(JournalAction.Loaded(id, skipped, repository.trips.first()))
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
