package ru.klev.diary

import android.database.sqlite.SQLiteException
import androidx.room.*
import java.io.IOException
import java.time.DateTimeException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import ru.klev.core.*

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey val uid: String,
    val place: String,
    val day: Long,
    val method: Int,
    val finished: Boolean,
    val note: String,
    val archiveDay: Long?,
    @ColumnInfo(defaultValue = "-1") val color: Int = -1
)

@Entity(
    tableName = "catches", primaryKeys = ["tripId", "position"],
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["uid"],
        childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)]
)
data class CatchEntity(
    val tripId: String,
    val position: Int,
    val species: String,
    val count: Int,
    val totalGrams: Int?,
    val bait: String,
    val color: Int,
    val largestGrams: Int?
)

@Entity(tableName = "imports")
data class ImportEntity(@PrimaryKey val source: String, val skipped: Int)

data class TripWithCatches(
    @Embedded val trip: TripEntity,
    @Relation(parentColumn = "uid", entityColumn = "tripId") val catches: List<CatchEntity>
)

internal fun FishingTrip.entity() = TripWithCatches(
    TripEntity(uid.toString(), place, date.toEpochDay(), method.code, finished, note, archiveOn?.toEpochDay(), color),
    catches.mapIndexed { index, fish ->
        CatchEntity(uid.toString(), index, fish.species, fish.count, fish.totalGrams, fish.bait,
            fish.color, fish.largestGrams)
    }
)

internal fun TripWithCatches.domain() = FishingTrip(
    trip.place, LocalDate.ofEpochDay(trip.day), methodByCode(trip.method),
    UUID.fromString(trip.uid), trip.finished, trip.note,
    catches.sortedBy { it.position }.map {
        CatchEntry(it.species, it.count, it.totalGrams, it.bait, it.color, it.largestGrams)
    }, trip.archiveDay?.let(LocalDate::ofEpochDay), trip.color
)

@Dao
abstract class TripDao {
    @Transaction
    @Query("SELECT * FROM trips ORDER BY finished, day DESC, rowid")
    abstract fun observe(): Flow<List<TripWithCatches>>

    @Transaction
    @Query("SELECT * FROM trips WHERE uid = :id")
    abstract suspend fun find(id: String): TripWithCatches?

    @Query("DELETE FROM trips WHERE uid = :id")
    abstract suspend fun delete(id: String)

    @Query("DELETE FROM trips")
    protected abstract suspend fun clearTrips()

    @Upsert
    protected abstract suspend fun upsert(trip: TripEntity)

    @Insert
    protected abstract suspend fun insertCatches(catches: List<CatchEntity>)

    @Query("DELETE FROM catches WHERE tripId = :id")
    protected abstract suspend fun clearCatches(id: String)

    @Transaction
    open suspend fun save(row: TripWithCatches) {
        upsert(row.trip)
        clearCatches(row.trip.uid)
        insertCatches(row.catches)
    }

    @Transaction
    open suspend fun replace(rows: List<TripWithCatches>) {
        clearTrips()
        rows.forEach { save(it) }
    }

    @Query("SELECT * FROM imports WHERE source = 'trips.json'")
    abstract suspend fun imported(): ImportEntity?

    @Insert
    protected abstract suspend fun markImported(row: ImportEntity)

    @Transaction
    open suspend fun importOnce(rows: List<TripWithCatches>, skipped: Int) {
        if (imported() != null) return
        rows.forEach { if (find(it.trip.uid) == null) save(it) }
        markImported(ImportEntity("trips.json", skipped))
    }
}

@Database(entities = [TripEntity::class, CatchEntity::class, ImportEntity::class], version = 3, exportSchema = true)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
}

class RoomCache(
    private val dao: TripDao,
    private val legacy: FileStorage,
    private val io: CoroutineDispatcher,
    private val log: LogSink
) : TripCache {
    override val trips = dao.observe().map { rows -> rows.map { it.domain() } }.flowOn(io)

    private suspend fun <T> access(block: suspend () -> T): T = withContext(io) {
        try {
            block()
        } catch (e: SQLiteException) {
            throw IOException("Database operation failed", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid diary entry", e)
        } catch (e: DateTimeException) {
            throw IOException("Invalid diary date", e)
        } catch (e: IllegalStateException) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw IOException("Could not open database", e)
        }
    }

    override suspend fun load(): Int = access {
        val imported = dao.imported()
        val skipped = if (imported != null) imported.skipped else {
            val damaged = legacy.load()
            dao.importOnce(legacy.items.map { it.entity() }, damaged)
            damaged
        }
        log.write("Loaded " + trips.first().size + " trips from Room")
        skipped
    }

    override suspend fun get(uid: UUID) = access { dao.find(uid.toString())?.domain() }
    override suspend fun save(trip: FishingTrip) = access {
        dao.save(trip.entity())
        log.write("Saved trip to Room")
    }
    override suspend fun delete(uid: UUID) = access {
        dao.delete(uid.toString())
        log.write("Deleted trip from Room")
    }
    override suspend fun replace(items: List<FishingTrip>) = access {
        dao.replace(items.map { it.entity() })
        log.write("Replaced " + items.size + " trips in Room")
    }
}
