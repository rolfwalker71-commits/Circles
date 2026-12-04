package ch.rolfwalker.circle.core

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.serialization.json.Json

/** Positions waiting for upload; survives restarts and offline periods. */
class PositionQueue(context: Context) : SQLiteOpenHelper(context, "queue.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE queue (id INTEGER PRIMARY KEY AUTOINCREMENT, json TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun add(position: Position) {
        writableDatabase.execSQL("INSERT INTO queue (json) VALUES (?)", arrayOf(Json.encodeToString(position)))
        // Keep at most the newest 20'000 entries.
        writableDatabase.execSQL("DELETE FROM queue WHERE id <= (SELECT max(id) FROM queue) - 20000")
    }

    /** Oldest entries first; returns the highest id of the batch and the positions. */
    fun peek(limit: Int = 500): Pair<Long, List<Position>> {
        val positions = mutableListOf<Position>()
        var last = 0L
        readableDatabase.rawQuery("SELECT id, json FROM queue ORDER BY id LIMIT $limit", null).use {
            while (it.moveToNext()) {
                last = it.getLong(0)
                positions += Json.decodeFromString<Position>(it.getString(1))
            }
        }
        return last to positions
    }

    fun removeThrough(id: Long) {
        writableDatabase.execSQL("DELETE FROM queue WHERE id <= ?", arrayOf(id))
    }

    fun clear() {
        writableDatabase.execSQL("DELETE FROM queue")
    }

    fun size(): Int = readableDatabase.rawQuery("SELECT count(*) FROM queue", null).use {
        it.moveToFirst()
        it.getInt(0)
    }
}
