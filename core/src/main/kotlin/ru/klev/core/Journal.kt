package ru.klev.core

import java.util.UUID

enum class Phase { LOADING, READY, FAILED, SAVING, DELETING }

data class JournalState(
    val trips: List<FishingTrip> = emptyList(),
    val phase: Phase = Phase.LOADING,
    val skipped: Int = 0,
    val request: Long = 0,
    val tab: Int = 0,
    val search: String = "",
    val place: String? = null,
    val archive: Boolean = false,
    val deleting: UUID? = null,
    val baitPlace: String? = null,
    val species: String? = null,
    val report: UUID? = null,
    val includePlace: Boolean = false,
    val syncDialog: Boolean = false,
    val sync: SyncStatus = SyncStatus.LOCAL
)

sealed interface JournalAction {
    data class SyncDialog(val show: Boolean) : JournalAction
    data class Sync(val status: SyncStatus) : JournalAction
    data object Load : JournalAction
    data class Loaded(val id: Long, val skipped: Int, val trips: List<FishingTrip>) : JournalAction
    data class LoadFailed(val id: Long) : JournalAction
    data class Received(val trips: List<FishingTrip>) : JournalAction
    data class Save(val trip: FishingTrip) : JournalAction
    data class Delete(val uid: UUID) : JournalAction
    data object WriteFinished : JournalAction
    data object WriteFailed : JournalAction
    data class Section(val index: Int, val place: String? = null) : JournalAction
    data class Search(val text: String) : JournalAction
    data class Archive(val enabled: Boolean) : JournalAction
    data class Confirm(val id: UUID?) : JournalAction
    data class BaitPlace(val place: String?) : JournalAction
    data class Species(val name: String?) : JournalAction
    data class Report(val uid: UUID?) : JournalAction
    data class IncludePlace(val enabled: Boolean) : JournalAction
}

fun reduce(state: JournalState, action: JournalAction): JournalState = when (action) {
    is JournalAction.SyncDialog -> state.copy(syncDialog = action.show)
    is JournalAction.Sync -> state.copy(sync = action.status)
    JournalAction.Load -> state.copy(phase = Phase.LOADING, request = state.request + 1)
    is JournalAction.Loaded -> if (action.id != state.request) state else
        state.copy(phase = Phase.READY, skipped = action.skipped, trips = action.trips)
    is JournalAction.LoadFailed -> if (action.id != state.request) state else state.copy(phase = Phase.FAILED)
    is JournalAction.Received -> state.copy(trips = action.trips)
    is JournalAction.Save -> state.copy(phase = Phase.SAVING)
    is JournalAction.Delete -> state.copy(phase = Phase.DELETING, deleting = null)
    JournalAction.WriteFinished, JournalAction.WriteFailed -> state.copy(phase = Phase.READY)
    is JournalAction.Section -> state.copy(tab = action.index, place = action.place, search = "", archive = false)
    is JournalAction.Search -> state.copy(search = action.text)
    is JournalAction.Archive -> state.copy(archive = action.enabled)
    is JournalAction.Confirm -> state.copy(deleting = action.id)
    is JournalAction.BaitPlace -> state.copy(baitPlace = action.place)
    is JournalAction.Species -> state.copy(species = action.name)
    is JournalAction.Report -> state.copy(report = action.uid, includePlace = false)
    is JournalAction.IncludePlace -> state.copy(includePlace = action.enabled)
}
