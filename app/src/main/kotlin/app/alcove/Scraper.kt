package app.alcove

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Small HTTP helper shared by the scrapers. */
object Net {
    fun open(url: String, headers: Map<String, String> = emptyMap()): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 25000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Alcove/1.0")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    fun text(url: String, headers: Map<String, String> = emptyMap()): String? = runCatching {
        val c = open(url, headers)
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else { Log.w("OdinNet", "HTTP ${c.responseCode} ${url.substringBefore('?')}"); null } }
        finally { c.disconnect() }
    }.getOrNull()

    fun bytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray? = runCatching {
        val c = open(url, headers)
        try { if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
    }.getOrNull()

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}

/** API keys and logins live in app-private storage, never in the editable /sdcard folder. */
class Secrets(ctx: Context) {
    private val p = ctx.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    companion object { val NAMES = listOf("sgdbKey", "ssDevId", "ssDevPassword", "ssUser", "ssPassword", "raUser", "raKey") }
    operator fun get(name: String): String? = p.getString(name, null)?.takeIf { it.isNotBlank() }
    fun set(name: String, value: String?) { require(name in NAMES); p.edit().putString(name, value?.trim()).apply() }
    fun status(): JSONObject {
        val s = this
        return JSONObject()
            .put("sgdb", s["sgdbKey"] != null)
            .put("screenscraper", s["ssUser"] != null && s["ssPassword"] != null)
            .put("screenscraperDev", s["ssDevId"] != null)
            .put("ra", s["raUser"] != null && s["raKey"] != null)
            .put("raUser", s["raUser"] ?: JSONObject.NULL)
    }
}

/**
 * Background artwork + metadata scraper. Sources, per item, in order:
 *  1. libretro-thumbnails (GitHub): box art, logo, screenshot, title screen. ROMs only. Free.
 *  2. libretro-database metadata DATs: description, year, genre, studio, publisher, players. ROMs. Free.
 *  2b. TheGamesDB (built-in index, no key): 1920x1080 fan art, large box art, logos. ROMs and Android/PC games.
 *  3. SteamGridDB (your API key): wide hero banners, logos, portrait + wide grids. ROMs and Android/PC games.
 *  4. ScreenScraper (your account): synopsis, 3D boxes, wheels, fanart. ROMs.
 * Runs on 4 threads; you can keep browsing. Results land in /Alcove/media and the database.
 */
class Scraper(
    private val storage: UiStorage,
    private val library: Library,
    private val apps: AppRepository,
    private val db: GameDb,
    private val secrets: Secrets,
    private val cacheDir: File,
    private val artIndex: ArtIndex,
    private val recompa: RecompaCatalog,
    private val onProgress: (done: Int, total: Int, found: Int, label: String) -> Unit,
    private val onFinished: (found: Int) -> Unit,
) {
    companion object {
        private const val TAG = "OdinScrape"
        const val RAW = "https://raw.githubusercontent.com/libretro-thumbnails"
        const val API = "https://api.github.com/repos/libretro-thumbnails"
        const val META = "https://raw.githubusercontent.com/libretro/libretro-database/master/metadat"
        const val SGDB = "https://www.steamgriddb.com/api/v2"
        val LIBRETRO_TYPES = mapOf("boxart" to "Named_Boxarts", "snap" to "Named_Snaps", "title" to "Named_Titles", "logo" to "Named_Logos")
        fun repo(sys: String) = sys.replace(' ', '_')
        /** libretro replaces these characters with '_' in thumbnail file names */
        fun fileKey(base: String) = base.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")
        private val REGION_ORDER = listOf("usa", "world", "europe", "japan")
        /** Consoles a native port's game most likely came from, searched in this order. */
        val PORT_SOURCES = listOf("switch", "gc", "wii", "n64", "ps2", "psx", "wiiu", "3ds", "nds", "snes", "gba", "dreamcast", "saturn", "genesis", "psp")
        /** Known native ports -> the game they are (kept in sync with KNOWN_PORTS in app.js). */
        private val KNOWN_PORTS = listOf(
            "opengoal" to "Jak and Daxter: The Precursor Legacy", "openrac" to "Ratchet & Clank", "projectcane" to "Sly Cooper and the Thievius Raccoonus",
            "dusklight" to "The Legend of Zelda: Twilight Princess", "harkinian|\bsoh\b" to "The Legend of Zelda: Ocarina of Time",
            "2 ?ship|zelda ?64 ?recomp" to "The Legend of Zelda: Majora's Mask", "\bsm64|render ?96" to "Super Mario 64", "starship|sf64" to "Star Fox 64",
            "spaghetti ?kart" to "Mario Kart 64", "nfsmw" to "Need for Speed: Most Wanted", "unleashed ?recomp" to "Sonic Unleashed", "perfect ?dark" to "Perfect Dark",
            "mareshine" to "Super Mario Sunshine", "project ?dodo" to "Animal Crossing: New Horizons",
        ).map { (re, t) -> Regex(re, RegexOption.IGNORE_CASE) to t }
        fun portTitle(label: String, pkg: String): String? = KNOWN_PORTS.firstOrNull { (re, _) -> re.containsMatchIn(label) || re.containsMatchIn(pkg) }?.second

        fun norm(s: String): String {
            val (t, _) = Library.parseTitle(s.replace('_', ' '))
            return Library.norm(t.removePrefix("The ").removePrefix("the "))
        }
    }

    data class Item(val id: String, val title: String, val platform: String, val rom: Library.Game?)

    private val running = AtomicBoolean(false)
    @Volatile private var cancelled = false
    val isRunning get() = running.get()
    fun cancel() { cancelled = true }

    /**
     * @param ids items to scrape (null = everything that is missing something)
     * @param kinds media kinds wanted ("boxart","logo","snap","title","hero","grid","box3d") — metadata is always fetched
     * @param force re-download even if present
     * @param match optional forced match for a single item: "libretro:<exact name>" or "sgdb:<game id>"
     */
    fun start(ids: Set<String>?, kinds: Set<String>, force: Boolean, match: String? = null) {
        if (!running.compareAndSet(false, true)) return
        cancelled = false
        Thread {
            var found = 0
            try { found = run(ids, kinds, force, match) } catch (t: Throwable) { Log.e(TAG, "scrape failed", t) }
            finally { running.set(false); onFinished(found) }
        }.apply { name = "scraper"; start() }
    }

    private fun items(ids: Set<String>?): List<Item> {
        val out = ArrayList<Item>()
        library.games.filter { ids == null || it.id in ids }.forEach { out += Item(it.id, it.title, it.platform, it) }
        // Android games / ports / PC / streaming apps (never utilities)
        apps.entriesWithPlatform().filter { (e, pid) -> (ids == null && pid != "apps") || (ids != null && e.pkg in ids) }
            .forEach { (e, pid) -> out += Item(e.pkg, recompa.find(e.pkg)?.game ?: if (pid == "ports" || pid == "pc") portTitle(e.label, e.pkg) ?: e.label else e.label, pid, null) }
        return out
    }

    private fun run(ids: Set<String>?, kinds: Set<String>, force: Boolean, match: String?): Int {
        val list = items(ids)
        if (list.isEmpty()) return 0
        val media = db.allMedia()
        val meta = db.allMeta()
        val done = AtomicInteger(0)
        val found = AtomicInteger(0)
        onProgress(0, list.size, 0, "")
        runCatching { artIndex.load(list.map { it.platform }.toSet() + PORT_SOURCES) }.onFailure { Log.w(TAG, "art index", it) }
        val pool = Executors.newFixedThreadPool(4)
        for (it in list) pool.execute {
            if (!cancelled) {
                val have = media[it.id].orEmpty().keys + libretroOnDisk(it)
                val n = runCatching { scrapeOne(it, kinds, have, meta[it.id], force, match) }
                    .onFailure { e -> Log.w(TAG, "item ${it.title}", e) }.getOrDefault(0)
                found.addAndGet(n)
            }
            val d = done.incrementAndGet()
            onProgress(d, list.size, found.get(), it.title)
        }
        pool.shutdown()
        pool.awaitTermination(3, TimeUnit.HOURS)
        return found.get()
    }

    private fun libretroOnDisk(it: Item): Set<String> {
        val g = it.rom ?: return emptySet()
        return LIBRETRO_TYPES.filter { (_, t) -> File(storage.mediaDir, "${g.platform}/$t/${fileKey(g.base)}.png").isFile }.keys
    }

    /** Returns the number of new files/fields found. */
    private fun scrapeOne(it: Item, kinds: Set<String>, have: Set<String>, meta: JSONObject?, force: Boolean, match: String?): Int {
        var n = 0
        val p = library.platform(it.platform)
        val want = { k: String -> k in kinds && (force || k !in have) }
        val g = it.rom
        val sys = p?.libretro
        val got = HashSet<String>()          // kinds found during this run
        val missing = { k: String -> k in kinds && k !in have && k !in got }

        // 1 + 2. libretro (ROMs)
        if (g != null && sys != null) {
            val forcedName = match?.takeIf { it.startsWith("libretro:") }?.removePrefix("libretro:")
            for ((kind, type) in LIBRETRO_TYPES) if (want(kind)) {
                val name = forcedName ?: libretroIndex(sys, type)?.let { idx -> bestMatch(g, idx) } ?: fileKey(g.base)
                val target = File(storage.mediaDir, "${g.platform}/$type/${fileKey(g.base)}.png")
                if (downloadLibretro(repo(sys), type, "$name.png", target)) { db.putMedia(it.id, kind, rel(target), "libretro"); got += kind; n++ }
            }
            if (force || meta == null || meta.optString("synopsis").isEmpty()) {
                libretroMeta(sys)?.let { idx ->
                    val m = (forcedName?.let { idx[norm(it)] }) ?: idx[norm(g.base)] ?: idx[norm(g.title)]
                    if (m != null) { db.putMeta(it.id, m, "libretro", force); n++ }
                }
            }
        }

        // 2a. Recompa: curated art for known ports (official IGDB cover + screenshots at 1080p, SteamGridDB hero + logo)
        if (g == null) recompa.find(it.id)?.let { rp ->
            fun get(kind: String, url: String?) {
                if (url == null || !(force || kind !in have) || kind in got) return
                val ext = url.substringAfterLast('.').substringBefore('?').take(4).lowercase(Locale.ROOT).ifEmpty { "jpg" }
                val f = File(storage.mediaDir, "recompa/${safeName(it.id)}/$kind.$ext")
                Net.bytes(url)?.takeIf { b -> b.size > 1000 }?.let { b -> storage.atomicWrite(f, b); db.putMedia(it.id, kind, rel(f), "recompa"); got += kind; n++ }
            }
            if ("boxart" in kinds) get("boxart", rp.cover)
            if ("hero" in kinds) get("hero", rp.hero)
            if ("logo" in kinds) get("logo", rp.logo)
            if ("fanart" in kinds) rp.shots.forEachIndexed { i, u -> get(if (i == 0) "fanart" else "fanart${i + 1}", u) }
            if (meta?.optString("genre").isNullOrEmpty() && rp.genre != null) { db.putMeta(it.id, JSONObject().put("genre", rp.genre), "recompa", false); n++ }
        }

        // 2b. TheGamesDB HD art (fan art for backgrounds, large box art for showpiece covers)
        val tgMatch = artIndex.find(it.platform, if (g != null) g.title else it.title)
            ?: if (g == null && (it.platform == "ports" || it.platform == "pc")) PORT_SOURCES.firstNotNullOfOrNull { src -> artIndex.find(src, it.title) } else null
        tgMatch?.let { tg ->
            val seen = HashSet<Int>()   // TheGamesDB sometimes has the same picture uploaded twice: keep one
            // pictures kept from an earlier fetch count too, or a top-up adds a copy of one already there
            if (!force) File(storage.mediaDir, "tgdb/${safeName(it.id)}").listFiles { f -> f.name.startsWith("fanart") }
                ?.forEach { f -> runCatching { seen.add(f.readBytes().contentHashCode()) } }
            fun get(kind: String, path: String): Boolean {
                val f = File(storage.mediaDir, "tgdb/${safeName(it.id)}/$kind.${path.substringAfterLast('.')}")
                val b = Net.bytes("https://cdn.thegamesdb.net/images/$path")?.takeIf { b -> b.size > 1000 } ?: return false
                if (kind.startsWith("fanart") && !seen.add(b.contentHashCode())) return false
                storage.atomicWrite(f, b); db.putMedia(it.id, kind, rel(f), "thegamesdb"); got += kind; n++; return true
            }
            if ("fanart" in kinds) {
                var k = 0
                for (s in tg.fanart) {
                    if (k >= 3) break
                    val key = if (k == 0) "fanart" else "fanart${k + 1}"
                    if (!(force || key !in have)) { k++; continue }
                    if (get(key, "original/fanart/${tg.id}-$s.jpg")) k++
                }
                // a fresh fetch that found fewer pictures than before: drop the old extras (they belonged to another match)
                if (force) for (j in k until 3) { val key = if (j == 0) "fanart" else "fanart${j + 1}"; if (key in have) { db.removeMedia(it.id, key); File(storage.mediaDir, "tgdb/${safeName(it.id)}").listFiles { f -> f.name.startsWith("$key.") }?.forEach { f -> f.delete() } } }
            }
            if ("boxart" in kinds && tg.box.isNotEmpty() && (force || "boxart_hq" !in have)) get("boxart_hq", "large/boxart/front/${tg.id}-${tg.box}.jpg")
            if (tg.logo && missing("logo")) get("logo", "original/clearlogo/${tg.id}.png")
            if (tg.shots.isNotEmpty() && missing("snap")) get("snap", "original/screenshots/${tg.id}-${tg.shots[0]}.jpg")
        }

        // 3. SteamGridDB
        val sgdbKey = secrets["sgdbKey"]
        if (sgdbKey != null && listOf("hero", "grid", "logo", "boxart").any(want)) {
            val gameId = match?.takeIf { it.startsWith("sgdb:") }?.removePrefix("sgdb:") ?: sgdbFind(sgdbKey, cleanTitle(it.title))
            if (gameId != null) {
                val auth = mapOf("Authorization" to "Bearer $sgdbKey")
                fun first(path: String): String? = Net.text("$SGDB/$path", auth)?.let { s ->
                    runCatching { JSONObject(s).optJSONArray("data")?.optJSONObject(0)?.optString("url") }.getOrNull()?.takeIf { u -> u.isNotEmpty() }
                }
                fun save(kind: String, url: String?) {
                    if (url == null) return
                    val ext = url.substringAfterLast('.', "png").take(4).lowercase(Locale.ROOT)
                    val f = File(storage.mediaDir, "sgdb/${safeName(it.id)}/$kind.$ext")
                    Net.bytes(url)?.takeIf { b -> b.size > 500 }?.let { b -> storage.atomicWrite(f, b); db.putMedia(it.id, kind, rel(f), "steamgriddb"); n++ }
                }
                if (want("hero")) save("hero", first("heroes/game/$gameId?dimensions=1920x620,3840x1240"))
                if (want("logo")) save("logo", first("logos/game/$gameId"))
                if (want("grid")) save("grid", first("grids/game/$gameId?dimensions=920x430,460x215"))
                if (want("boxart") && (g == null || "boxart" !in have)) save("boxart", first("grids/game/$gameId?dimensions=600x900"))
            }
        }

        // 4. ScreenScraper (ROMs)
        val ssUser = secrets["ssUser"]; val ssPass = secrets["ssPassword"]
        val ssId = p?.json?.optInt("screenscraper", 0) ?: 0
        if (g != null && ssUser != null && ssPass != null && ssId > 0 && (force || meta?.optString("synopsis").isNullOrEmpty() || listOf("box3d").any(want))) {
            n += screenScraper(it, g, ssId, ssUser, ssPass, want)
        }
        return n
    }

    private fun rel(f: File) = f.absolutePath.removePrefix(storage.root.absolutePath).trimStart('/')

    private fun cleanTitle(t: String) = Library.parseTitle(t).first.replace(Regex("[™®]"), "").trim()

    // ------------------------------------------------------------------ libretro thumbnails

    private class Index(val exact: Set<String>, val byNorm: Map<String, List<String>>)
    private val indexes = HashMap<String, Index?>()
    private val rootTrees = HashMap<String, JSONArray?>()

    @Synchronized
    private fun libretroIndex(sys: String, type: String): Index? {
        val key = "$sys/$type"
        if (indexes.containsKey(key)) return indexes[key]
        val f = File(cacheDir, "thumbidx/${safeName(key)}.txt")
        val fresh = f.isFile && System.currentTimeMillis() - f.lastModified() < 7L * 86_400_000
        val names = if (fresh) f.readLines() else fetchTree(repo(sys), type)
            ?.also { l -> f.parentFile?.mkdirs(); f.writeText(l.joinToString("\n")) } ?: if (f.isFile) f.readLines() else null
        return names?.let { l -> Index(l.toHashSet(), l.groupBy { norm(it) }) }.also { indexes[key] = it }
    }

    private fun fetchTree(repo: String, type: String): List<String>? {
        val root = rootTrees.getOrPut(repo) {
            Net.text("$API/$repo/git/trees/master")?.let { runCatching { JSONObject(it).getJSONArray("tree") }.getOrNull() }
        } ?: return null
        val sha = (0 until root.length()).map { root.getJSONObject(it) }.firstOrNull { it.optString("path") == type }?.optString("sha")
            ?: return emptyList()
        val tree = Net.text("$API/$repo/git/trees/$sha")?.let { runCatching { JSONObject(it).getJSONArray("tree") }.getOrNull() } ?: return null
        return (0 until tree.length()).map { tree.getJSONObject(it).optString("path") }.filter { it.endsWith(".png", true) }.map { it.dropLast(4) }
    }

    private fun bestMatch(g: Library.Game, idx: Index): String? {
        val exact = fileKey(g.base)
        if (exact in idx.exact) return exact
        val cands = idx.byNorm[norm(g.base)] ?: idx.byNorm[norm(g.title)] ?: return null
        val mine = g.tags.flatMap { it.split(',') }.map { it.trim().lowercase(Locale.ROOT) }.toSet()
        return cands.maxByOrNull { c ->
            val tags = Regex("\\(([^)]*)\\)").findAll(c).flatMap { it.groupValues[1].split(',') }.map { it.trim().lowercase(Locale.ROOT) }.toSet()
            var s = 0
            if (tags.any { it in mine }) s += 100
            REGION_ORDER.forEachIndexed { i, r -> if (r in tags) s += (REGION_ORDER.size - i) * 10 }
            if (!c.contains("(Beta") && !c.contains("(Proto") && !c.contains("(Demo")) s += 5
            s - c.length / 20
        }
    }

    /** Candidate names for manual matching. */
    fun libretroCandidates(g: Library.Game, limit: Int = 8): List<String> {
        val sys = library.platform(g.platform)?.libretro ?: return emptyList()
        val idx = libretroIndex(sys, "Named_Boxarts") ?: return emptyList()
        val words = norm(g.title).chunked(3).toSet()
        return idx.exact.asSequence().map { it to norm(it) }
            .map { (n, k) -> n to words.count { w -> k.contains(w) } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }.toList()
    }

    private fun downloadLibretro(repo: String, type: String, file: String, target: File, hops: Int = 0): Boolean {
        val bytes = Net.bytes("$RAW/$repo/master/${Uri.encode(type)}/${Uri.encode(file)}") ?: return false
        val png = bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()
        if (!png) {                       // git symlink: the body is the link target
            if (hops >= 2 || bytes.size > 1024) return false
            val parts = String(bytes).trim().split('/').filter { it.isNotEmpty() && it != "." }
            val (t, f) = if (parts.size >= 2 && parts[0] == "..") parts[1] to parts.drop(2).joinToString("/") else type to parts.joinToString("/")
            return downloadLibretro(repo, t, f, target, hops + 1)
        }
        storage.atomicWrite(target, bytes)
        return true
    }

    // ------------------------------------------------------------------ libretro metadata DATs

    private val metaIdx = HashMap<String, Map<String, JSONObject>?>()

    /** normalised game name -> {synopsis, year, genre, developer, publisher, players} for one system. */
    @Synchronized
    private fun libretroMeta(sys: String): Map<String, JSONObject>? {
        if (metaIdx.containsKey(sys)) return metaIdx[sys]
        val cache = File(cacheDir, "meta/${safeName(sys)}.json")
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < 30L * 86_400_000
        val map: Map<String, JSONObject>? = if (fresh) readMetaCache(cache) else {
            val merged = HashMap<String, JSONObject>()
            val file = Net.enc(sys) + ".dat"
            // Full per-system files (PS1/PS2/PSP have descriptions), then the per-field folders.
            for (url in listOf("$META/$file", "$META/redump/$file", "$META/no-intro/$file")) Net.text(url)?.let { parseDat(it, merged) }
            for (field in listOf("releaseyear", "developer", "publisher", "maxusers", "genre")) Net.text("$META/$field/$file")?.let { parseDat(it, merged) }
            if (merged.isEmpty()) null else merged.also { m ->
                cache.parentFile?.mkdirs()
                cache.writeText(JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }.toString())
            }
        }
        metaIdx[sys] = map
        return map
    }

    private fun readMetaCache(f: File): Map<String, JSONObject>? = runCatching {
        val o = JSONObject(f.readText()); buildMap { o.keys().forEach { put(it, o.getJSONObject(it)) } }
    }.getOrNull()

    /** clrmamepro DAT: game ( name "…" | comment "…"  description "…"  developer "…" … ) */
    private fun parseDat(text: String, into: HashMap<String, JSONObject>) {
        val field = Regex("^\\s*(name|comment|description|developer|publisher|releaseyear|users|genre)\\s+\"(.*)\"\\s*$")
        var name: String? = null
        var cur: JSONObject? = null
        var depth = 0
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("game (") || t == "game (") { depth = 1; name = null; cur = JSONObject(); continue }
            if (depth == 0) continue
            if (t.startsWith("rom (") || t.startsWith("rom(")) { if (!t.endsWith(")")) depth++; continue }
            if (t == ")") {
                depth--
                if (depth == 0) {
                    val n = name; val c = cur
                    if (n != null && c != null && c.length() > 0) {
                        val e = into.getOrPut(norm(n)) { JSONObject() }
                        c.keys().forEach { k -> if (!e.has(k)) e.put(k, c.get(k)) }
                    }
                    cur = null
                }
                continue
            }
            if (depth != 1) continue
            val m = field.matchEntire(line) ?: continue
            val (k, v) = m.destructured
            when (k) {
                "name", "comment" -> if (name == null) name = v
                "description" -> if (v.length > 40) cur?.put("synopsis", v)   // short "description"s are just the title
                "releaseyear" -> cur?.put("year", v)
                "users" -> cur?.put("players", v)
                else -> cur?.put(k, v)
            }
        }
    }

    // ------------------------------------------------------------------ SteamGridDB

    private fun sgdbFind(key: String, title: String): String? {
        val s = Net.text("$SGDB/search/autocomplete/${Net.enc(title)}", mapOf("Authorization" to "Bearer $key")) ?: return null
        return runCatching { JSONObject(s).optJSONArray("data")?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }?.toString() }.getOrNull()
    }

    /** [{source:"sgdb", key, name, year}] for manual matching. */
    fun sgdbCandidates(title: String): JSONArray {
        val key = secrets["sgdbKey"] ?: return JSONArray()
        val s = Net.text("$SGDB/search/autocomplete/${Net.enc(cleanTitle(title))}", mapOf("Authorization" to "Bearer $key")) ?: return JSONArray()
        val out = JSONArray()
        runCatching {
            val d = JSONObject(s).optJSONArray("data") ?: JSONArray()
            for (i in 0 until minOf(8, d.length())) {
                val o = d.getJSONObject(i)
                val year = o.optLong("release_date", 0).takeIf { it > 0 }?.let { java.util.Calendar.getInstance().apply { timeInMillis = it * 1000 }.get(java.util.Calendar.YEAR) }
                out.put(JSONObject().put("source", "sgdb").put("key", "sgdb:${o.optInt("id")}").put("name", o.optString("name")).put("year", year ?: JSONObject.NULL))
            }
        }
        return out
    }

    // ------------------------------------------------------------------ ScreenScraper

    private fun screenScraper(it: Item, g: Library.Game, systemId: Int, user: String, pass: String, want: (String) -> Boolean): Int {
        val dev = secrets["ssDevId"] ?: BuildConfigFallback.SS_DEV_ID
        val devPass = secrets["ssDevPassword"] ?: BuildConfigFallback.SS_DEV_PASSWORD
        if (dev.isEmpty()) return 0
        val url = "https://api.screenscraper.fr/api2/jeuInfos.php?devid=${Net.enc(dev)}&devpassword=${Net.enc(devPass)}&softname=Alcove" +
            "&output=json&ssid=${Net.enc(user)}&sspassword=${Net.enc(pass)}&systemeid=$systemId&romtype=rom" +
            "&romnom=${Net.enc(g.file)}&romtaille=${g.size}"
        val jeu = Net.text(url)?.let { s -> runCatching { JSONObject(s).getJSONObject("response").getJSONObject("jeu") }.getOrNull() } ?: return 0
        var n = 0
        fun pick(arr: JSONArray?, key: String = "text", lang: String? = null): String? {
            if (arr == null) return null
            val list = (0 until arr.length()).map { arr.getJSONObject(it) }
            return (list.firstOrNull { o -> lang != null && o.optString("langue") == lang } ?: list.firstOrNull { o -> o.optString("region") in listOf("us", "wor", "ss") } ?: list.firstOrNull())?.optString(key)
        }
        val m = JSONObject()
        pick(jeu.optJSONArray("synopsis"), lang = "en")?.let { m.put("synopsis", it) }
        pick(jeu.optJSONArray("dates"))?.take(4)?.let { m.put("year", it) }
        jeu.optJSONObject("developpeur")?.optString("text")?.let { m.put("developer", it) }
        jeu.optJSONObject("editeur")?.optString("text")?.let { m.put("publisher", it) }
        jeu.optJSONObject("joueurs")?.optString("text")?.let { m.put("players", it) }
        jeu.optJSONArray("genres")?.optJSONObject(0)?.optJSONArray("noms")?.let { pick(it, lang = "en") }?.let { m.put("genre", it) }
        if (m.length() > 0) { db.putMeta(it.id, m, "screenscraper", true); n++ }
        val medias = jeu.optJSONArray("medias") ?: JSONArray()
        fun media(type: String): String? = (0 until medias.length()).map { medias.getJSONObject(it) }.filter { o -> o.optString("type") == type }
            .sortedBy { o -> listOf("us", "wor", "eu", "ss", "jp").indexOf(o.optString("region")).let { r -> if (r < 0) 9 else r } }.firstOrNull()?.optString("url")
        fun save(kind: String, type: String) {
            if (!want(kind)) return
            val u = media(type) ?: return
            val f = File(storage.mediaDir, "ss/${safeName(it.id)}/$kind.png")
            Net.bytes(u)?.takeIf { b -> b.size > 500 }?.let { b -> storage.atomicWrite(f, b); db.putMedia(it.id, kind, rel(f), "screenscraper"); n++ }
        }
        save("box3d", "box-3D"); save("logo", "wheel-hd"); save("hero", "fanart"); save("boxart", "box-2D"); save("snap", "ss")
        // Gameplay clip for the video background (normalized = short, small, silent-loop friendly)
        if (want("video")) (media("video-normalized") ?: media("video"))?.let { u ->
            val f = File(storage.mediaDir, "ss/${safeName(it.id)}/video.mp4")
            if (!f.isFile) Net.bytes(u)?.takeIf { b -> b.size > 20_000 }?.let { b -> storage.atomicWrite(f, b); db.putMedia(it.id, "video", rel(f), "screenscraper"); n++ }
        }
        return n
    }
}

/**
 * ScreenScraper requires a developer ID for the app itself. Builders can put theirs here
 * (or users can enter one in Settings › Scrapers). Left empty in source on purpose.
 */
object BuildConfigFallback {
    const val SS_DEV_ID = ""
    const val SS_DEV_PASSWORD = ""
}

/**
 * Compact index of TheGamesDB (built by tools/build_art_index.py, shipped in assets): which TGDB game matches
 * a title on each system and which HD images exist. Loaded per platform on demand.
 */
class ArtIndex(private val open: () -> java.io.InputStream) {
    data class Entry(val id: Int, val year: Int, val fanart: List<String>, val logo: Boolean, val box: String, val shots: List<String>) {
        val score get() = fanart.size * 3 + (if (logo) 2 else 0) + (if (box.isNotEmpty()) 1 else 0) + minOf(2, shots.size)
    }
    private val byPlatform = java.util.concurrent.ConcurrentHashMap<String, Map<String, List<Entry>>>()

    @Synchronized fun load(platforms: Set<String>) {
        val need = platforms - byPlatform.keys
        if (need.isEmpty()) return
        val tmp = HashMap<String, HashMap<String, MutableList<Entry>>>()
        java.util.zip.GZIPInputStream(open()).bufferedReader().useLines { lines ->
            for (l in lines) {
                val tab = l.indexOf('\t'); if (tab < 0 || l.substring(0, tab) !in need) continue
                val f = l.split('\t'); if (f.size < 8) continue
                val list = { s: String -> if (s.isEmpty()) emptyList() else s.split(',') }
                val id = f[2].toInt()
                tmp.getOrPut(f[0]) { HashMap() }.getOrPut(f[1]) { ArrayList() } +=
                    Entry(id, f[3].toIntOrNull() ?: 9999, list(f[4]).filter { "$id-$it" !in BAD_FANART }, f[5] == "1", f[6], list(f[7]))
            }
        }
        need.forEach { byPlatform[it] = tmp[it] ?: emptyMap() }
    }

    fun find(platform: String, title: String): Entry? {
        val m = byPlatform[platform] ?: return null
        val n = normalize(title); if (n.isEmpty()) return null
        m[n]?.let { return best(it) }
        // near-miss: same first word, high token overlap ("Ratchet & Clank" vs "Ratchet and Clank")
        val toks = n.split(' ').toSet(); if (toks.size < 2) return null
        val first = n.substringBefore(' ')
        var bestE: Entry? = null; var bestS = 0.0
        for ((k, v) in m) {
            if (!k.startsWith(first)) continue
            val kt = k.split(' ').toSet()
            val s = toks.intersect(kt).size.toDouble() / toks.union(kt).size
            if (s > bestS) { bestS = s; bestE = best(v) }
        }
        return if (bestS >= 0.75) bestE else null
    }

    private fun best(l: List<Entry>) = l.maxWith(compareBy<Entry> { it.score }.thenByDescending { it.year })

    companion object {
        private val STOP = setOf("the", "a", "an")
        /** TheGamesDB images filed under the wrong game ("id-n"). 5272 = NFS Most Wanted (2005): 3, 4 and 6 are from the 2012 remake. */
        private val BAD_FANART = setOf("5272-3", "5272-4", "5272-6")
        /** Must match normalize() in tools/build_art_index.py */
        fun normalize(s: String): String {
            var t = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
            t = t.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            t = t.replace("&", " and ")
            t = t.replace(Regex("^(.*), (the|a|an)\\b"), "$2 $1")
            t = t.replace(Regex("[^a-z0-9]+"), " ")
            return t.split(' ').filter { it.isNotEmpty() && it !in STOP }.joinToString(" ")
        }
    }
}
