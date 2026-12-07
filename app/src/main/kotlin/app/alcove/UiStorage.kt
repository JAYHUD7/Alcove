package app.alcove

import android.net.Uri

import android.content.Context
import android.os.Environment
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Owns the editable frontend folder.
 *
 *   /sdcard/Alcove/                 (needs "All files access"; falls back to app-private storage)
 *     index.html style.css app.js       the UI. Edit freely, START reloads.
 *     settings.json                     user settings (owned by the UI)
 *     platforms.json emulators.json     platform + emulator databases (editable)
 *     art/      custom art per item id  (<id>.jpg|png|webp)
 *     media/    scraped art             (media/<platform>/<Named_Boxarts|Named_Snaps|Named_Titles>/<rom>.png)
 *     wallpapers/                        custom backgrounds
 *     data/     library cache, history
 *
 * Stock files are upgraded automatically on app update **only if you haven't edited them**.
 */
class UiStorage(private val ctx: Context) {

    companion object {
        const val ASSET_DIR = "ui"
        /** Bundled files. settings.json is created once and never overwritten. */
        const val SETTINGS = "settings.json"
        const val ART_DIR = "art"
        const val MEDIA_DIR = "media"
        const val DATA_DIR = "data"
        val IMAGE_EXTS = listOf("jpg", "jpeg", "png", "webp", "gif")
    }

    private val prefs = ctx.getSharedPreferences("stock", Context.MODE_PRIVATE)

    /** Every bundled UI file (logos, sounds, fonts included). settings.json is created once and never overwritten. */
    val stockFiles: List<String> by lazy {
        fun walk(dir: String): List<String> = (ctx.assets.list(dir) ?: emptyArray()).flatMap { n ->
            val p = "$dir/$n"; val kids = ctx.assets.list(p)
            if (kids != null && kids.isNotEmpty()) walk(p) else listOf(p.removePrefix("$ASSET_DIR/"))
        }
        walk(ASSET_DIR).filter { it != SETTINGS }
    }

    val publicRoot: File get() = File(Environment.getExternalStorageDirectory(), "Alcove")
    private val fallbackRoot: File
        get() = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "Alcove")

    /** Earlier names of the folder (/sdcard/Alcove, before that /sdcard/OdinLauncher): move it over once, keeping everything in it. */
    private fun migrateFolder() {
        if (!hasAllFilesAccess() || publicRoot.exists()) return
        for (name in listOf("Overworld", "OdinLauncher")) {
            val old = File(Environment.getExternalStorageDirectory(), name)
            if (old.isDirectory && runCatching { old.renameTo(publicRoot) }.getOrDefault(false)) return
        }
    }

    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    val root: File get() = if (hasAllFilesAccess()) publicRoot else fallbackRoot
    val artDir: File get() = File(root, ART_DIR)
    val mediaDir: File get() = File(root, MEDIA_DIR)
    val dataDir: File get() = File(root, DATA_DIR)

    @Synchronized
    fun ensureFiles() {
        migrateFolder()
        val dir = root
        listOf(dir, artDir, mediaDir, dataDir, File(dir, "wallpapers")).forEach { it.mkdirs() }
        for (name in stockFiles) syncStock(name, force = false)
        val settings = File(dir, SETTINGS)
        if (!settings.exists()) copyAsset(SETTINGS, settings)
        File(dir, "theme.json").takeIf { it.exists() }?.let { old ->
            // v1 leftover: keep it around but out of the way
            old.renameTo(File(dataDir, "theme.v1.json"))
        }
        val readme = File(dir, "README.txt")
        if (!readme.exists()) runCatching {
            readme.writeText(
                "Alcove frontend folder.\n\n" +
                "index.html / style.css / app.js  - the UI. Edit and press START (hold START to force-reload).\n" +
                "platforms.json / emulators.json  - systems, file types and emulator launch templates.\n" +
                "settings.json                    - your settings (also editable in the UI).\n" +
                "art/<id>.png                     - custom art.  media/  - downloaded box art & screenshots.\n" +
                "Delete a stock file to restore it. Edited stock files are never overwritten by updates.\n"
            )
        }
        val soundsReadme = File(dir, "sounds/README.txt")
        if (!soundsReadme.exists()) runCatching {
            soundsReadme.parentFile?.mkdirs()
            soundsReadme.writeText(
                "Your own sounds.\n\n" +
                "Make a folder here (for example sounds/mine/) and put audio files in it, named after the sound they replace:\n\n" +
                "  move     each step through games and menus (keep it very short)\n" +
                "  select   pressing A\n" +
                "  back     pressing B\n" +
                "  tab      switching tabs\n" +
                "  open     a menu or panel opening\n" +
                "  toggle   flipping a setting\n" +
                "  heavy    holding for Options\n" +
                "  error    something went wrong\n" +
                "  launch   starting a game (about 1.2 s plays before the game appears)\n" +
                "  return   coming back from a game\n\n" +
                "Any of .wav .mp3 .ogg .m4a .flac work, e.g. sounds/mine/select.mp3.\n" +
                "Your folder then shows up in Settings > Look & feel > Sound style. Anything you leave out uses the Soft sound.\n" +
                "tactile/ soft/ retro/ are the built-in styles and are restored on updates, so make your own folder instead of editing them.\n"
            )
        }
    }

    /** Restore every stock file (your settings, art and library are kept). */
    @Synchronized
    fun resetToDefaults() {
        root.mkdirs()
        for (name in stockFiles) syncStock(name, force = true)
    }

    private fun syncStock(name: String, force: Boolean) {
        val bytes = runCatching { ctx.assets.open("$ASSET_DIR/$name").use { it.readBytes() } }.getOrNull() ?: return
        val newHash = sha(bytes)
        val target = File(root, name)
        val key = "${root.path}/$name"
        val recorded = prefs.getString(key, null)
        val write = when {
            force || !target.exists() -> true
            else -> {
                val cur = runCatching { sha(target.readBytes()) }.getOrNull()
                when (cur) {
                    newHash -> { prefs.edit().putString(key, newHash).apply(); false }
                    recorded -> true          // unedited copy of an older stock version: upgrade it
                    else -> false             // edited by the user: leave it alone
                }
            }
        }
        if (write) {
            atomicWrite(target, bytes)
            prefs.edit().putString(key, newHash).apply()
        }
    }

    private fun copyAsset(name: String, target: File) {
        runCatching { ctx.assets.open("$ASSET_DIR/$name").use { atomicWrite(target, it.readBytes()) } }
    }

    fun atomicWrite(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
    }

    fun readJson(name: String): JSONObject? = runCatching { JSONObject(File(root, name).readText()) }.getOrNull()

    /** Resolve a relative path inside the root, refusing anything that escapes it. */
    fun resolve(relative: String): File? {
        val clean = relative.trimStart('/').substringBefore('?').substringBefore('#')
        if (clean.isEmpty()) return null
        val base = root.canonicalFile
        val f = File(base, clean).canonicalFile
        return if (f.path == base.path || f.path.startsWith(base.path + File.separator)) f else null
    }

    /** Custom art for any item id (package name or game id). */
    fun findArt(id: String): File? {
        val safe = safeName(id)
        return IMAGE_EXTS.asSequence().map { File(artDir, "$safe.$it") }.firstOrNull { it.isFile }
    }

    fun deleteArt(id: String) {
        val safe = safeName(id)
        IMAGE_EXTS.forEach { File(artDir, "$safe.$it").delete() }
    }

    /** URL (relative to the virtual host) for a file inside the root, percent-encoded per segment. */
    fun urlFor(f: File): String {
        val inside = f.absolutePath.startsWith(root.absolutePath + "/")
        val rel = if (inside) f.absolutePath.removePrefix(root.absolutePath).trimStart('/') else "_ext" + f.absolutePath
        return rel.split('/').joinToString("/") { android.net.Uri.encode(it) } + "?v=" + f.lastModified()
    }

    /** Media outside our folder (other frontends' downloaded media) — read-only, media files only, known roots only. */
    fun resolveExternal(path: String): File? {
        val f = runCatching { File(Uri.decode(path)).canonicalFile }.getOrNull() ?: return null
        val okRoot = EXTERNAL_MEDIA_ROOTS.any { r -> f.path.startsWith(r) }
        val okExt = f.extension.lowercase() in setOf("mp4", "webm", "mkv", "png", "jpg", "jpeg", "webp")
        return if (okRoot && okExt && f.isFile) f else null
    }

    private fun sha(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}

fun safeName(s: String): String = s.replace(Regex("[^A-Za-z0-9._-]"), "_")

/** Other frontends' media folders we may read from (gameplay clips, screenshots). */
val EXTERNAL_MEDIA_ROOTS = listOf("/storage/emulated/0/ES-DE/", "/storage/emulated/0/Android/media/", "/storage/emulated/0/ROMs/", "/storage/emulated/0/Roms/")
