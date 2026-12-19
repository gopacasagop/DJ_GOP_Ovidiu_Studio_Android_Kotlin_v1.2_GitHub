package ro.djgop.studio

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

data class TrackItem(
    val id: Long,
    val uri: String,
    val title: String,
    val ext: String,
    var isFavorite: Boolean = false,
    var bpm: Double = 0.0
)

data class HistoryItem(
    val time: String,
    val source: String,
    val title: String,
    val uri: String
)

class StudioDatabase(context: Context) : SQLiteOpenHelper(context, "dj_gop_studio_v1.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE tracks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT UNIQUE NOT NULL,
                title TEXT NOT NULL,
                title_lower TEXT NOT NULL,
                ext TEXT NOT NULL,
                is_favorite INTEGER NOT NULL DEFAULT 0,
                bpm REAL NOT NULL DEFAULT 0,
                added_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX idx_tracks_title_lower ON tracks(title_lower)")
        db.execSQL("CREATE INDEX idx_tracks_fav ON tracks(is_favorite)")

        db.execSQL("""
            CREATE TABLE jingles (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT UNIQUE NOT NULL,
                title TEXT NOT NULL,
                ext TEXT NOT NULL,
                added_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                time TEXT NOT NULL,
                source TEXT NOT NULL,
                title TEXT NOT NULL,
                uri TEXT NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE pads (
                pad_index INTEGER PRIMARY KEY,
                label TEXT NOT NULL,
                uri TEXT NOT NULL
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun insertTracksBatch(items: List<Triple<String, String, String>>): Int {
        if (items.isEmpty()) return 0
        val db = writableDatabase
        var inserted = 0
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val sql = "INSERT OR IGNORE INTO tracks (uri, title, title_lower, ext, is_favorite, bpm, added_at) VALUES (?, ?, ?, ?, 0, 0, ?)"
            val stmt = db.compileStatement(sql)
            for ((idx, triple) in items.withIndex()) {
                val (uri, title, ext) = triple
                stmt.clearBindings()
                stmt.bindString(1, uri)
                stmt.bindString(2, title)
                stmt.bindString(3, title.lowercase(Locale.getDefault()))
                stmt.bindString(4, ext)
                stmt.bindLong(5, now + idx)
                if (stmt.executeInsert() != -1L) inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun insertJinglesBatch(items: List<Triple<String, String, String>>): Int {
        if (items.isEmpty()) return 0
        val db = writableDatabase
        var inserted = 0
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val sql = "INSERT OR IGNORE INTO jingles (uri, title, ext, added_at) VALUES (?, ?, ?, ?)"
            val stmt = db.compileStatement(sql)
            for ((idx, triple) in items.withIndex()) {
                stmt.clearBindings()
                stmt.bindString(1, triple.first)
                stmt.bindString(2, triple.second)
                stmt.bindString(3, triple.third)
                stmt.bindLong(4, now + idx)
                if (stmt.executeInsert() != -1L) inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return inserted
    }

    fun queryTracks(query: String, onlyFavorites: Boolean, sortBy: String): List<TrackItem> {
        val db = readableDatabase
        val args = mutableListOf<String>()
        val where = mutableListOf<String>()
        if (onlyFavorites) where.add("is_favorite = 1")
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isNotEmpty()) {
            where.add("title_lower LIKE ?")
            args.add("%$q%")
        }
        val whereClause = if (where.isEmpty()) null else where.joinToString(" AND ")
        val orderBy = when (sortBy) {
            "name_asc" -> "title_lower ASC"
            "name_desc" -> "title_lower DESC"
            else -> "added_at ASC"
        }
        val list = ArrayList<TrackItem>()
        db.query(
            "tracks",
            arrayOf("id", "uri", "title", "ext", "is_favorite", "bpm"),
            whereClause,
            if (args.isEmpty()) null else args.toTypedArray(),
            null, null, orderBy
        ).use { c ->
            while (c.moveToNext()) {
                list.add(TrackItem(
                    id = c.getLong(0),
                    uri = c.getString(1),
                    title = c.getString(2),
                    ext = c.getString(3),
                    isFavorite = c.getInt(4) == 1,
                    bpm = c.getDouble(5)
                ))
            }
        }
        return list
    }

    fun getAllJingles(): List<TrackItem> {
        val list = ArrayList<TrackItem>()
        readableDatabase.query("jingles", arrayOf("id", "uri", "title", "ext"), null, null, null, null, "added_at ASC").use { c ->
            while (c.moveToNext()) {
                list.add(TrackItem(c.getLong(0), c.getString(1), c.getString(2), c.getString(3)))
            }
        }
        return list
    }

    fun getTrackCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM tracks", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun getFavoriteCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM tracks WHERE is_favorite = 1", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun setFavorite(uri: String, fav: Boolean) {
        val cv = ContentValues().apply { put("is_favorite", if (fav) 1 else 0) }
        writableDatabase.update("tracks", cv, "uri = ?", arrayOf(uri))
    }

    fun deleteTrack(uri: String) {
        writableDatabase.delete("tracks", "uri = ?", arrayOf(uri))
    }

    fun clearTracks() {
        writableDatabase.delete("tracks", null, null)
    }

    fun deleteJingle(uri: String) {
        writableDatabase.delete("jingles", "uri = ?", arrayOf(uri))
    }

    fun clearJingles() {
        writableDatabase.delete("jingles", null, null)
    }

    fun addHistory(time: String, source: String, title: String, uri: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("time", time)
            put("source", source)
            put("title", title)
            put("uri", uri)
        }
        db.insert("history", null, cv)
        db.execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY id DESC LIMIT 100)")
    }

    fun getHistory(): List<HistoryItem> {
        val list = ArrayList<HistoryItem>()
        readableDatabase.query("history", arrayOf("time", "source", "title", "uri"), null, null, null, null, "id DESC").use { c ->
            while (c.moveToNext()) {
                list.add(HistoryItem(c.getString(0), c.getString(1), c.getString(2), c.getString(3)))
            }
        }
        return list
    }

    fun savePad(index: Int, label: String, uri: String) {
        val cv = ContentValues().apply {
            put("pad_index", index)
            put("label", label)
            put("uri", uri)
        }
        writableDatabase.replace("pads", null, cv)
    }

    fun getPads(): Map<Int, Pair<String, String>> {
        val map = HashMap<Int, Pair<String, String>>()
        readableDatabase.query("pads", arrayOf("pad_index", "label", "uri"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                map[c.getInt(0)] = c.getString(1) to c.getString(2)
            }
        }
        return map
    }

    fun getDatabaseSizeKb(context: Context): Long {
        val f = context.getDatabasePath("dj_gop_studio_v1.db")
        return if (f.exists()) f.length() / 1024L else 0L
    }
}
