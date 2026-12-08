package app.alcove

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/**
 * window.OdinBridge — the native API for the UI in /sdcard/Alcove.
 * Methods run on WebView's JavaBridge thread. Objects are passed as JSON strings.
 * Long jobs report back through window.odinOn*() hooks:
 *   odinOnScanProgress(found, folder)   odinOnLibraryChanged(count)   odinOnFoldersChanged(json)
 *   odinOnScrapeProgress(done, total, found, title)   odinOnScrapeDone(found)
 *   odinOnArtPicked(id, kind, url|null)   odinOnRA(json)   odinOnResume(playedSomething)
 *   odinOnHome()   odinOnAppsChanged()   odinInput(button, repeat)
 */
class OdinBridge(private val a: MainActivity) {

    private val db get() = a.db
    private val library get() = a.library
    private val apps get() = a.apps
    private val storage get() = a.storage

    // ================================================================ library

    /** {platforms:[…], items:[…], scanning} — every ROM and every app, with meta, media, stats, tags, overrides. */
    @JavascriptInterface fun getLibrary(): String = library.feed(apps)

    /** Rescan configured folders. Progress → odinOnScanProgress; done → odinOnLibraryChanged */
    @JavascriptInterface fun scanLibrary() = a.startScan(discover = false)

    /** One-click Smart Scan: find ROM folders on every storage volume, add them, then scan. */
    @JavascriptInterface fun smartScan() = a.startScan(discover = true)

    @JavascriptInterface fun isScanning(): Boolean = library.scanning

    /** Which system a game file is, read from its contents (debugging the Sniffer): platform id or "". */
    @JavascriptInterface fun identify(path: String): String = if (!debuggable) "" else library.identify(java.io.File(path)) ?: ""
    private val debuggable get() = (a.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    @JavascriptInterface fun suggestFolders(): String = library.suggestFolders().toString()
    @JavascriptInterface fun listDir(path: String): String = library.listDir(path).toString()

    /** Sound styles on disk: every folder in <root>/sounds with the audio files inside it, so you can add your own. */
    @JavascriptInterface fun listSounds(): String {
        val o = JSONObject()
        val audio = setOf("wav", "mp3", "ogg", "m4a", "aac", "flac", "opus")
        (java.io.File(storage.root, "sounds").listFiles() ?: emptyArray())
            .filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
            .forEach { d -> o.put(d.name, JSONArray((d.listFiles() ?: emptyArray()).filter { it.isFile && it.extension.lowercase() in audio }.map { it.name }.sorted())) }
        return o.toString()
    }
    @JavascriptInterface fun getVolumes(): String = JSONArray().apply {
        library.volumes().forEach { (p, l) -> put(JSONObject().put("path", p).put("label", l)) }
    }.toString()

    // ================================================================ launching

    /** Launch any item. ref = emulator ref for ROMs ("" = automatic). Returns "" or an error message. */
    @JavascriptInterface
    fun launch(id: String, ref: String): String {
        val g = library.game(id)
        if (g == null) {
            val ok = a.runOnUiThreadBlocking { apps.launch(id) }
            if (ok) a.sessions.launched(id)
            return if (ok) "" else "Couldn't open this app"
        }
        val r = ref.ifEmpty { a.launcher.resolve(g) } ?: return "NO_EMULATOR"
        val err = a.runOnUiThreadBlocking { a.launcher.launch(g, r) }
        if (err == null) a.sessions.launched(id)
        return err ?: ""
    }

    /** Emulator ref that "" would use for this ROM, or null. */
    @JavascriptInterface fun resolveEmulator(id: String): String? = library.game(id)?.let { a.launcher.resolve(it) }

    /** [{id,name,installed,packages}] for every emulator profile. */
    @JavascriptInterface fun getEmulators(): String = a.launcher.statusJson()

    // ================================================================ per-item data

    @JavascriptInterface fun setFlag(id: String, flag: String, on: Boolean) { db.setFlag(id, flag, on); a.backupSoon() }
    @JavascriptInterface fun setTags(id: String, json: String) { db.setTags(id, runCatching { JSONArray(json).strings() }.getOrDefault(emptyList())); a.backupSoon() }
    @JavascriptInterface fun clearHistory(id: String) { db.clearHistory(id); a.backupSoon() }

    /** field: emulator | platform (move an app to another shelf) | title. Empty value clears it. */
    @JavascriptInterface fun setOverride(id: String, field: String, value: String) {
        db.setOverride(id, field, value)
        if (field == "platform") apps.invalidate()
        a.backupSoon()
    }

    // ================================================================ backup

    /** {saved: ms (0 = none yet), path} */
    @JavascriptInterface fun getBackup(): String =
        JSONObject().put("saved", a.backup.savedAt()).put("path", "Alcove › data › backup.json").toString()
    /** Save now; returns the new {saved,…}. */
    @JavascriptInterface fun backupNow(): String { a.backup.save(); return getBackup() }
    /** Merge the backup into what you have; returns how many games and apps it brought back. */
    @JavascriptInterface fun restoreBackup(): Int = a.backup.restore()

    // ================================================================ save backups (emulator saves → Alcove/Backups/*.zip)

    /** {busy, last, sources:[{name,files,bytes}], backups:[{name,bytes,date,files}]}. Walks the save folders: takes a moment. */
    @JavascriptInterface fun getSaveBackups(states: Boolean): String = JSONObject().put("busy", a.saves.busy).put("last", a.saves.lastBackupAt())
        .put("sources", a.saves.sources(states)).put("backups", a.saves.listJson()).toString()
    /** Starts a backup. Progress → odinOnSaveProgress(done,total); done → odinOnSaveBackup(json, auto=false). */
    @JavascriptInterface fun backupSaves(states: Boolean) {
        Thread {
            val r = a.saves.backup(states) { d, t -> a.js("window.odinOnSaveProgress && window.odinOnSaveProgress($d,$t)") }
            a.js("window.odinOnSaveBackup && window.odinOnSaveBackup(${JSONObject.quote(r.toString())}, false)")
        }.apply { name = "save-backup" }.start()
    }
    /** replace=false: only missing files. Done → odinOnSaveRestore(json). */
    @JavascriptInterface fun restoreSaves(name: String, replace: Boolean) {
        Thread {
            val r = a.saves.restore(name, replace) { d, t -> a.js("window.odinOnSaveProgress && window.odinOnSaveProgress($d,$t)") }
            a.js("window.odinOnSaveRestore && window.odinOnSaveRestore(${JSONObject.quote(r.toString())})")
        }.apply { this.name = "save-restore" }.start()
    }
    @JavascriptInterface fun deleteSaveBackup(name: String): Boolean = a.saves.delete(name)

    /** The session that just ended: {id, seconds}, or "" (read once). */
    @JavascriptInterface fun takeLastSession(): String {
        val l = a.sessions.last ?: return ""; a.sessions.last = null
        return JSONObject().put("id", l.first).put("seconds", l.second).toString()
    }

    /** Last 14 days of play time in seconds per day (oldest first). */
    @JavascriptInterface fun getActivity(): String = db.activity(14).toString()

    // ================================================================ scraping

    /** ids: JSON array or null for everything missing art. kinds: ["boxart","logo","snap","title","hero","grid","box3d"]. */
    @JavascriptInterface
    fun scrape(idsJson: String?, kindsJson: String, force: Boolean) {
        val ids = idsJson?.let { runCatching { JSONArray(it).strings().toSet() }.getOrNull() }
        val kinds = runCatching { JSONArray(kindsJson).strings().toSet() }.getOrDefault(setOf("boxart", "logo", "snap", "hero"))
        a.scraper.start(ids, kinds, force)
    }

    /** Re-scrape one item with a match the user picked from findMatches(). */
    @JavascriptInterface
    fun scrapeWithMatch(id: String, matchKey: String, kindsJson: String) {
        val kinds = runCatching { JSONArray(kindsJson).strings().toSet() }.getOrDefault(setOf("boxart", "logo", "snap", "hero"))
        if (matchKey.startsWith("libretro:")) db.clearMeta(id)
        a.scraper.start(setOf(id), kinds, force = true, match = matchKey)
    }

    /** Candidate matches for a wrong or missing match: [{source,key,name,year?}] */
    @JavascriptInterface
    fun findMatches(id: String, query: String): String {
        val out = JSONArray()
        val g = library.game(id)
        val title = query.ifBlank { g?.title ?: apps.entry(id)?.label ?: "" }
        if (g != null) a.scraper.libretroCandidates(if (query.isBlank()) g else g.copy(title = query))
            .forEach { out.put(JSONObject().put("source", "libretro").put("key", "libretro:$it").put("name", it)) }
        val sg = a.scraper.sgdbCandidates(title)
        for (i in 0 until sg.length()) out.put(sg.get(i))
        return out.toString()
    }

    @JavascriptInterface fun cancelScrape() = a.scraper.cancel()
    @JavascriptInterface fun isScraping(): Boolean = a.scraper.isRunning

    /** Image picker. kind: boxart | hero | logo | wallpaper. Result → odinOnArtPicked(id, kind, url|null) */
    @JavascriptInterface fun pickImage(id: String, kind: String) = a.runOnUiThread { a.pickImage(id, kind) }

    @JavascriptInterface
    fun clearImage(id: String, kind: String) {
        db.removeMedia(id, "custom_$kind")
        if (kind == "boxart") storage.deleteArt(id)
    }

    // ================================================================ accounts / secrets

    /** name: sgdbKey | ssDevId | ssDevPassword | ssUser | ssPassword | raUser | raKey. Stored app-private. */
    @JavascriptInterface fun setSecret(name: String, value: String) = a.secrets.set(name, value)
    @JavascriptInterface fun getSecretStatus(): String = a.secrets.status().toString()

    // ================================================================ widgets

    /** {battery,charging,plugged,batteryTemp,currentMa,cpuTemp,time,ampm,date,is24h,epoch,wifi,online,wifiLevel} */
    @JavascriptInterface fun getDeviceStatus(): String = a.device.status().toString()
    @JavascriptInterface fun getStorage(): String = a.device.storage().toString()

    // ================================================================ RetroAchievements + profile

    /** Profile summary from cache (or null when signed out); a refresh runs in the background → odinOnRA(json). */
    @JavascriptInterface
    fun getRetroAchievements(force: Boolean): String? {
        Thread { a.ra.summary(force)?.let { a.js("window.odinOnRA && window.odinOnRA($it)") } }.start()
        return a.ra.cachedSummary()
    }

    /** Checks the account with the server and keeps it → odinOnRASignIn(reqId, {ok, error?, user?}). */
    @JavascriptInterface
    fun raSignIn(reqId: String, user: String, key: String) {
        Thread { val r = a.ra.signIn(user, key); a.js("window.odinOnRASignIn && window.odinOnRASignIn(${JSONObject.quote(reqId)}, $r)") }.start()
    }
    @JavascriptInterface fun raSignOut() = a.ra.signOut()
    /** A RetroAchievements Web API key on the clipboard (32 letters and digits), else "". Only that shape is ever passed on. */
    @JavascriptInterface
    fun clipboardKey(): String {
        val task = java.util.concurrent.FutureTask {
            val cm = a.getSystemService(android.content.ClipboardManager::class.java)
            cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(a)?.toString()?.trim() ?: ""
        }
        a.runOnUiThread(task)
        val t = runCatching { task.get(1, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault("")
        return if (Regex("[A-Za-z0-9]{32}").matches(t)) t else ""
    }
    /** Forget every match and game list, then match again → odinOnRAState. */
    @JavascriptInterface fun raRematch() { Thread { a.ra.rematch(); a.ra.sync(true)?.let { a.js("window.odinOnRAState && window.odinOnRAState($it)") } }.start() }

    /** {signedIn, user, matches: {itemId: raGameId (0 = none)}, progress: {raGameId: {n, hc, max, award…}}} from cache.
     *  Matching new games and fetching progress runs in the background → odinOnRAState(json) if anything changed. */
    @JavascriptInterface
    fun getRAState(sync: Boolean, force: Boolean): String {
        if (sync) Thread { a.ra.sync(force)?.let { a.js("window.odinOnRAState && window.odinOnRAState($it)") } }.start()
        return a.ra.cachedState()
    }

    /** One game's achievements with your unlocks → odinOnRAGame(reqId, json|null). Cached copy is returned at once. */
    @JavascriptInterface
    fun getRAGame(reqId: String, gameId: Int, force: Boolean): String? {
        Thread { val r = a.ra.game(gameId, force); a.js("window.odinOnRAGame && window.odinOnRAGame(${JSONObject.quote(reqId)}, ${r ?: "null"})") }.start()
        return if (force) null else runCatching { java.io.File(a.cacheDir, "ra/game-$gameId.json").takeIf { it.isFile }?.readText() }.getOrNull()
    }

    /** Play history for the profile: per-day seconds (last 182 days), session count, longest session, first session, per-game seconds this month. */
    @JavascriptInterface fun getPlayStats(): String = db.playStats(182).toString()

    // ================================================================ updates (GitHub Releases)

    /** Looks for a newer release → odinOnUpdate({state:'info', current, latest, newer, notes, apk…}). */
    @JavascriptInterface
    fun checkUpdate(force: Boolean) { Thread { val r = a.updater.check(force).put("state", "info"); a.js("window.odinOnUpdate && window.odinOnUpdate($r)") }.start() }
    /** Update: download + verify with progress, ask Android once if needed, then it installs during your next game
     *  → odinOnUpdate({state: downloading|verifying|approve|armed|permission|cancelled|error}). */
    @JavascriptInterface fun installUpdate() = a.updater.arm()
    /** Done on the Ready screen: install the armed update now; Alcove reopens itself as the new version. */
    @JavascriptInterface fun installNow() = a.updater.installNow()
    /** A one-time message about an update that couldn't install during a game, or null. */
    @JavascriptInterface fun updateNote(): String? = a.updater.takeNote()
    /** Download + verify in the background so Update now is quick → odinOnUpdate({state:'ready'}). */
    @JavascriptInterface fun prepareUpdate() = a.updater.prepare()

    // ================================================================ files, settings, system

    @JavascriptInterface fun getSettings(): String = readTextFile(UiStorage.SETTINGS) ?: "{}"

    @JavascriptInterface
    fun saveSettings(json: String): Boolean {
        val pretty = runCatching { JSONObject(json).toString(2) }.getOrElse { return false }
        return writeTextFile(UiStorage.SETTINGS, pretty)
    }

    @JavascriptInterface
    fun readTextFile(name: String): String? {
        val f = storage.resolve(name) ?: return null
        return if (f.isFile) runCatching { f.readText() }.getOrNull() else null
    }

    @JavascriptInterface
    fun writeTextFile(name: String, content: String): Boolean {
        val f = storage.resolve(name) ?: return false
        a.suppressWatcher()
        return runCatching { storage.atomicWrite(f, content.toByteArray()); true }.getOrDefault(false)
    }

    @JavascriptInterface fun reloadUI() = a.runOnUiThread { a.reloadUi(showToast = true) }

    @JavascriptInterface
    fun resetUIFiles() = a.runOnUiThread { storage.resetToDefaults(); a.reloadUi(showToast = false); toast("Stock UI files restored") }

    @JavascriptInterface
    fun getInfo(): String = JSONObject()
        .put("root", storage.root.absolutePath)
        .put("allFilesAccess", storage.hasAllFilesAccess())
        .put("version", runCatching { a.packageManager.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: "?")
        .put("isDefaultHome", a.isDefaultHome())
        .put("refreshRate", a.refreshRate())
        .put("debug", debuggable)
        .put("freshInstall", a.isFreshInstall())
        .put("updatedFrom", a.updater.updatedFrom ?: JSONObject.NULL)
        .toString()

    /** Setup finished: a fresh install doesn't run it again. */
    @JavascriptInterface fun setupDone() = a.markSetupDone()

    @JavascriptInterface fun requestStorageAccess() = a.runOnUiThread { a.requestAllFilesAccess(force = true) }
    /** Android's own uninstall confirmation for an app. */
    @JavascriptInterface fun uninstall(pkg: String) = startSafely(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    @JavascriptInterface fun openAppInfo(pkg: String) = startSafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    @JavascriptInterface fun openAndroidSettings() = startSafely(Intent(Settings.ACTION_SETTINGS))
    @JavascriptInterface fun openHomeSettings() = startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
    @JavascriptInterface fun openWifiSettings() = startSafely(Intent(Settings.ACTION_WIFI_SETTINGS))
    @JavascriptInterface fun openUrl(url: String) = startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    @JavascriptInterface
    fun openStore(pkg: String) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
        if (runCatching { a.startActivity(market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            startSafely(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
    }

    /** System text dialog (keyboard + paste). Result → odinOnText(reqId, value|null). */
    @JavascriptInterface fun setLowPower(on: Boolean) = a.runOnUiThread { a.setLowPower(on) }
    /** Hold one refresh rate through a long animation (first-run setup): a mode switch mid-animation can flicker. */
    @JavascriptInterface fun holdRefresh(on: Boolean) = a.runOnUiThread { a.holdRefresh(on) }
    /** Refresh rate animations run at (0 until the first input has shown it). */
    @JavascriptInterface fun animHz(): Int = a.animHz.toInt()
    @JavascriptInterface fun keyboard(show: Boolean) = a.runOnUiThread { a.keyboard(show) }
    @JavascriptInterface fun promptText(reqId: String, title: String, value: String, secret: Boolean) =
        a.runOnUiThread { a.promptText(reqId, title, value, secret) }

    /** Haptic feedback: "tick" | "click" | "heavy" */
    @JavascriptInterface fun haptic(kind: String) = a.haptic(kind)

    // ------------------------------------------------------------------ setup helpers (drivers, BIOS)

    /** Downloads a file (e.g. a GPU driver package) to Download/Alcove. Calls odinOnDownload(id, path|null, error). */
    @JavascriptInterface fun download(reqId: String, url: String, fileName: String) {
        Thread {
            val safe = fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120)
            val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "Alcove")
            val out = java.io.File(dir, safe)
            val ok = runCatching {
                require(url.startsWith("https://")) { "Only https downloads" }
                dir.mkdirs()
                val bytes = Net.bytes(url) ?: error("Download failed")
                val tmp = java.io.File(dir, "$safe.part"); tmp.writeBytes(bytes); if (out.exists()) out.delete(); tmp.renameTo(out)
            }
            val q = JSONObject.quote(reqId)
            a.js(if (ok.isSuccess) "window.odinOnDownload && window.odinOnDownload($q, ${JSONObject.quote(out.absolutePath)}, null)"
                 else "window.odinOnDownload && window.odinOnDownload($q, null, ${JSONObject.quote(ok.exceptionOrNull()?.message ?: "Download failed")})")
        }.start()
    }

    /**
     * Looks for BIOS files in the usual places (Alcove's bios folder, RetroArch/system, BIOS folders,
     * emulator folders, Download and your ROM folders). spec: [{key, names:[...], pattern?, minSize?}].
     * Calls odinOnBios(id, {key: path|null}). Read-only; never copies or downloads anything.
     */
    @JavascriptInterface fun findBios(reqId: String, specJson: String) {
        Thread {
            val root = "/storage/emulated/0"
            val dirs = LinkedHashSet<java.io.File>()
            listOf("Alcove/bios", "OdinLauncher/bios", "RetroArch/system", "RetroArch/bios", "BIOS", "Bios", "bios", "Download", "Flycast/data", "duckstation/bios",
                "ARMSX2/bios", "NetherSX2/bios", "AetherSX2/bios", "melonDS", "Emulation/bios", "ROMs/bios", "Roms/bios")
                .forEach { dirs += java.io.File(root, it) }
            a.storage.readJson("settings.json")?.optJSONArray("romFolders")?.let { arr ->
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotEmpty() }?.let { f ->
                    val d = java.io.File(f); dirs += d; dirs += java.io.File(d, "bios"); dirs += java.io.File(d, "BIOS"); d.parentFile?.let { p -> dirs += java.io.File(p, "bios"); dirs += java.io.File(p, "BIOS") }
                }
            }
            val files = ArrayList<java.io.File>()
            fun walk(d: java.io.File, depth: Int) {
                if (files.size > 6000) return
                d.listFiles()?.forEach { f -> if (f.isFile) files += f else if (depth > 0 && !f.name.startsWith(".")) walk(f, depth - 1) }
            }
            dirs.filter { it.isDirectory }.forEach { walk(it, 1) }
            val out = JSONObject()
            val spec = runCatching { JSONArray(specJson) }.getOrDefault(JSONArray())
            for (i in 0 until spec.length()) {
                val o = spec.optJSONObject(i) ?: continue
                val names = o.optJSONArray("names")?.strings()?.map { it.lowercase() }?.toSet() ?: emptySet()
                val pat = o.optString("pattern").takeIf { it.isNotEmpty() }?.let { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() }
                val min = o.optLong("minSize", 0)
                val hit = files.firstOrNull { f -> (f.name.lowercase() in names || (pat != null && pat.matches(f.name))) && f.length() >= min }
                out.put(o.optString("key"), hit?.absolutePath ?: JSONObject.NULL)
            }
            a.js("window.odinOnBios && window.odinOnBios(${JSONObject.quote(reqId)}, $out)")
        }.start()
    }

    /** Opens an installed app by package name (used to jump into an emulator to install a driver). */
    @JavascriptInterface fun openPackage(pkg: String): Boolean = runCatching {
        val i = a.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    @JavascriptInterface fun toast(message: String) = a.runOnUiThread { Toast.makeText(a, message, Toast.LENGTH_SHORT).show() }

    // v1 compatibility for custom UIs
    @JavascriptInterface fun getInstalledApps(): String = apps.legacyJson()
    @JavascriptInterface fun launchApp(pkg: String): Boolean = launch(pkg, "").isEmpty()

    private fun startSafely(i: Intent) = a.runOnUiThread {
        runCatching { a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { toast("Not available on this device") }
    }
}
