package com.turbox.optimizer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class Sample(val time: Long, val level: Int, val temp: Float)

/** Pil ve sıcaklık geçmişi. Yalnızca telefonda durur, 8 günden eskisi silinir. */
class History private constructor(c: Context) : SQLiteOpenHelper(c, "history.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE sample(time INTEGER PRIMARY KEY, level INTEGER NOT NULL, temp REAL NOT NULL)")
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    @Synchronized fun add(r: Reading, now: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        val last = db.rawQuery("SELECT MAX(time) FROM sample", null).use { if (it.moveToFirst()) it.getLong(0) else 0L }
        if (now - last in 0 until GAP) return
        db.insertWithOnConflict("sample", null, ContentValues().apply { put("time", now); put("level", r.level); put("temp", r.temp) }, SQLiteDatabase.CONFLICT_REPLACE)
        db.delete("sample", "time < ?", arrayOf("${now - 8 * DAY}"))
    }

    fun since(time: Long): List<Sample> = readableDatabase.rawQuery("SELECT time, level, temp FROM sample WHERE time >= ? ORDER BY time", arrayOf("$time")).use {
        buildList { while (it.moveToNext()) add(Sample(it.getLong(0), it.getInt(1), it.getFloat(2))) }
    }

    @Synchronized fun merge(samples: List<Sample>, now: Long = System.currentTimeMillis()) {
        val db = writableDatabase; db.beginTransaction()
        try {
            for (s in samples) if (s.time in now - 8 * DAY..now && s.level in 0..100 && s.temp in -50f..120f)
                db.insertWithOnConflict("sample", null, ContentValues().apply { put("time", s.time); put("level", s.level); put("temp", s.temp) }, SQLiteDatabase.CONFLICT_IGNORE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun clear() { writableDatabase.delete("sample", null, null) }

    companion object {
        const val DAY = 86_400_000L
        private const val GAP = 300_000L
        @Volatile private var instance: History? = null
        fun get(c: Context) = instance ?: synchronized(this) { instance ?: History(c.applicationContext).also { instance = it } }
    }
}
