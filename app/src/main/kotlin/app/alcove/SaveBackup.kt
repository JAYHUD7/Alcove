package app.alcove

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Your game progress, in one file: the save folders of the emulators you use, the save files kept next to your
 * games, and Alcove's own settings and backup, zipped into <root>/Backups/Saves <date>.zip. The newest few are kept.
 *
 * Entries are stored by their full path ("storage/emulated/0/RetroArch/saves/…"), so a restore puts every file back
 * exactly where it came from. Folders inside Android › data can't be read by any app since Android 11; emulators
 * that keep their saves there have their own export.
 */
class SaveBackup(private val storage: UiStorage, private val library: Library) {

    companion object {
        const val KEEP = 5
        /** Save folders, relative to the root of each storage volume. (name, saves, save states) */
        val SOURCES = listOf(
            Triple("RetroArch", listOf("RetroArch/saves"), listOf("RetroArch/states")),
            Triple("PPSSPP", listOf("PSP/SAVEDATA"), listOf("PSP/PPSSPP_STATE")),
            Triple("DuckStation", listOf("duckstation/memcards"), listOf("duckstation/savestates")),
            Triple("PS2", listOf("ARMSX2/memcards", "NetherSX2/memcards", "AetherSX2/memcards", "PCSX2/memcards"), listOf("ARMSX2/sstates", "NetherSX2/sstates", "AetherSX2/sstates")),
            Triple("Dolphin", listOf("dolphin-emu/GC", "dolphin-emu/Wii/title", "mmjr2-vbi/GC"), listOf("dolphin-emu/StateSaves")),
            Triple("DraStic", listOf("DraStic/backup"), listOf("DraStic/savestates")),
            Triple("melonDS", listOf("melonDS/saves"), listOf("melonDS/states")),
            Triple("3DS", listOf("citra-emu/sdmc", "azahar-emu/sdmc", "lime3ds-emu/sdmc", "citra-emu/nand", "azahar-emu/nand"), listOf("citra-emu/states", "azahar-emu/states")),
            Triple("Vita3K", listOf("Vita3K/ux0/user"), emptyList()),
            Triple("Flycast", listOf("Flycast/data"), emptyList()),
            Triple("ScummVM", listOf("ScummVM/Saves"), emptyList()),
            Triple("Mupen64Plus", listOf("mupen64plus/GameData"), emptyList()),
        )
        /** Save files that emulators keep next to the game. */
        val NEXT_TO_GAME = setOf("sav", "srm", "mcr", "mcd", "eep", "fla", "sra", "dsv", "gci", "mpk", "rtc", "nv", "dss", "mcs", "ps2", "vmp")
        private const val MAX_FILE = 256L * 1024 * 1024   // a single file over this isn't a save
    }

    val dir: File get() = File(storage.root, "Backups")
    @Volatile var busy = false; private set

    private fun volumes(): List<File> = library.volumes().map { File(it.first) }.filter { it.isDirectory }
        .ifEmpty { listOf(File("/storage/emulated/0")) }

    data class Found(val name: String, val files: List<File>)

    /** Everything a backup would contain, grouped by where it comes from. */
    fun collect(states: Boolean): List<Found> {
        val out = ArrayList<Found>()
        val seen = HashSet<String>()
        fun walk(f: File, into: MutableList<File>, depth: Int = 0) {
            if (depth > 12) return
            val kids = f.listFiles() ?: return
            for (k in kids) {
                if (k.name.startsWith(".")) continue
                if (k.isDirectory) walk(k, into, depth + 1)
                else if (k.isFile && k.length() <= MAX_FILE && seen.add(k.absolutePath)) into += k
            }
        }
        for ((name, saves, st) in SOURCES) {
            val files = ArrayList<File>()
            for (v in volumes()) for (rel in saves + (if (states) st else emptyList())) File(v, rel).takeIf { it.isDirectory }?.let { walk(it, files) }
            // Flycast/data also holds BIOS files: only its memory cards
            val keep = if (name == "Flycast") files.filter { it.name.startsWith("vmu_save", true) } else files
            if (keep.isNotEmpty()) out += Found(name, keep)
        }
        // next to your games
        val beside = ArrayList<File>()
        fun near(f: File, depth: Int) {
            if (depth > 6) return
            for (k in f.listFiles() ?: return) {
                if (k.name.startsWith(".")) continue
                if (k.isDirectory) near(k, depth + 1)
                else if (k.extension.lowercase() in NEXT_TO_GAME && k.length() <= MAX_FILE && seen.add(k.absolutePath)) beside += k
            }
        }
        library.romFolders().forEach { p -> File(p).takeIf { it.isDirectory }?.let { near(it, 0) } }
        if (beside.isNotEmpty()) out += Found("Next to your games", beside)
        // Alcove's own settings and library backup
        val own = listOf(File(storage.root, UiStorage.SETTINGS), File(storage.dataDir, "backup.json")).filter { it.isFile }
        if (own.isNotEmpty()) out += Found("Alcove", own)
        return out
    }

    /** [{name, files, bytes}] for the Backup screen. */
    fun sources(states: Boolean): JSONArray = JSONArray().apply {
        collect(states).forEach { f -> put(JSONObject().put("name", f.name).put("files", f.files.size).put("bytes", f.files.sumOf { it.length() })) }
    }

    /** Zip everything. progress(done, total). Returns {ok, name, files, bytes} or {ok:false, error}. */
    fun backup(states: Boolean, progress: (Int, Int) -> Unit): JSONObject {
        if (busy) return JSONObject().put("ok", false).put("error", "A backup is already running")
        busy = true
        try {
            val all = collect(states).flatMap { it.files }
            if (all.none { !it.absolutePath.startsWith(storage.root.absolutePath) })
                return JSONObject().put("ok", false).put("error", "No saves found")
            dir.mkdirs()
            val name = "Saves " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date()) + ".zip"
            val tmp = File(dir, ".$name.tmp"); val target = File(dir, name)
            var bytes = 0L; var n = 0
            ZipOutputStream(tmp.outputStream().buffered()).use { z ->
                z.setComment("Alcove save backup")
                all.forEachIndexed { i, f ->
                    runCatching {
                        val e = ZipEntry(f.absolutePath.trimStart('/')).apply { time = f.lastModified() }
                        z.putNextEntry(e); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
                        bytes += f.length(); n++
                    }
                    if (i % 20 == 0 || i == all.size - 1) progress(i + 1, all.size)
                }
            }
            if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
            prune()
            return JSONObject().put("ok", true).put("name", name).put("files", n).put("bytes", bytes)
        } catch (t: Throwable) {
            return JSONObject().put("ok", false).put("error", t.message ?: "Backup failed")
        } finally { busy = false }
    }

    private fun prune() {
        list().drop(KEEP).forEach { it.delete() }
        dir.listFiles()?.filter { it.name.startsWith(".") && it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    /** Backups, newest first. */
    fun list(): List<File> = (dir.listFiles() ?: emptyArray()).filter { it.isFile && it.name.startsWith("Saves ") && it.name.endsWith(".zip") }
        .sortedByDescending { it.lastModified() }

    fun listJson(): JSONArray = JSONArray().apply {
        list().forEach { f ->
            val count = runCatching { ZipFile(f).use { it.size() } }.getOrDefault(0)
            put(JSONObject().put("name", f.name).put("bytes", f.length()).put("date", f.lastModified()).put("files", count))
        }
    }

    fun lastBackupAt(): Long = list().firstOrNull()?.lastModified() ?: 0L

    /**
     * Put a backup's files back. replace = false: only files that are missing now (safe: nothing is overwritten).
     * replace = true: every file goes back as it was in the backup; the files it replaces are zipped first
     * (Backups/Before restore <date>.zip), so a restore can itself be undone.
     */
    fun restore(name: String, replace: Boolean, progress: (Int, Int) -> Unit): JSONObject {
        val f = File(dir, name).takeIf { it.isFile && it.parentFile?.canonicalPath == dir.canonicalPath }
            ?: return JSONObject().put("ok", false).put("error", "Backup not found")
        if (busy) return JSONObject().put("ok", false).put("error", "A backup is already running")
        busy = true
        try {
            val roots = volumes().map { it.canonicalPath }
            ZipFile(f).use { z ->
                val entries = z.entries().toList().filter { !it.isDirectory }
                fun target(e: ZipEntry): File? {
                    val t = runCatching { File("/" + e.name).canonicalFile }.getOrNull() ?: return null
                    return t.takeIf { p -> roots.any { p.path.startsWith("$it/") } && !p.path.startsWith(dir.canonicalPath) }   // only back onto storage, never into Backups
                }
                val todo = entries.mapNotNull { e -> target(e)?.let { e to it } }
                    .filter { (e, t) -> !t.exists() || (replace && t.length() != e.size) }
                if (replace) {
                    val keep = todo.map { it.second }.filter { it.isFile }
                    if (keep.isNotEmpty()) {
                        dir.mkdirs()
                        val safety = File(dir, "Before restore " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date()) + ".zip")
                        ZipOutputStream(safety.outputStream().buffered()).use { out ->
                            keep.forEach { k -> runCatching { out.putNextEntry(ZipEntry(k.absolutePath.trimStart('/')).apply { time = k.lastModified() }); k.inputStream().use { it.copyTo(out) }; out.closeEntry() } }
                        }
                    }
                }
                var done = 0
                todo.forEachIndexed { i, (e, t) ->
                    runCatching {
                        t.parentFile?.mkdirs()
                        val tmp = File(t.parentFile, ".${t.name}.restore")
                        z.getInputStream(e).use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
                        if (!tmp.renameTo(t)) { t.delete(); tmp.renameTo(t) }
                        if (e.time > 0) t.setLastModified(e.time)
                        done++
                    }
                    if (i % 20 == 0 || i == todo.size - 1) progress(i + 1, todo.size)
                }
                return JSONObject().put("ok", true).put("files", done).put("skipped", entries.size - todo.size)
            }
        } catch (t: Throwable) {
            return JSONObject().put("ok", false).put("error", t.message ?: "Restore failed")
        } finally { busy = false }
    }

    fun delete(name: String): Boolean = File(dir, name).takeIf { it.isFile && it.parentFile?.canonicalPath == dir.canonicalPath }?.delete() ?: false
}
