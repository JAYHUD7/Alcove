package app.alcove

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Recompa's public ports catalog (https://recompa.app/index.json): every Android port/recomp it knows,
 * by package name, with the game it plays, its original console and curated art (SteamGridDB + IGDB).
 * Lets Alcove recognise ports exactly instead of guessing. Cached for offline use; refreshed every 12 h.
 */
class RecompaCatalog(cacheDir: File) {
    data class Port(val game: String, val platform: String, val cover: String?, val hero: String?, val logo: String?, val shots: List<String>, val genre: String?)

    private val cache = File(cacheDir, "recompa-ports.json")          // slim: only what Alcove uses (~300 KB, not 9 MB)
    private val legacy = File(cacheDir, "recompa-index.json")
    @Volatile private var byPackage: Map<String, Port> = emptyMap()

    /** Reads the cached copy (call off the main thread). */
    fun loadCache() {
        runCatching { legacy.delete() }
        runCatching { if (cache.isFile && byPackage.isEmpty()) byPackage = readSlim(cache.readText()) }
    }

    private fun writeSlim(map: Map<String, Port>) {
        val o = JSONObject()
        map.forEach { (pkg, p) ->
            o.put(pkg, JSONArray().put(p.game).put(p.platform).put(p.cover ?: "").put(p.hero ?: "").put(p.logo ?: "").put(JSONArray(p.shots)).put(p.genre ?: ""))
        }
        runCatching { cache.writeText(o.toString()) }
    }

    private fun readSlim(text: String): Map<String, Port> {
        val o = JSONObject(text); val out = HashMap<String, Port>(o.length() * 2)
        o.keys().forEach { k ->
            val a = o.optJSONArray(k) ?: return@forEach
            fun str(i: Int) = a.optString(i).takeIf { it.isNotEmpty() }
            out[k] = Port(a.optString(0), a.optString(1), str(2), str(3), str(4), a.optJSONArray(5).strings(), str(6))
        }
        return out
    }

    fun find(pkg: String): Port? = byPackage[pkg]

    /** Downloads a fresh copy when the cache is older than 12 h. Returns true when the data changed. */
    fun refresh(force: Boolean = false): Boolean {
        if (!force && cache.isFile && System.currentTimeMillis() - cache.lastModified() < 12 * 3600_000L && byPackage.isNotEmpty()) return false
        val text = Net.text(URL) ?: return false
        val parsed = runCatching { parse(text) }.onFailure { Log.w(TAG, "catalog", it) }.getOrNull() ?: return false
        if (parsed.isEmpty()) return false
        writeSlim(parsed)
        val changed = parsed.keys != byPackage.keys
        byPackage = parsed
        return changed
    }

    private fun parse(text: String): Map<String, Port> {
        val root = JSONObject(text)
        if (root.optInt("schema_version", 1) > 1) return byPackage   // newer format than we understand: keep what we have
        val out = HashMap<String, Port>()
        val ports = root.optJSONArray("ports") ?: JSONArray()
        for (i in 0 until ports.length()) {
            val p = ports.optJSONObject(i) ?: continue
            val platform = PLATFORMS[p.optString("original_platform")] ?: p.optString("original_platform")
            if (platform == "other") continue                        // tools and stores (Recompa itself), not games
            val art = p.optJSONObject("art")
            val hd = { u: String? -> u?.takeIf { it.isNotEmpty() }?.replace(Regex("/t_[a-z_0-9]+/"), "/t_1080p/") }   // IGDB images at 1080p
            val port = Port(
                game = p.optString("game").ifEmpty { p.optString("name") },
                platform = platform,
                cover = art?.optString("igdb_cover")?.let(hd) ?: art?.optString("cover")?.takeIf { it.isNotEmpty() },
                hero = art?.optString("hero")?.takeIf { it.isNotEmpty() },
                logo = art?.optString("logo")?.takeIf { it.isNotEmpty() },
                shots = art?.optJSONArray("screenshots").strings().mapNotNull(hd).take(3),
                genre = art?.optJSONArray("genres")?.optString(0)?.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() },
            )
            p.optJSONArray("forks")?.let { forks -> for (f in 0 until forks.length()) forks.optJSONObject(f)?.optString("package")?.takeIf { it.isNotEmpty() }?.let { out[it] = port } }
        }
        return out
    }

    companion object {
        private const val TAG = "OdinRecompa"
        const val URL = "https://recompa.app/index.json"
        /** Recompa platform ids -> Alcove's */
        private val PLATFORMS = mapOf("gamecube" to "gc", "ps1" to "psx", "ds" to "nds", "mastersystem" to "sms", "genesis" to "genesis", "dreamcast" to "dreamcast", "psvita" to "psvita")
    }
}
