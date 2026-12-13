package com.tony.dawwen

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Zone(
    val id: Long,
    val name: String,
    val color: Int,
    val position: Int,
    val isInbox: Boolean,
)

data class Note(
    val id: Long,
    val text: String,
    val zoneId: Long,
    val done: Boolean,
    val createdAt: Long,
    val doneAt: Long,
    val position: Long,
    val reminderAt: Long = 0L,
)

/** قاعدة بيانات داخلية (SQLite) — كل الملاحظات والأقسام محفوظة على الموبايل نفسه. */
class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "dawwen.db", null, 2) {

    companion object {
        @Volatile
        private var instance: Db? = null

        fun get(ctx: Context): Db = instance ?: synchronized(this) {
            instance ?: Db(ctx.applicationContext).also { instance = it }
        }

        val PALETTE = intArrayOf(
            0xFFDC2626.toInt(), 0xFFB7791F.toInt(), 0xFF65A30D.toInt(), 0xFF2B7BB9.toInt(),
            0xFF7C3AED.toInt(), 0xFFDB2777.toInt(), 0xFF0D9488.toInt(), 0xFFEA580C.toInt(),
        )
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE zones (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, " +
                "color INTEGER NOT NULL, " +
                "position INTEGER NOT NULL, " +
                "is_inbox INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE notes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "text TEXT NOT NULL, " +
                "zone_id INTEGER NOT NULL, " +
                "done INTEGER NOT NULL DEFAULT 0, " +
                "created_at INTEGER NOT NULL, " +
                "done_at INTEGER NOT NULL DEFAULT 0, " +
                "position INTEGER NOT NULL DEFAULT 0, " +
                "reminder_at INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_notes_zone ON notes(zone_id)")

        val defaults = listOf(
            Triple("للفرز", 0xFF6B7280.toInt(), true),
            Triple("عاجل", PALETTE[0], false),
            Triple("النهارده", PALETTE[1], false),
            Triple("الأسبوع ده", PALETTE[2], false),
            Triple("في يوم من الأيام", PALETTE[3], false),
        )
        defaults.forEachIndexed { i, (name, color, inbox) ->
            db.insert("zones", null, ContentValues().apply {
                put("name", name)
                put("color", color)
                put("position", i)
                put("is_inbox", if (inbox) 1 else 0)
            })
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE notes ADD COLUMN reminder_at INTEGER NOT NULL DEFAULT 0")
        }
    }

    // ---------- الأقسام ----------

    fun zones(): List<Zone> = readableDatabase.rawQuery(
        "SELECT id, name, color, position, is_inbox FROM zones ORDER BY position, id", null
    ).use { c ->
        val out = ArrayList<Zone>()
        while (c.moveToNext()) {
            out.add(Zone(c.getLong(0), c.getString(1), c.getInt(2), c.getInt(3), c.getInt(4) == 1))
        }
        out
    }

    fun inbox(): Zone = zones().first { it.isInbox }

    fun addZone(name: String) {
        val db = writableDatabase
        val (count, maxPos) = db.rawQuery("SELECT COUNT(*), COALESCE(MAX(position), 0) FROM zones", null).use { c ->
            c.moveToFirst()
            Pair(c.getInt(0), c.getInt(1))
        }
        db.insert("zones", null, ContentValues().apply {
            put("name", name)
            put("color", PALETTE[(count - 1).coerceAtLeast(0) % PALETTE.size])
            put("position", maxPos + 1)
            put("is_inbox", 0)
        })
    }

    fun renameZone(id: Long, name: String) {
        writableDatabase.update("zones", ContentValues().apply { put("name", name) }, "id = ?", arrayOf(id.toString()))
    }

    /** بيمسح القسم ويرجّع ملاحظاته لقسم «للفرز». */
    fun deleteZone(id: Long) {
        val inboxId = inbox().id
        if (id == inboxId) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE notes SET zone_id = ? WHERE zone_id = ?", arrayOf<Any>(inboxId, id))
            db.delete("zones", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------- الملاحظات ----------

    fun notes(): List<Note> = readableDatabase.rawQuery(
        "SELECT id, text, zone_id, done, created_at, done_at, position, reminder_at FROM notes", null
    ).use { c ->
        val out = ArrayList<Note>()
        while (c.moveToNext()) {
            out.add(
                Note(
                    c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3) == 1,
                    c.getLong(4), c.getLong(5), c.getLong(6), c.getLong(7),
                )
            )
        }
        out
    }

    /** مكان أول القايمة: أصغر ترتيب في القسم ناقص واحد. */
    private fun topPosition(db: SQLiteDatabase, zoneId: Long): Long =
        db.rawQuery(
            "SELECT COALESCE(MIN(position), 0) FROM notes WHERE zone_id = ? AND done = 0",
            arrayOf(zoneId.toString())
        ).use { c -> if (c.moveToFirst()) c.getLong(0) - 1 else 0L }

    fun addNote(text: String, zoneId: Long): Long {
        val db = writableDatabase
        return db.insert("notes", null, ContentValues().apply {
            put("text", text)
            put("zone_id", zoneId)
            put("created_at", System.currentTimeMillis())
            put("position", topPosition(db, zoneId))
        })
    }

    fun moveNote(id: Long, zoneId: Long) {
        val db = writableDatabase
        db.update("notes", ContentValues().apply {
            put("zone_id", zoneId)
            put("position", topPosition(db, zoneId))
            put("done", 0)
            put("done_at", 0L)
        }, "id = ?", arrayOf(id.toString()))
    }

    fun setDone(id: Long, done: Boolean) {
        writableDatabase.update("notes", ContentValues().apply {
            put("done", if (done) 1 else 0)
            put("done_at", if (done) System.currentTimeMillis() else 0L)
        }, "id = ?", arrayOf(id.toString()))
    }

    fun updateText(id: Long, text: String) {
        writableDatabase.update("notes", ContentValues().apply { put("text", text) }, "id = ?", arrayOf(id.toString()))
    }

    /** atMillis صفر أو null معناها إلغاء التنبيه. */
    fun setReminder(id: Long, atMillis: Long?) {
        writableDatabase.update(
            "notes",
            ContentValues().apply { put("reminder_at", atMillis ?: 0L) },
            "id = ?", arrayOf(id.toString())
        )
    }

    fun deleteNote(id: Long) {
        writableDatabase.delete("notes", "id = ?", arrayOf(id.toString()))
    }

    fun clearNotes() {
        writableDatabase.delete("notes", null, null)
    }
}
