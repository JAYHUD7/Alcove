package app.alcove

import android.content.Context
import android.os.storage.StorageManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * The game library: platforms (platforms.json), ROM scanning, Smart Scan auto-discovery and the
 * unified item feed the UI renders (ROMs + Android games/ports/streaming/PC apps in one list).
 *
 * Platform detection for a file:
 *  - a folder named like a platform ("GBA", "PS2 Games", "Dreamcast"…) claims everything under it
 *    that has one of that platform's extensions;
 *  - elsewhere, a file is only picked up if its extension belongs to exactly one platform.
 * Emulator data folders (saves, BIOS, an emulator's own folder…) are never scanned.
 */
class Library(private val ctx: Context, private val storage: UiStorage, private val db: GameDb) {

    data class Platform(
        val id: String, val name: String, val libretro: String?, val exts: Set<String>, val aliases: Set<String>,
        val packages: Set<String>, val packagePatterns: List<Regex>, val virtual: Boolean, val json: JSONObject,
    )

    data class Game(
        val id: String, val platform: String, val path: String, val file: String, val base: String,
        val title: String, val tags: List<String>, val size: Long, val mtime: Long, val added: Long,
    )

    @Volatile var platforms: List<Platform> = emptyList(); private set
    @Volatile var games: List<Game> = emptyList(); private set
    private val byId = HashMap<String, Game>()
    @Volatile var scanning = false; private set
    /** Folders the ROM content provider may serve. */
    @Volatile var allowedRoots: List<String> = emptyList(); private set

    // ------------------------------------------------------------------ platforms

    fun loadPlatforms() {
        val arr = storage.readJson("platforms.json")?.optJSONArray("platforms") ?: return
        val out = ArrayList<Platform>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isEmpty()) continue
            out += Platform(
                id = id, name = o.optString("name", id), libretro = o.optString("libretro").ifEmpty { null }?.takeIf { it != "null" },
                exts = o.optJSONArray("exts").strings().map { it.lowercase(Locale.ROOT).trimStart('.') }.toSet(),
                aliases = (o.optJSONArray("aliases").strings() + id + o.optString("short") + o.optString("name") +
                    (o.optString("maker") + " " + o.optString("name"))).map { norm(it) }.filter { it.isNotEmpty() }.toSet(),
                packages = o.optJSONArray("packages").strings().toSet(),
                packagePatterns = o.optJSONArray("packagePatterns").strings().mapNotNull { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() },
                virtual = o.optBoolean("virtual", false), json = o,
            )
        }
        platforms = out
        dataDirNames = DATA_DIRS + emulatorNames()
    }

    fun platform(id: String) = platforms.firstOrNull { it.id == id }

    fun matchPlatform(folderName: String): Platform? {
        val n = norm(stripGeneric(folderName))
        if (n.isEmpty()) return null
        return platforms.firstOrNull { !it.virtual && it.exts.isNotEmpty() && n in it.aliases }
    }

    // ------------------------------------------------------------------ folders

    fun romFolders(): List<String> =
        storage.readJson(UiStorage.SETTINGS)?.optJSONArray("romFolders").strings().filter { it.isNotBlank() }

    /** A folder inside some app's data or assets (e.g. ACNH/romfs/Videogame): its files belong to that app. */
    fun isInsideAppData(path: String) = path.split('/').any { it.isNotEmpty() && isDataDir(it) }

    /** Drops folders an older Smart Scan added from inside app data. Returns the new list, or null if nothing changed. */
    @Synchronized
    fun pruneFolders(): List<String>? {
        val s = storage.readJson(UiStorage.SETTINGS) ?: return null
        val cur = s.optJSONArray("romFolders").strings()
        val keep = cur.filter { !isInsideAppData(it) }
        if (keep.size == cur.size) return null
        s.put("romFolders", JSONArray(keep))
        storage.atomicWrite(File(storage.root, UiStorage.SETTINGS), s.toString(2).toByteArray())
        return keep
    }

    /** Add folders to settings.json (keeps the UI's other settings untouched). Returns the new list. */
    @Synchronized
    fun addFolders(paths: List<String>): List<String> {
        val s = storage.readJson(UiStorage.SETTINGS) ?: JSONObject()
        val cur = s.optJSONArray("romFolders").strings().toMutableList()
        val ignored = s.optJSONArray("ignoredFolders").strings()   // ones you removed: discovery leaves them out
        for (p in paths) if (cur.none { p == it || p.startsWith("$it/") } && ignored.none { p == it || p.startsWith("$it/") }) {
            cur.removeAll { it.startsWith("$p/") }             // a parent replaces its children
            cur += p
        }
        if (cur == s.optJSONArray("romFolders").strings()) return cur
        s.put("romFolders", JSONArray(cur))
        storage.atomicWrite(File(storage.root, UiStorage.SETTINGS), s.toString(2).toByteArray())
        return cur
    }

    fun volumes(): List<Pair<String, String>> {
        val sm = ctx.getSystemService(StorageManager::class.java)
        return sm.storageVolumes.mapNotNull { v ->
            val dir = v.directory ?: return@mapNotNull null
            dir.absolutePath to (v.getDescription(ctx) ?: dir.name)
        }
    }

    /**
     * Smart Scan discovery: walks every storage volume (internal + SD + USB, 4 levels deep) and
     * returns folders that are platform folders or hold files with a ROM-only extension.
     */
    fun discover(progress: (String) -> Unit = {}): List<String> {
        loadPlatforms()
        val unique = uniqueExtensions()
        val skipTop = setOf("android", "alcove", "overworld", "odinlauncher", "dcim", "pictures", "music", "movies", "alarms", "notifications",
            "ringtones", "podcasts", "audiobooks", "recordings", "documents", "download", "downloads")
        val found = LinkedHashSet<String>()
        val apps = installedAppNames()
        fun walk(dir: File, depth: Int) {
            if (depth > 4) return
            val kids = dir.listFiles() ?: return
            progress(dir.name)
            for (d in kids) {
                if (!d.isDirectory || d.name.startsWith(".") || isDataDir(d.name)) continue
                if (depth == 0 && norm(d.name) in skipTop) continue
                if (isAppFolder(d.name, apps)) continue
                when {
                    // a folder named after a console must really hold its games (not, say, button-prompt images)
                    matchPlatform(d.name)?.let { p -> holdsGames(d, p.exts) } == true -> found += d.absolutePath
                    hasRoms(d, unique) -> found += d.absolutePath
                    else -> walk(d, depth + 1)
                }
            }
        }
        for ((root, _) in volumes()) walk(File(root), 0)
        // Downloads often hold loose ROMs: add it only if it really has some.
        for ((root, _) in volumes()) File(root, "Download").takeIf { hasRoms(it, unique) }?.let { found += it.absolutePath }
        return found.toList()
    }

    /** Installed apps' package names + labels, normalised: a folder named after one holds that app's files. */
    private fun installedAppNames(): List<String> = runCatching {
        val pm = ctx.packageManager
        pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map { norm(it.activityInfo.packageName + " " + it.loadLabel(pm)) }
    }.getOrDefault(emptyList())

    /** "Strikers" (io.github.keewhi.strikers), "pocket-hollow" (dev.foxhollow.pocket): a port's own folder, whose disc
     *  image is that port's, not a game for the library. Console-named folders never count. */
    private fun isAppFolder(name: String, apps: List<String>): Boolean {
        if (matchPlatform(name) != null) return false
        val words = stripGeneric(name).split(Regex("[^A-Za-z0-9]+|(?<=[a-z])(?=[A-Z])")).map { norm(it) }.filter { it.length >= 4 }
        return words.isNotEmpty() && apps.any { a -> words.all { it in a } }
    }

    private fun holdsGames(dir: File, exts: Set<String>, depth: Int = 0): Boolean {
        val kids = dir.listFiles() ?: return false
        if (kids.asSequence().take(400).any { it.isFile && extOf(it.name.lowercase(Locale.ROOT)) in exts }) return true
        return depth < 1 && kids.asSequence().filter { it.isDirectory && !it.name.startsWith(".") }.take(60).any { holdsGames(it, exts, depth + 1) }
    }

    private fun hasRoms(dir: File, unique: Map<String, String>): Boolean {
        val files = dir.listFiles()?.asSequence()?.take(400)?.filter { it.isFile && it.length() > 1024 }?.toList() ?: return false
        if (files.any { extOf(it.name) in unique }) return true
        // .iso / .chd / .cue / .zip …: open a few and see whether they're games
        val shared = sharedExtensions(); val byPath = games.associateBy { it.path }
        return files.filter { extOf(it.name) in shared }.take(6).any { sniffed(it, extOf(it.name), shared, unique, byPath) != null }
    }

    /** Extensions several systems share → those systems (the Sniffer reads these files to tell them apart). */
    private fun sharedExtensions(): Map<String, Set<String>> {
        val owners = HashMap<String, MutableSet<String>>()
        platforms.filter { !it.virtual }.forEach { p -> p.exts.forEach { owners.getOrPut(it) { HashSet() } += p.id } }
        return owners.filterValues { it.size > 1 }
    }

    /** Which system a shared-extension file belongs to, from its contents; remembered while the file is unchanged. */
    private fun sniffed(f: File, ext: String, shared: Map<String, Set<String>>, unique: Map<String, String>, byPath: Map<String, Game>): String? {
        val allowed = shared[ext] ?: return null
        val known = byPath[f.absolutePath]
        if (known != null && known.size == f.length() && known.mtime == f.lastModified() && known.platform in allowed) return known.platform
        return Sniffer.identify(f, ext, allowed, unique)
    }

    fun identify(f: File): String? { val e = extOf(f.name); return uniqueExtensions()[e] ?: sniffed(f, e, sharedExtensions(), uniqueExtensions(), emptyMap()) }

    private fun uniqueExtensions(): Map<String, String> {
        val owners = HashMap<String, MutableSet<String>>()
        platforms.filter { !it.virtual }.forEach { p -> p.exts.forEach { owners.getOrPut(it) { HashSet() } += p.id } }
        return owners.filterValues { it.size == 1 }.mapValues { it.value.first() }
    }

    /** Folders that look like ROM collections (for the folder picker's suggestions). */
    fun suggestFolders(): JSONArray {
        val out = JSONArray()
        discover().forEach { p -> out.put(JSONObject().put("path", p).put("platform", matchPlatform(File(p).name)?.id ?: JSONObject.NULL)) }
        return out
    }

    fun listDir(path: String): JSONObject {
        val dir = File(path).canonicalFile
        val o = JSONObject().put("path", dir.path)
        if (!dir.path.startsWith("/storage/") || !dir.isDirectory) return o.put("error", "not accessible").put("dirs", JSONArray())
        val vols = volumes().map { it.first }
        o.put("parent", if (vols.any { it == dir.path }) JSONObject.NULL else dir.parent ?: JSONObject.NULL)
        val kids = dir.listFiles() ?: emptyArray()
        val dirs = JSONArray()
        kids.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase(Locale.ROOT) }
            .forEach { dirs.put(JSONObject().put("name", it.name).put("platform", matchPlatform(it.name)?.id ?: JSONObject.NULL)) }
        return o.put("dirs", dirs).put("files", kids.count { it.isFile }).put("platform", matchPlatform(dir.name)?.id ?: JSONObject.NULL)
    }

    // ------------------------------------------------------------------ scanning

    fun loadFromDb() {
        setGames(db.allGames().map { Game(it.id, it.platform, it.path, it.file, it.base, it.title, it.tags, it.size, it.mtime, it.added) })
        allowedRoots = romFolders()
    }

    private fun setGames(list: List<Game>) {
        synchronized(byId) { byId.clear(); list.forEach { byId[it.id] = it } }
        games = list
    }

    fun game(id: String): Game? = synchronized(byId) { byId[id] }

    /** Full rescan of the configured folders. Blocking: call from a background thread. */
    fun scan(progress: (Int, String) -> Unit): Int {
        scanning = true
        try {
            loadPlatforms()
            val folders = romFolders().filter { !isInsideAppData(it) }
            allowedRoots = folders
            val unique = uniqueExtensions(); val shared = sharedExtensions(); val byPath = games.associateBy { it.path }
            val found = LinkedHashMap<String, Game>()
            var lastReport = 0L
            fun walk(dir: File, ctxPlatform: Platform?, depth: Int) {
                if (depth > 6) return
                val now = System.currentTimeMillis()
                if (now - lastReport > 150) { progress(found.size, dir.name); lastReport = now }
                val kids = dir.listFiles() ?: return
                val p = matchPlatform(dir.name) ?: ctxPlatform
                val files = kids.filter { it.isFile }
                val names = files.map { it.name.lowercase(Locale.ROOT) }.toSet()
                val hasCue = names.any { it.endsWith(".cue") || it.endsWith(".gdi") }
                val m3uParts = files.filter { it.name.endsWith(".m3u", true) }
                    .flatMap { f -> runCatching { f.readLines() }.getOrDefault(emptyList()) }
                    .map { it.trim().substringAfterLast('/').lowercase(Locale.ROOT) }.toSet()
                for (f in files) {
                    if (f.name.startsWith(".")) continue
                    val lname = f.name.lowercase(Locale.ROOT)
                    if (lname in m3uParts) continue
                    val ext = extOf(lname)
                    if (hasCue && (ext == "bin" || ext == "raw" || ext == "img")) continue
                    if (f.length() < 1024 && ext !in SHEETS) continue        // (a .cue sheet is a few hundred bytes)
                    val pid = when {
                        p != null && ext in p.exts -> p.id
                        p == null -> unique[ext] ?: sniffed(f, ext, shared, unique, byPath)
                        else -> null
                    } ?: continue
                    found[f.absolutePath] = makeGame(f, pid)
                }
                kids.filter { it.isDirectory && !it.name.startsWith(".") && !isDataDir(it.name) }.forEach { walk(it, p, depth + 1) }
            }
            for (path in folders) File(path).takeIf { it.isDirectory }?.let { walk(it, null, 0) }
            val list = found.values.sortedWith(compareBy({ it.platform }, { it.title.lowercase(Locale.ROOT) }))
            db.replaceGames(list.map { GameDb.GameRow(it.id, it.platform, it.path, it.file, it.base, it.title, it.tags, it.size, it.mtime, 0) })
            loadFromDb()
            progress(list.size, "")
            return list.size
        } finally {
            scanning = false
        }
    }

    private fun makeGame(f: File, pid: String): Game {
        val base = baseName(f.name)
        val (title, tags) = parseTitle(base)
        return Game("g" + sha1(f.absolutePath).take(14), pid, f.absolutePath, f.name, base, title, tags, f.length(), f.lastModified(), 0)
    }

    @Volatile private var dataDirNames: Set<String> = DATA_DIRS
    private fun isDataDir(name: String) = norm(name) in dataDirNames || name == "Android" || name == "Alcove" || name == "Overworld" || name == "OdinLauncher"

    private fun emulatorNames(): Set<String> {
        val arr = storage.readJson("emulators.json")?.optJSONArray("emulators") ?: return emptySet()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .flatMap { listOf(it.optString("id"), it.optString("name")) + it.optString("name").split('/', ' ').filter { w -> w.length > 3 } }
            .map { norm(it) }.filter { it.length > 2 }.toSet() +
            setOf("mgba", "pcsx2", "aethersx2", "nethersx2", "duckstation", "ppsspp", "citra", "yuzu", "ryujinx", "dolphinemu")
    }

    // ------------------------------------------------------------------ unified feed for the UI

    /**
     * {platforms:[…], items:[…], scanning}
     * item: {id, kind:"rom"|"app", platform, title, file?, path?, size?, added, region:[…],
     *        meta:{…}, media:{kind:url}, stats:{last,count,seconds,favorite,hidden,completed,favorited},
     *        tags:[…], emulator?, autoPlatform?}
     */
    /** Recompa's catalog (set by MainActivity): exact port -> game identification. */
    var recompa: RecompaCatalog? = null

    fun feed(apps: AppRepository): String {
        val meta = db.allMeta(); val media = db.allMedia(); val stats = db.allStats(); val tags = db.allTags(); val ov = db.allOverrides()
        val onDisk = HashMap<String, Set<String>>()
        fun diskSet(pid: String, type: String) = onDisk.getOrPut("$pid/$type") {
            File(storage.mediaDir, "$pid/$type").list()?.map { it.substringBeforeLast('.') }?.toSet() ?: emptySet()
        }
        // Gameplay clips: our own media folder, plus ES-DE's downloaded_media if the user has it (system folder by id or alias).
        val videoDirs = HashMap<String, Map<String, File>>()
        fun videosFor(pid: String): Map<String, File> = videoDirs.getOrPut(pid) {
            val p = platforms.firstOrNull { it.id == pid }
            val names = (listOf(pid) + (p?.aliases ?: emptySet())).distinct()
            val roots = listOf(File(storage.mediaDir, "$pid/videos")) +
                names.map { File("/storage/emulated/0/ES-DE/downloaded_media/$it/videos") }
            val out = HashMap<String, File>()
            for (d in roots) d.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("mp4", "webm", "mkv") }?.forEach { f ->
                out.putIfAbsent(f.nameWithoutExtension.lowercase(), f)
            }
            out
        }
        val items = JSONArray()
        val counts = HashMap<String, Int>()
        fun common(o: JSONObject, id: String, m: JSONObject) {
            meta[id]?.let { o.put("meta", it) }
            media[id]?.forEach { (k, p) -> fileUrl(p)?.let { u -> m.put(k, u) } }
            storage.findArt(id)?.let { if (!m.has("custom_boxart")) m.put("custom_boxart", storage.urlFor(it)) }
            o.put("media", m)
            stats[id]?.let { o.put("stats", it) }
            tags[id]?.let { o.put("tags", JSONArray(it)) }
            ov[id]?.let { x -> x.optString("emulator").takeIf { it.isNotEmpty() }?.let { o.put("emulator", it) }; x.optString("title").takeIf { it.isNotEmpty() }?.let { o.put("title", it) } }
        }
        for (g in games) {
            val m = JSONObject()
            for ((kind, type) in Scraper.LIBRETRO_TYPES) {
                val key = Scraper.fileKey(g.base)
                if (key in diskSet(g.platform, type)) m.put(kind, storage.urlFor(File(storage.mediaDir, "${g.platform}/$type/$key.png")))
            }
            if (!m.has("video")) videosFor(g.platform).let { v -> (v[g.base.lowercase()] ?: v[Scraper.fileKey(g.base).lowercase()])?.let { f -> m.put("video", storage.urlFor(f)) } }
            val o = JSONObject().put("id", g.id).put("kind", "rom").put("platform", g.platform).put("title", g.title)
                .put("file", g.file).put("path", g.path).put("size", g.size).put("added", g.added).put("region", JSONArray(g.tags))
            common(o, g.id, m)
            items.put(o)
            counts[g.platform] = (counts[g.platform] ?: 0) + 1
        }
        for ((e, pid) in apps.entriesWithPlatform()) {
            val o = JSONObject().put("id", e.pkg).put("kind", "app").put("platform", pid).put("title", e.label)
                .put("added", e.installed).put("icon", "_icon/${e.pkg}.png").put("isSystem", e.isSystem).put("autoPlatform", e.autoPlatform)
            recompa?.find(e.pkg)?.let { rp -> o.put("port", JSONObject().put("game", rp.game).put("platform", rp.platform).put("source", "recompa")) }
            common(o, e.pkg, JSONObject())
            items.put(o)
            counts[pid] = (counts[pid] ?: 0) + 1
        }
        val parr = JSONArray()
        platforms.forEach { p -> parr.put(JSONObject(p.json.toString()).put("count", counts[p.id] ?: 0).also { it.remove("packages"); it.remove("packagePatterns") }) }
        return JSONObject().put("platforms", parr).put("items", items).put("scanning", scanning).toString()
    }

    private fun fileUrl(rel: String): String? = File(storage.root, rel).takeIf { it.isFile }?.let { storage.urlFor(it) }

    companion object {
        val DATA_DIRS = setOf("saves", "save", "savestates", "states", "sstates", "memcards", "memorycards", "bios", "system",
            "cheats", "patches", "screenshots", "snaps", "covers", "cache", "logs", "config", "configs", "shaders", "textures",
            "gamesettings", "inputprofiles", "hostfs", "mods", "firmware", "keys", "nand", "sdmc", "dump", "shadercache",
            "thumbnails", "playlists", "media", "manuals", "videos", "backups", "temp", "tmp",
            // a port's own game data and assets (ACNH/romfs, Strikers/input-prompts…), never a game library
            "romfs", "exefs", "assets", "inputprompts", "resources", "fonts", "sounds", "audio", "sfx", "icons", "sprites", "locales").map { norm(it) }.toSet()
        /** Small text files that point at a game's disc images. */
        val SHEETS = setOf("cue", "gdi", "m3u", "ccd", "mds")
        private val GENERIC = Regex("(?i)\\b(games?|roms?|isos?|collection|library|set|files?)\\b")

        fun stripGeneric(s: String) = s.replace(GENERIC, " ")
        fun norm(s: String) = s.lowercase(Locale.ROOT).replace("&", "and").replace(Regex("[^a-z0-9]"), "")
        fun extOf(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

        /** "Foo (USA).nkit.iso" -> "Foo (USA)" */
        fun baseName(file: String): String {
            var b = file.substringBeforeLast('.')
            if (b.endsWith(".nkit", true)) b = b.dropLast(5)
            return b
        }

        /** "Legend of Zelda, The - Twilight Princess (USA) [!]" -> ("The Legend of Zelda - Twilight Princess", [USA, !]) */
        /** Community decompilation builds, named after their repos (pret etc.) -> the game they are. */
        private val DECOMPS = mapOf(
            "pokeemerald" to "Pokemon - Emerald Version", "pokeruby" to "Pokemon - Ruby Version", "pokesapphire" to "Pokemon - Sapphire Version",
            "pokefirered" to "Pokemon - FireRed Version", "pokeleafgreen" to "Pokemon - LeafGreen Version", "pokered" to "Pokemon - Red Version",
            "pokeblue" to "Pokemon - Blue Version", "pokeyellow" to "Pokemon - Yellow Version - Special Pikachu Edition", "pokegold" to "Pokemon - Gold Version",
            "pokesilver" to "Pokemon - Silver Version", "pokecrystal" to "Pokemon - Crystal Version", "pokepinball" to "Pokemon Pinball",
            "pokeplatinum" to "Pokemon - Platinum Version", "pokediamond" to "Pokemon - Diamond Version", "pokepearl" to "Pokemon - Pearl Version",
            "pokeheartgold" to "Pokemon - HeartGold Version", "pokesoulsilver" to "Pokemon - SoulSilver Version", "pmd" to "Pokemon Mystery Dungeon - Red Rescue Team",
            "sm64" to "Super Mario 64", "zeldaoot" to "Legend of Zelda, The - Ocarina of Time", "oot" to "Legend of Zelda, The - Ocarina of Time",
            "mm" to "Legend of Zelda, The - Majora's Mask", "tmc" to "Legend of Zelda, The - The Minish Cap", "sa2" to "Sonic Advance 2", "sa3" to "Sonic Advance 3",
        )

        fun parseTitle(base: String): Pair<String, List<String>> {
            val tags = Regex("[(\\[]([^)\\]]*)[)\\]]").findAll(base).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
            var t = base.replace(Regex("[(\\[][^)\\]]*[)\\]]"), " ").replace('_', ' ')
            t = t.replace(Regex("\\s+"), " ").trim().trimEnd('-', ' ')
            Regex("^(.*?), (The|A|An)(\\s+-\\s+.*|:.*)?$").matchEntire(t)?.let { m -> t = "${m.groupValues[2]} ${m.groupValues[1]}${m.groupValues[3]}" }
            DECOMPS[t.lowercase().replace(Regex("[^a-z0-9]"), "")]?.let { real -> return real to (tags + "Decomp") }
            return (t.ifEmpty { base }) to tags
        }

        fun sha1(s: String): String = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optString(it, null) }
}
