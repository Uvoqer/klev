package ru.klev.core

enum class Phase { LOADING, READY, FAILED, SAVING }

data class JournalState(
    val trips: List<FishingTrip> = emptyList(),
    val phase: Phase = Phase.LOADING,
    val skipped: Int = 0
)

sealed interface JournalAction {
    data object Load : JournalAction
    data class Loaded(val skipped: Int) : JournalAction
    data class Received(val trips: List<FishingTrip>) : JournalAction
    data object LoadFailed : JournalAction
    data object Writing : JournalAction
    data object WriteFinished : JournalAction
}

fun reduce(state: JournalState, action: JournalAction): JournalState = when (action) {
    JournalAction.Load -> state.copy(phase = Phase.LOADING)
    is JournalAction.Loaded -> state.copy(phase = Phase.READY, skipped = action.skipped)
    is JournalAction.Received -> state.copy(trips = action.trips)
    JournalAction.LoadFailed -> state.copy(phase = Phase.FAILED)
    JournalAction.Writing -> state.copy(phase = Phase.SAVING)
    JournalAction.WriteFinished -> state.copy(phase = Phase.READY)
}
