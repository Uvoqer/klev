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
    private val repository = LocalRepository(storage, Dispatchers.IO)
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
        viewModelScope.launch {
            repository.trips.collect { dispatch(JournalAction.Received(it)) }
        }
        load()
    }

    private fun dispatch(action: JournalAction) {
        current.update { reduce(it, action) }
    }

    fun load() {
        dispatch(JournalAction.Load)
        viewModelScope.launch {
            try {
                val skipped = repository.load()
                dispatch(JournalAction.Received(repository.trips.first()))
                dispatch(JournalAction.Loaded(skipped))
            } catch (e: IOException) {
                Timber.e(e, "Reading journal")
                dispatch(JournalAction.LoadFailed)
            }
        }
    }

    fun save(trip: FishingTrip) = write(Event.Saved) { repository.save(trip) }

    fun delete(id: UUID) = write(Event.Message("Рыбалка удалена")) { repository.delete(id) }

    private fun write(success: Event, operation: suspend () -> Unit) {
        if (current.value.phase != Phase.READY) return
        dispatch(JournalAction.Writing)
        viewModelScope.launch {
            val result = try {
                operation()
                success
            } catch (e: IOException) {
                Timber.e(e, "Writing journal")
                Event.Message("Не удалось сохранить изменения. Проверьте свободное место.")
            } finally {
                dispatch(JournalAction.WriteFinished)
            }
            messages.send(result)
        }
    }
}
