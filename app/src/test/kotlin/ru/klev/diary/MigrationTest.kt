package ru.klev.diary

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.klev.core.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), JournalDatabase::class.java
    )

    @Test fun v1ConvertsAllMethodsAndKeepsOrderedCatches() {
        val name = "migration-test.db"
        val expected = Method.entries.mapIndexed { i, method ->
            FishingTrip("Озеро $i", LocalDate.of(2026, 9, 15 - i), method, note = "Заметка $i",
                catches = listOf(CatchEntry("Окунь", 3, 840, "Блесна", -20, 320), CatchEntry("Лещ", 1)),
                archiveOn = LocalDate.of(2027, 1, 1))
        }
        helper.createDatabase(name, 1).apply {
            for (item in expected) {
                val id = item.uid.toString()
                execSQL("INSERT INTO trips VALUES (?,?,?,?,?,?,?)", arrayOf<Any?>(
                    id, item.place, item.date.toEpochDay(), item.method.name, 0, item.note, item.archiveOn?.toEpochDay()))
                item.catches.forEachIndexed { index, fish ->
                    execSQL("INSERT INTO catches VALUES (?,?,?,?,?,?,?,?)", arrayOf<Any?>(
                        id, index, fish.species, fish.count, fish.totalGrams, fish.bait, fish.color, fish.largestGrams))
                }
            }
            execSQL("INSERT INTO imports VALUES ('trips.json', 2)")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).close()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(context, JournalDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
        try {
            runBlocking {
                assertEquals(expected, db.trips().observe().first().map { it.domain() })
                val marked = expected.first().copy(color = 0xff225588.toInt())
                db.trips().save(marked.entity())
                assertEquals(marked, db.trips().find(marked.uid.toString())?.domain())
                assertEquals(2, db.trips().imported()?.skipped)
                db.trips().delete(expected.first().uid.toString())
                assertEquals(2, db.trips().observe().first().size)
            }
        } finally { db.close() }
    }
}
