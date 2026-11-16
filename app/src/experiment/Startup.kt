package ru.klev.diary

import android.os.SystemClock
import timber.log.Timber

// Only in the dedicated preview build for the profiler exercise.
private val retainedScreens = mutableListOf<MainActivity>()

internal fun MainActivity.onStartup() {
    retainedScreens += this
    Timber.d("Profile exercise: %d retained", retainedScreens.size)
    simulateSlowStartup()
}

private fun simulateSlowStartup() {
    val end = SystemClock.elapsedRealtime() + 1800
    var value = 0.1
    while (SystemClock.elapsedRealtime() < end) {
        repeat(4096) { value = kotlin.math.cos(value) }
    }
    Timber.d("CPU exercise finished: %f", value)
}
