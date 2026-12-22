package ru.klev.diary

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ru.klev.core.Method

// Stable codes are independent of declaration order and UI translations.
internal val Method.code: Int get() = when (this) {
    Method.SPINNING -> 10
    Method.FLOAT -> 20
    Method.FEEDER -> 30
}

internal fun methodByCode(value: Int): Method =
    Method.entries.firstOrNull { it.code == value } ?: error("Unknown method code: $value")

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE trips ADD COLUMN color INTEGER NOT NULL DEFAULT -1")
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Room wraps the upgrade in a transaction. Preserve children even with foreign keys enabled.
        db.execSQL("CREATE TEMP TABLE saved_catches AS SELECT * FROM catches")
        db.execSQL("DELETE FROM catches")
        db.execSQL("""
            CREATE TABLE trips_new (
                uid TEXT NOT NULL PRIMARY KEY, place TEXT NOT NULL, day INTEGER NOT NULL,
                method INTEGER NOT NULL, finished INTEGER NOT NULL, note TEXT NOT NULL, archiveDay INTEGER
            )
        """.trimIndent())
        // Unknown v1 values yield NULL. The NOT NULL constraint aborts the upgrade without data loss.
        db.execSQL("""
            INSERT INTO trips_new (uid, place, day, method, finished, note, archiveDay)
            SELECT uid, place, day,
                CASE method WHEN 'SPINNING' THEN 10 WHEN 'FLOAT' THEN 20 WHEN 'FEEDER' THEN 30 END,
                finished, note, archiveDay FROM trips ORDER BY rowid
        """.trimIndent())
        db.execSQL("DROP TABLE trips")
        db.execSQL("ALTER TABLE trips_new RENAME TO trips")
        db.execSQL("INSERT INTO catches SELECT * FROM saved_catches")
        db.execSQL("DROP TABLE saved_catches")
    }
}
