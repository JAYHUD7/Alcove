package app.alcove

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Keeps what only lives in the private database (favourites, play time and sessions, hidden/completed flags,
 * tags, renames and per-game emulator choices) in a plain file on shared storage, so a reinstall, "Clear data"
 * or a new device doesn't lose it. Settings, custom art and wallpapers already live in /sdcard/Alcove.
 *
 *   <root>/data/backup.json        written a moment after anything changes (only if it actually changed)
 *   <root>/data/backup.prev.json   the one before it
 *
 * Restoring merges: nothing you have now is thrown away (play time and counts take the larger value,
 * flags are switched on, sessions are added once, a choice you've made since wins over the backup's).
 */
class Backup(private val db: GameDb, private val storage: UiStorage) {

    private val file get() = File(storage.dataDir, "backup.json")
    private val prev get() = File(storage.dataDir, "backup.prev.json")
    @Volatile private var lastWritten = ""

    /** Is there anything worth saving? (A fresh, empty database must never overwrite a good backup.) */
    private fun hasData(): Boolean = db.readableDatabase.rawQuery(
        "SELECT (SELECT COUNT(*) FROM stats) + (SELECT COUNT(*) FROM overrides) + (SELECT COUNT(*) FROM tags)", null
    ).use { c -> c.moveToFirst() && c.getLong(0) > 0 }

    fun export(): JSONObject {
        val r = db.readableDatabase
        fun rows(sql: String, cols: List<String>): JSONArray = r.rawQuery(sql, null).use { c ->
            JSONArray().apply {
                while (c.moveToNext()) put(JSONObject().apply {
                    cols.forEachIndexed { i, k ->
                        when (c.getType(i)) {
                            android.database.Cursor.FIELD_TYPE_INTEGER -> put(k, c.getLong(i))
                            android.database.Cursor.FIELD_TYPE_NULL -> {}
                            else -> put(k, c.getString(i))
                        }
                    }
                })
            }
        }
        val statCols = listOf("id", "last", "count", "seconds", "favorite", "hidden", "completed", "favorited")
        return JSONObject()
            .put("app", "Alcove").put("version", 1)
            .put("stats", rows("SELECT ${statCols.joinToString(",")} FROM stats", statCols))
            .put("sessions", rows("SELECT id,start,seconds FROM sessions", listOf("id", "start", "seconds")))
            .put("tags", rows("SELECT id,tag FROM tags", listOf("id", "tag")))
            .put("overrides", rows("SELECT id,emulator,platform,title FROM overrides", listOf("id", "emulator", "platform", "title")))
    }

    /** Write the backup if anything changed since the last one. Returns true if a file was written. */
    @Synchronized
    fun save(): Boolean = runCatching {
        if (!hasData()) return@runCatching false
        val o = export()
        val body = o.toString()
        if (body == lastWritten) return@runCatching false
        if (file.isFile && runCatching { JSONObject(file.readText()).apply { remove("saved") }.toString() }.getOrNull() == body) {
            lastWritten = body; return@runCatching false
        }
        if (file.isFile) file.copyTo(prev, overwrite = true)
        storage.atomicWrite(file, o.put("saved", System.currentTimeMillis()).toString().toByteArray())
        lastWritten = body
        true
    }.getOrDefault(false)

    /** When the last backup was written (ms), or 0 if there is none. */
    fun savedAt(): Long = runCatching { JSONObject(file.readText()).optLong("saved", file.lastModified()) }.getOrDefault(0L)

    /** Fresh install / cleared data with a backup on storage: bring it back without asking. */
    fun restoreIfFresh(): Boolean = if (!hasData() && file.isFile) restore() > 0 else false

    /** Merge the backup into the database. Returns how many items it touched. */
    @Synchronized
    fun restore(): Int = runCatching {
        val o = JSONObject(file.readText())
        val w = db.writableDatabase
        val touched = HashSet<String>()
        w.beginTransaction()
        try {
            o.optJSONArray("stats")?.forEachObj { s ->
                val id = s.optString("id").ifEmpty { return@forEachObj }
                w.insertWithOnConflict("stats", null, ContentValues().apply { put("id", id) }, SQLiteDatabase.CONFLICT_IGNORE)
                w.execSQL("""UPDATE stats SET last=MAX(last,?), count=MAX(count,?), seconds=MAX(seconds,?),
                    favorite=MAX(favorite,?), hidden=MAX(hidden,?), completed=MAX(completed,?), favorited=MAX(favorited,?) WHERE id=?""",
                    arrayOf(s.optLong("last"), s.optLong("count"), s.optLong("seconds"), s.optLong("favorite"), s.optLong("hidden"),
                        s.optLong("completed"), s.optLong("favorited"), id))
                touched += id
            }
            val have = HashSet<String>()
            w.rawQuery("SELECT id,start FROM sessions", null).use { c -> while (c.moveToNext()) have += c.getString(0) + "|" + c.getLong(1) }
            o.optJSONArray("sessions")?.forEachObj { s ->
                val id = s.optString("id"); val start = s.optLong("start")
                if (id.isEmpty() || !have.add("$id|$start")) return@forEachObj
                w.insert("sessions", null, ContentValues().apply { put("id", id); put("start", start); put("seconds", s.optLong("seconds")) })
            }
            o.optJSONArray("tags")?.forEachObj { t ->
                val id = t.optString("id"); val tag = t.optString("tag")
                if (id.isNotEmpty() && tag.isNotEmpty()) w.insertWithOnConflict("tags", null, ContentValues().apply { put("id", id); put("tag", tag) }, SQLiteDatabase.CONFLICT_IGNORE)
            }
            o.optJSONArray("overrides")?.forEachObj { v ->
                val id = v.optString("id").ifEmpty { return@forEachObj }
                w.insertWithOnConflict("overrides", null, ContentValues().apply { put("id", id) }, SQLiteDatabase.CONFLICT_IGNORE)
                for (k in listOf("emulator", "platform", "title")) {
                    val value = v.optString(k).takeIf { it.isNotEmpty() && it != "null" } ?: continue
                    w.execSQL("UPDATE overrides SET $k=? WHERE id=? AND $k IS NULL", arrayOf(value, id))   // a choice made since wins
                }
                touched += id
            }
            w.setTransactionSuccessful()
        } finally { w.endTransaction() }
        touched.size
    }.getOrDefault(0)

    private inline fun JSONArray.forEachObj(f: (JSONObject) -> Unit) { for (i in 0 until length()) optJSONObject(i)?.let(f) }
}
