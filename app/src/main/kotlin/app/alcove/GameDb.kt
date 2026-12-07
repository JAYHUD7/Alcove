package app.alcove

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local database (plain SQLite, no dependencies). Every "item" is either a ROM (id "g…")
 * or an Android app (id = package name); all per-item tables key on that id.
 *
 *   games      scanned ROM files
 *   meta       title/year/genre/developer/publisher/players/synopsis, per item, with source
 *   media      artwork per item and kind (boxart, box3d, logo, snap, title, hero, grid, custom_*)
 *   stats      last played, launch count, total seconds; favorite / hidden / completed flags
 *   sessions   one row per play session (for history / "played this week")
 *   tags       user tags (co-op, completed, …)
 *   overrides  per-item emulator ref, shelf/platform (for apps), display title
 */
class GameDb(ctx: Context) : SQLiteOpenHelper(ctx, "odin.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE games (id TEXT PRIMARY KEY, platform TEXT NOT NULL, path TEXT NOT NULL UNIQUE, file TEXT NOT NULL,
            base TEXT NOT NULL, title TEXT NOT NULL, tags TEXT, size INTEGER, mtime INTEGER, added INTEGER)""")
        db.execSQL("CREATE INDEX games_platform ON games(platform)")
        db.execSQL("""CREATE TABLE meta (id TEXT PRIMARY KEY, title TEXT, year TEXT, genre TEXT, developer TEXT, publisher TEXT,
            players TEXT, synopsis TEXT, source TEXT, updated INTEGER)""")
        db.execSQL("CREATE TABLE media (id TEXT NOT NULL, kind TEXT NOT NULL, path TEXT NOT NULL, source TEXT, PRIMARY KEY (id, kind))")
        db.execSQL("""CREATE TABLE stats (id TEXT PRIMARY KEY, last INTEGER DEFAULT 0, count INTEGER DEFAULT 0, seconds INTEGER DEFAULT 0,
            favorite INTEGER DEFAULT 0, hidden INTEGER DEFAULT 0, completed INTEGER DEFAULT 0, favorited INTEGER DEFAULT 0)""")
        db.execSQL("CREATE TABLE sessions (rowid INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL, start INTEGER, seconds INTEGER)")
        db.execSQL("CREATE TABLE tags (id TEXT NOT NULL, tag TEXT NOT NULL, PRIMARY KEY (id, tag))")
        db.execSQL("CREATE TABLE overrides (id TEXT PRIMARY KEY, emulator TEXT, platform TEXT, title TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    // ------------------------------------------------------------------ games

    data class GameRow(val id: String, val platform: String, val path: String, val file: String, val base: String,
                       val title: String, val tags: List<String>, val size: Long, val mtime: Long, val added: Long)

    fun allGames(): List<GameRow> = readableDatabase.rawQuery("SELECT id,platform,path,file,base,title,tags,size,mtime,added FROM games", null).use { c ->
        buildList {
            while (c.moveToNext()) add(GameRow(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5),
                runCatching { JSONArray(c.getString(6) ?: "[]").strings() }.getOrDefault(emptyList()), c.getLong(7), c.getLong(8), c.getLong(9)))
        }
    }

    /** Replace the ROM table with a fresh scan. Keeps "added" dates of files we already knew. */
    fun replaceGames(rows: List<GameRow>) {
        val db = writableDatabase
        val known = HashMap<String, Long>()
        db.rawQuery("SELECT id, added FROM games", null).use { c -> while (c.moveToNext()) known[c.getString(0)] = c.getLong(1) }
        db.beginTransaction()
        try {
            db.delete("games", null, null)
            val now = System.currentTimeMillis()
            for (g in rows) db.insert("games", null, ContentValues().apply {
                put("id", g.id); put("platform", g.platform); put("path", g.path); put("file", g.file); put("base", g.base)
                put("title", g.title); put("tags", JSONArray(g.tags).toString()); put("size", g.size); put("mtime", g.mtime)
                put("added", known[g.id] ?: if (known.isEmpty()) g.mtime else now)
            })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    // ------------------------------------------------------------------ meta & media

    fun putMeta(id: String, m: JSONObject, source: String, overwrite: Boolean = false) {
        val db = writableDatabase
        val cur = getMeta(id)
        val cv = ContentValues()
        for (k in listOf("title", "year", "genre", "developer", "publisher", "players", "synopsis")) {
            val v = m.optString(k).trim()
            if (v.isNotEmpty() && (overwrite || cur?.optString(k).isNullOrEmpty())) cv.put(k, v)
        }
        if (cv.size() == 0) return
        cv.put("source", source); cv.put("updated", System.currentTimeMillis())
        if (cur == null) { cv.put("id", id); db.insert("meta", null, cv) } else db.update("meta", cv, "id=?", arrayOf(id))
    }

    fun getMeta(id: String): JSONObject? = readableDatabase.rawQuery(
        "SELECT title,year,genre,developer,publisher,players,synopsis,source FROM meta WHERE id=?", arrayOf(id)).use { c ->
        if (!c.moveToFirst()) null else JSONObject().apply {
            listOf("title", "year", "genre", "developer", "publisher", "players", "synopsis", "source").forEachIndexed { i, k -> c.getString(i)?.let { put(k, it) } }
        }
    }

    fun allMeta(): Map<String, JSONObject> = readableDatabase.rawQuery(
        "SELECT id,title,year,genre,developer,publisher,players,synopsis,source FROM meta", null).use { c ->
        buildMap {
            while (c.moveToNext()) put(c.getString(0), JSONObject().apply {
                listOf("title", "year", "genre", "developer", "publisher", "players", "synopsis", "source").forEachIndexed { i, k -> c.getString(i + 1)?.let { put(k, it) } }
            })
        }
    }

    fun clearMeta(id: String) { writableDatabase.delete("meta", "id=?", arrayOf(id)) }

    fun putMedia(id: String, kind: String, relPath: String, source: String) {
        writableDatabase.insertWithOnConflict("media", null, ContentValues().apply {
            put("id", id); put("kind", kind); put("path", relPath); put("source", source)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeMedia(id: String, kind: String? = null) {
        if (kind == null) writableDatabase.delete("media", "id=?", arrayOf(id))
        else writableDatabase.delete("media", "id=? AND kind=?", arrayOf(id, kind))
    }

    /** id -> (kind -> relative path) */
    fun allMedia(): Map<String, Map<String, String>> = readableDatabase.rawQuery("SELECT id,kind,path FROM media", null).use { c ->
        val out = HashMap<String, HashMap<String, String>>()
        while (c.moveToNext()) out.getOrPut(c.getString(0)) { HashMap() }[c.getString(1)] = c.getString(2)
        out
    }

    // ------------------------------------------------------------------ stats, flags, sessions

    private fun ensureStats(id: String) {
        writableDatabase.insertWithOnConflict("stats", null, ContentValues().apply { put("id", id) }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun recordLaunch(id: String) {
        ensureStats(id)
        writableDatabase.execSQL("UPDATE stats SET last=?, count=count+1 WHERE id=?", arrayOf(System.currentTimeMillis(), id))
    }

    fun addSession(id: String, start: Long, seconds: Long) {
        ensureStats(id)
        val db = writableDatabase
        db.insert("sessions", null, ContentValues().apply { put("id", id); put("start", start); put("seconds", seconds) })
        db.execSQL("UPDATE stats SET seconds=seconds+? WHERE id=?", arrayOf(seconds, id))
    }

    fun setFlag(id: String, flag: String, on: Boolean) {
        require(flag in setOf("favorite", "hidden", "completed"))
        ensureStats(id)
        if (flag == "favorite") writableDatabase.execSQL("UPDATE stats SET favorite=?, favorited=? WHERE id=?",
            arrayOf(if (on) 1 else 0, if (on) System.currentTimeMillis() else 0, id))
        else writableDatabase.execSQL("UPDATE stats SET $flag=? WHERE id=?", arrayOf(if (on) 1 else 0, id))
    }

    fun clearHistory(id: String) {
        writableDatabase.execSQL("UPDATE stats SET last=0 WHERE id=?", arrayOf(id))
    }

    fun allStats(): Map<String, JSONObject> = readableDatabase.rawQuery(
        "SELECT id,last,count,seconds,favorite,hidden,completed,favorited FROM stats", null).use { c ->
        buildMap {
            while (c.moveToNext()) put(c.getString(0), JSONObject()
                .put("last", c.getLong(1)).put("count", c.getInt(2)).put("seconds", c.getLong(3))
                .put("favorite", c.getInt(4) == 1).put("hidden", c.getInt(5) == 1).put("completed", c.getInt(6) == 1)
                .put("favorited", c.getLong(7)))
        }
    }

    /** Seconds played per day for the last [days] days (oldest first), for the activity widget. */
    fun activity(days: Int): JSONArray {
        val dayMs = 86_400_000L
        val today = System.currentTimeMillis() / dayMs
        val buckets = LongArray(days)
        readableDatabase.rawQuery("SELECT start, seconds FROM sessions WHERE start > ?", arrayOf(((today - days + 1) * dayMs).toString())).use { c ->
            while (c.moveToNext()) {
                val d = (c.getLong(0) / dayMs - (today - days + 1)).toInt()
                if (d in 0 until days) buckets[d] += c.getLong(1)
            }
        }
        return JSONArray(buckets.toList())
    }

    /** For the profile page: seconds per local day (oldest first), totals, and recent per-game time. */
    fun playStats(days: Int): JSONObject {
        val tz = java.util.TimeZone.getDefault()
        val now = System.currentTimeMillis()
        fun day(t: Long) = Math.floorDiv(t + tz.getOffset(t), 86_400_000L)
        val today = day(now)
        val buckets = LongArray(days)
        var count = 0; var longest = 0L; var first = 0L; var total = 0L
        val month = HashMap<String, Long>()
        readableDatabase.rawQuery("SELECT id, start, seconds FROM sessions", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0); val start = c.getLong(1); val sec = c.getLong(2)
                if (sec < 30) continue
                count++; total += sec; if (sec > longest) longest = sec
                if (first == 0L || start < first) first = start
                val d = (day(start) - (today - days + 1)).toInt()
                if (d in 0 until days) buckets[d] += sec
                if (now - start < 30 * 86_400_000L) month[id] = (month[id] ?: 0L) + sec
            }
        }
        return JSONObject().put("days", JSONArray(buckets.toList())).put("sessions", count).put("longest", longest)
            .put("first", first).put("total", total).put("month", JSONObject(month as Map<*, *>))
    }

    // ------------------------------------------------------------------ tags & overrides

    fun setTags(id: String, tags: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("tags", "id=?", arrayOf(id))
            tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { t ->
                db.insert("tags", null, ContentValues().apply { put("id", id); put("tag", t) })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun allTags(): Map<String, List<String>> = readableDatabase.rawQuery("SELECT id, tag FROM tags", null).use { c ->
        val out = HashMap<String, MutableList<String>>()
        while (c.moveToNext()) out.getOrPut(c.getString(0)) { mutableListOf() } += c.getString(1)
        out
    }

    fun setOverride(id: String, field: String, value: String?) {
        require(field in setOf("emulator", "platform", "title"))
        val db = writableDatabase
        db.insertWithOnConflict("overrides", null, ContentValues().apply { put("id", id) }, SQLiteDatabase.CONFLICT_IGNORE)
        db.update("overrides", ContentValues().apply { if (value.isNullOrBlank()) putNull(field) else put(field, value) }, "id=?", arrayOf(id))
    }

    fun allOverrides(): Map<String, JSONObject> = readableDatabase.rawQuery("SELECT id,emulator,platform,title FROM overrides", null).use { c ->
        buildMap {
            while (c.moveToNext()) put(c.getString(0), JSONObject().apply {
                c.getString(1)?.let { put("emulator", it) }; c.getString(2)?.let { put("platform", it) }; c.getString(3)?.let { put("title", it) }
            })
        }
    }

    fun override(id: String): JSONObject? = allOverrides()[id]

    /** One-time import of the v1 history.json ({id:{last,count,time}}). */
    fun importLegacyHistory(h: JSONObject) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            h.keys().forEach { id ->
                val e = h.optJSONObject(id) ?: return@forEach
                ensureStats(id)
                db.execSQL("UPDATE stats SET last=MAX(last,?), count=count+?, seconds=seconds+? WHERE id=?",
                    arrayOf(e.optLong("last"), e.optInt("count"), e.optLong("time"), id))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
