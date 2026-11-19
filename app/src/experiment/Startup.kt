package ru.klev.diary

import timber.log.Timber

// Only in the dedicated preview build for the profiler exercise.
private val retainedScreens = mutableListOf<MainActivity>()

internal fun MainActivity.onStartup() {
    retainedScreens += this
    Timber.d("Profile exercise: %d retained", retainedScreens.size)
    simulateSlowStartup()
}

private fun simulateSlowStartup() {
    val started = System.nanoTime()
    var value = 0.1
    while (System.nanoTime() - started < 1_800_000_000L) {
        repeat(4096) { value = kotlin.math.cos(value) }
    }
    Timber.d("CPU exercise finished: %f", value)
}
