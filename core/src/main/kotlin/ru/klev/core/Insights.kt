package ru.klev.core

import java.time.LocalDate
import java.util.UUID

val starterSpecies = listOf("Окунь", "Щука", "Карась", "Судак", "Лещ", "Плотва")

fun validLargest(count: Int, total: Int?, largest: Int?): Boolean {
    if (largest == null) return true
    if (count < 2 || largest !in 1..99999999) return false
    return total == null || (largest < total && largest.toLong() * count >= total)
}

val CatchEntry.recordGrams: Int?
    get() = if (count == 1) totalGrams else largestGrams

data class Record(val grams: Int, val place: String, val date: LocalDate, val tripId: UUID)
data class SpeciesCard(
    val name: String,
    val count: Long,
    val firstDate: LocalDate?,
    val record: Record?,
    val favoriteBait: Pair<String, Long>?
)

private fun String.key() = trim().lowercase()

fun List<CatchEntry>.baitRanking(): List<Pair<String, Long>> =
    filter { it.bait.isNotBlank() }
        .groupBy { it.bait.key() }
        .map { (_, entries) -> entries.first().bait.trim() to entries.sumOf { it.count.toLong() } }
        .sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first.key() })

fun List<FishingTrip>.album(): List<SpeciesCard> {
    val groups = flatMap { trip -> trip.catches.map { trip to it } }.groupBy { it.second.species.key() }
    val names = starterSpecies + groups.values.map { it.first().second.species.trim() }
    return names.distinctBy { it.key() }.map { name ->
        val rows = groups[name.key()].orEmpty()
        val record = rows.mapNotNull { (trip, fish) ->
            fish.recordGrams?.let { Record(it, trip.place, trip.date, trip.uid) }
        }.sortedBy { it.date }.maxByOrNull { it.grams }
        SpeciesCard(
            name, rows.sumOf { it.second.count.toLong() }, rows.minOfOrNull { it.first.date },
            record, rows.map { it.second }.baitRanking().firstOrNull()
        )
    }.sortedByDescending { it.count }
}

fun FishingTrip.matches(query: String): Boolean {
    val fields = listOf(place, note) + catches.flatMap { listOf(it.species, it.bait) }
    return query.trim().split(Regex("\\s+")).all { term ->
        fields.any { it.contains(term, ignoreCase = true) }
    }
}

fun FishingTrip.repeatAt(date: LocalDate): FishingTrip =
    FishingTrip(place = place, date = date, method = method)

fun FishingTrip.report(includePlace: Boolean): String = buildString {
    val summary = listOf(this@report).summary()
    append("🎣 Клёв · %02d.%02d.%04d".format(date.dayOfMonth, date.monthValue, date.year))
    if (includePlace) append("\n📍 ").append(place)
    if (summary.fish == 0L) append("\nБез улова")
    for ((name, count) in summary.species) append("\n$name × $count")
    if (summary.knownGrams > 0) {
        append(if (summary.missingWeights) "\nУчтённый вес — " else "\nОбщий вес — ")
        append("${summary.knownGrams} г")
    }
    catches.filter { it.recordGrams != null }.maxByOrNull { it.recordGrams ?: 0 }?.let {
        append("\n🏆 Крупнейшая из взвешенных — ${it.species}, ${it.recordGrams} г")
    }
}
