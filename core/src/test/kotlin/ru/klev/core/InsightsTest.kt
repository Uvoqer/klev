package ru.klev.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class InsightsTest {
    private val date = LocalDate.of(2026, 6, 15)
    private val trip = FishingTrip("Шарташ", date, Method.FLOAT, finished = true, note = "В камышах",
        catches = listOf(
            CatchEntry("Окунь", 5, 1200, " Силикон ", largestGrams = 460),
            CatchEntry("окунь", 1, 520, "силикон"),
            CatchEntry("Щука", 2, 6800, "Воблер"),
            CatchEntry("Хариус", 1, bait = "   ")
        ))

    @Test fun recordsComeFromSingleFishOnly() {
        val album = listOf(trip).album()
        assertEquals(7, album.size)
        assertEquals(6L, album.first().count)
        assertEquals(520, album.first().record?.grams)
        assertNull(album.first { it.name == "Щука" }.record)
        assertEquals(1L, album.first { it.name == "Хариус" }.count)
        assertNull(album.first { it.name == "Карась" }.firstDate)
        assertTrue(emptyList<FishingTrip>().album().all { it.count == 0L })
    }

    @Test fun groupRecordDoesNotInventTotal() {
        val another = FishingTrip("Исетское", date.minusDays(2), Method.FEEDER,
            catches = listOf(CatchEntry("Окунь", 3, largestGrams = 830)))
        val fish = listOf(trip, another).album().first()
        assertEquals(Record(830, another.place, another.date, another.uid), fish.record)
        assertEquals(another.date, fish.firstDate)
        assertEquals(0L, listOf(another).summary().knownGrams)
    }

    @Test fun validatesLargestWeight() {
        assertTrue(validLargest(3, 900, 300))
        assertFalse(validLargest(3, 901, 300))
        assertFalse(validLargest(3, 900, 900))
        assertFalse(validLargest(2, null, 0))
        assertFalse(validLargest(1, 100, 100))
        assertTrue(validLargest(9999, 99000000, 80000000))
    }

    @Test fun newAndPreviousJsonAreReadable() {
        assertEquals(trip, FishingTrip.parse(trip.json))
        val oldJson = trip.json
        oldJson.getJSONArray("catches").getJSONObject(0).remove("largestGrams")
        val restored = requireNotNull(FishingTrip.parse(oldJson))
        assertEquals(trip.uid, restored.uid)
        assertEquals(1200, restored.catches.first().totalGrams)
        assertNull(restored.catches.first().recordGrams)
    }

    @Test fun baitRankingGroupsNamesAndCountsFish() {
        assertEquals(listOf("Силикон" to 6L, "Воблер" to 2L), trip.catches.baitRanking())
    }

    @Test fun privateReportHidesPlaceAndNotes() {
        val report = trip.report(false)
        assertFalse(report.contains(trip.place))
        assertFalse(report.contains(trip.note))
        assertFalse(report.contains("Воблер"))
        assertTrue(report.contains("520 г"))
        assertTrue(report.contains("Учтённый вес"))
        assertTrue(trip.report(true).contains(trip.place))
    }

    @Test fun repeatUsesFreshIdAndNoCatch() {
        val next = trip.repeatAt(date.plusDays(2))
        assertNotEquals(trip.uid, next.uid)
        assertEquals(trip.place, next.place)
        assertEquals(trip.method, next.method)
        assertEquals(date.plusDays(2), next.date)
        assertTrue(next.catches.isEmpty())
        assertTrue(next.note.isEmpty())
        assertFalse(next.finished)
    }

    @Test fun wordsMatchAcrossFields() {
        assertTrue(trip.matches("  ШАР окунь   Силикон камыш  "))
        assertFalse(trip.matches("Щука платина"))
        assertTrue(trip.matches(""))
    }
}
