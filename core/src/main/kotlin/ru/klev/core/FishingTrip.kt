package ru.klev.core

import java.time.LocalDate
import java.util.UUID

enum class Method { SPINNING, FLOAT, FEEDER }

data class CatchEntry(
    val species: String,
    val count: Int,
    val totalGrams: Int? = null,
    val bait: String = "",
    val color: Int = -1,
    val largestGrams: Int? = null
) {
    init {
        require(species.isNotBlank())
        require(count in 1..9999)
        require(totalGrams == null || totalGrams in 1..99999999)
        require(validLargest(count, totalGrams, largestGrams))
    }
}

data class FishingTrip(
    val place: String,
    val date: LocalDate,
    val method: Method,
    val uid: UUID = UUID.randomUUID(),
    val finished: Boolean = false,
    val note: String = "",
    val catches: List<CatchEntry> = emptyList(),
    val archiveOn: LocalDate? = null,
    val color: Int = -1
) {
    init { require(place.isNotBlank()) }
    fun archivedOn(day: LocalDate): Boolean = archiveOn?.let { !day.isBefore(it) } ?: false
    companion object
}

data class Summary(
    val trips: Int,
    val fish: Long,
    val knownGrams: Long,
    val missingWeights: Boolean,
    val species: List<Pair<String, Long>>
)

fun List<FishingTrip>.summary(): Summary {
    val entries = flatMap { it.catches }
    val species = entries.groupBy { it.species.trim().lowercase() }
        .map { (_, group) -> group.first().species.trim() to group.sumOf { it.count.toLong() } }
        .sortedByDescending { it.second }
    return Summary(size, entries.sumOf { it.count.toLong() },
        entries.sumOf { it.totalGrams?.toLong() ?: 0L },
        entries.any { it.totalGrams == null }, species)
}
