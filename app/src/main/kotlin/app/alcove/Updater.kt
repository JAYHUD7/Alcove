package app.alcove

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Updates from GitHub Releases, installed the way a console does it: while you play.
 *
 *  check    GET api.github.com/repos/<repo>/releases/latest (no account; cached 6 h). Newer = higher version than ours.
 *  arm      (Update, in Settings) download with progress, then verify: SHA-256 against the digest GitHub lists and the
 *           signing certificate against ours. The update is then "armed".
 *  approve  only while Android doesn't yet treat Alcove as its own updater (it was installed by a browser or Android's
 *           installer): Android 14+ pre-approval asks once ("Update Alcove?") right away, while Alcove is on screen.
 *           Nothing installs then.
 *  install  the next time you start a game from Alcove, once it has been running ~20 s, Alcove installs itself in the
 *           background (USER_ACTION_NOT_REQUIRED, or the pre-approval). The game stays in front, so Android never has
 *           to show its launcher or the home-app picker. That install makes Alcove the installer of record, so every
 *           later update is silent with nothing to approve. You come back to the new version.
 *
 * Why not right away: an app replaced while it's on screen leaves Android with nothing to show for a moment, and on
 * Android 15 it falls back to the stock launcher (or asks which home app to use), and the new version isn't allowed
 * to reopen itself.
 */
class Updater(private val a: MainActivity) {
    companion object {
        const val REPO = "JAYHUD7/Alcove"
        private const val ACTION = "app.alcove.UPDATE_STATUS"

        /** "v1.10.2" > "1.9" */
        fun newer(latest: String, current: String): Boolean {
            fun parts(v: String) = v.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
            val x = parts(latest); val y = parts(current)
            for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrElse(i) { 0 }) - (y.getOrElse(i) { 0 }); if (d != 0) return d > 0 }
            return false
        }
    }

    private val dir = File(a.cacheDir, "update").apply { mkdirs() }
    private val cache = File(dir, "latest.json")
    private val prefs = a.getSharedPreferences("odin", Context.MODE_PRIVATE)
    @Volatile private var busy = false
    @Volatile private var fromDoneNow = false   // the install in flight was started by Done (you're looking at Alcove)

    val current: String get() = runCatching { a.packageManager.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: "0"

    private fun emit(o: JSONObject) = a.js("window.odinOnUpdate && window.odinOnUpdate($o)")
    private fun fail(msg: String) { busy = false; emit(JSONObject().put("state", "error").put("message", msg)) }

    /** {current, latest, newer, name, notes, published, url, apk:{name,size,url,sha256}, armed?} or {current, error}. */
    fun check(force: Boolean): JSONObject {
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < 6 * 3_600_000L
        val raw = if (!force && fresh) cache.readText() else
            Net.text("https://api.github.com/repos/$REPO/releases/latest", mapOf("Accept" to "application/vnd.github+json"))
                ?.also { runCatching { cache.writeText(it) } } ?: cache.takeIf { it.isFile }?.readText()
        val out = JSONObject().put("current", current)
        armed?.let { out.put("armed", it.optString("version")) }
        val r = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return out.put("error", "Couldn’t reach GitHub. Check Wi-Fi and try again.")
        val tag = r.optString("tag_name").ifEmpty { return out.put("error", "No release found.") }
        out.put("latest", tag.trimStart('v', 'V')).put("newer", newer(tag, current)).put("name", r.optString("name"))
            .put("notes", r.optString("body")).put("published", r.optString("published_at")).put("url", r.optString("html_url"))
        val assets = r.optJSONArray("assets")
        if (assets != null) for (i in 0 until assets.length()) {
            val x = assets.optJSONObject(i) ?: continue
            if (!x.optString("name").endsWith(".apk", true)) continue
            out.put("apk", JSONObject().put("name", x.optString("name")).put("size", x.optLong("size"))
                .put("url", x.optString("browser_download_url")).put("sha256", x.optString("digest").removePrefix("sha256:")))
            break
        }
        return out
    }

    // ------------------------------------------------------------------ state

    /** The version we were before an update that just happened (once per update), else null. */
    val updatedFrom: String? by lazy {
        val last = prefs.getString("lastRunVersion", null); val now = current
        if (last != now) prefs.edit().putString("lastRunVersion", now).apply()
        if (last != null && last != now) disarm()
        last?.takeIf { it != now && newer(now, it) }
    }

    /** A message about an update that couldn't install while you played (shown once when you're back). */
    fun takeNote(): String? = prefs.getString("updNote", null)?.also { prefs.edit().remove("updNote").apply() }

    /** {version, path, session?} of a verified update waiting for your next game, else null. */
    val armed: JSONObject? get() = prefs.getString("updArmed", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?.takeIf { File(it.optString("path")).isFile && newer(it.optString("version"), current) }

    private fun disarm() {
        prefs.getString("updArmed", null)?.let { runCatching { JSONObject(it).optInt("session", -1) }.getOrNull() }?.takeIf { it > 0 }
            ?.let { id -> runCatching { a.packageManager.packageInstaller.abandonSession(id) } }
        prefs.edit().remove("updArmed").remove("updPending").apply()
    }

    /** Android already treats Alcove as its own updater: installs need nothing from you. */
    private fun ownUpdater(): Boolean = runCatching {
        val src = a.packageManager.getInstallSourceInfo(a.packageName)
        src.installingPackageName == a.packageName || (Build.VERSION.SDK_INT >= 34 && src.updateOwnerPackageName == a.packageName)
    }.getOrDefault(false)

    /** Download + verify in the background so pressing Update is quick (no approval, nothing armed). */
    fun prepare() {
        if (busy) return
        Thread {
            runCatching {
                val info = check(false)
                if (info.optBoolean("newer") && info.optJSONObject("apk") != null) obtain(info, quiet = true)
            }.onFailure { Log.w("Alcove", "update prepare failed", it) }
        }.apply { name = "updater-prepare"; priority = Thread.MIN_PRIORITY }.start()
    }

    // ------------------------------------------------------------------ arm (you pressed Update)

    fun arm() {
        if (busy) return
        if (!a.packageManager.canRequestPackageInstalls()) {
            // Android asks once: allow Alcove to install updates. The UI carries on when you come back.
            emit(JSONObject().put("state", "permission"))
            a.runOnUiThread { runCatching { a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}"))) } }
            return
        }
        busy = true
        Thread {
            try {
                val info = check(true)   // always ask GitHub fresh: a saved answer could point at an older version
                if (!info.optBoolean("newer")) return@Thread fail("You already have the latest version.")
                val file = obtain(info, quiet = false) ?: return@Thread
                val version = info.optString("latest")
                disarm()
                val rec = JSONObject().put("version", version).put("path", file.path)
                if (ownUpdater() || Build.VERSION.SDK_INT < 34) {
                    prefs.edit().putString("updArmed", rec.toString()).apply()
                    busy = false; Log.i("Alcove", "update $version armed"); emit(JSONObject().put("state", "armed").put("version", version))
                } else preapprove(file, rec)
            } catch (e: Exception) { fail("Something went wrong: ${e.message ?: e.javaClass.simpleName}") }
        }.apply { name = "updater" }.start()
    }

    /** Android 14+: ask now, install later. The session keeps the approval until we commit it during a game. */
    private fun preapprove(apk: File, rec: JSONObject) {
        if (Build.VERSION.SDK_INT < 34) return
        val installer = a.packageManager.packageInstaller
        val id = installer.createSession(params(apk))
        installer.openSession(id).use { s ->
            apk.inputStream().use { inp -> s.openWrite("alcove.apk", 0, apk.length()).use { out -> inp.copyTo(out); s.fsync(out) } }
            val details = PackageInstaller.PreapprovalDetails.Builder()
                .setPackageName(a.packageName).setLabel(a.getString(R.string.app_name)).setLocale(android.icu.util.ULocale.getDefault()).build()
            prefs.edit().putString("updPending", rec.put("session", id).toString()).apply()
            listen()
            emit(JSONObject().put("state", "approve"))
            s.requestUserPreapproval(details, statusSender(id))
        }
    }

    // ------------------------------------------------------------------ install (during a game)

    /** Done on the Ready screen: install now and reopen as soon as it's in (UpdatedReceiver). */
    fun installNow() {
        if (armed == null) { Log.w("Alcove", "Done pressed but nothing is armed"); return fail("The downloaded update went missing. Press Update to get it again.") }
        prefs.edit().putBoolean("reloadAfterUpdate", true).commit()
        installArmed(fromDone = true)
    }

    /** Called while a game started from Alcove has been on screen for a while (MainActivity.onStop), or by installNow. */
    fun installArmed(fromDone: Boolean = false) {
        val r = armed ?: return
        if (busy) { Log.w("Alcove", "update busy; install skipped"); if (fromDone) fail("Alcove is still busy with the update. Try Done again in a moment."); return }
        busy = true; fromDoneNow = fromDone
        Thread {
            runCatching {
                val apk = File(r.optString("path"))
                if (!sameSigner(apk)) { disarm(); busy = false; if (fromDone) fail("The update didn’t pass the check, so it wasn’t installed. Press Update to try again."); return@Thread }
                val installer = a.packageManager.packageInstaller
                val id = r.optInt("session", -1).takeIf { it > 0 && installer.getSessionInfo(it) != null } ?: run {
                    val nid = installer.createSession(params(apk))
                    installer.openSession(nid).use { s -> apk.inputStream().use { inp -> s.openWrite("alcove.apk", 0, apk.length()).use { out -> inp.copyTo(out); s.fsync(out) } } }
                    nid
                }
                listen()
                Log.i("Alcove", "installing ${r.optString("version")}" + if (fromDone) " now (Done)" else " behind the game")
                installer.openSession(id).use { s -> s.commit(statusSender(id)) }   // on success Android replaces us; the game stays in front
            }.onFailure {
                busy = false; Log.w("Alcove", "update install failed", it)
                if (fromDone) { prefs.edit().remove("reloadAfterUpdate").apply(); fail("Android couldn’t start the install: ${it.message ?: it.javaClass.simpleName}") }
            }
        }.apply { name = "updater-install" }.start()
    }

    private fun params(apk: File) = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(a.packageName); setSize(apk.length())
        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        setInstallReason(PackageManager.INSTALL_REASON_USER)
        if (Build.VERSION.SDK_INT >= 31) setInstallScenario(PackageManager.INSTALL_SCENARIO_FAST)   // the quickest swap Android offers
    }

    private fun statusSender(id: Int) = PendingIntent.getBroadcast(a, id, Intent(ACTION).setPackage(a.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender

    private var listening = false
    private fun listen() {
        if (listening) return; listening = true
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                val preapproval = Build.VERSION.SDK_INT >= 34 && i.getBooleanExtra(PackageInstaller.EXTRA_PRE_APPROVAL, false)
                when {
                    st == PackageInstaller.STATUS_PENDING_USER_ACTION && preapproval -> {
                        // Alcove is on screen (you just pressed Update): show Android's one-time question
                        @Suppress("DEPRECATION") i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { runCatching { a.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    }
                    st == PackageInstaller.STATUS_SUCCESS && preapproval -> {
                        prefs.getString("updPending", null)?.let { prefs.edit().putString("updArmed", it).remove("updPending").apply() }
                        busy = false; emit(JSONObject().put("state", "armed").put("version", armed?.optString("version") ?: ""))
                    }
                    preapproval -> {   // you said no, or it failed
                        prefs.getString("updPending", null)?.let { p -> runCatching { a.packageManager.packageInstaller.abandonSession(JSONObject(p).optInt("session")) } }
                        prefs.edit().remove("updPending").apply()
                        busy = false; emit(JSONObject().put("state", if (st == PackageInstaller.STATUS_FAILURE_ABORTED) "cancelled" else "error")
                            .put("message", i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android didn’t approve the update."))
                    }
                    st == PackageInstaller.STATUS_PENDING_USER_ACTION && fromDoneNow -> {
                        // you pressed Done and Android still wants to ask: you're right here, so show it; Alcove reopens after
                        @Suppress("DEPRECATION") i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { runCatching { a.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                        Log.i("Alcove", "update needs Android's confirmation; showing it")
                    }
                    st == PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        // never pop Android's question up over a game: drop it; pressing Update asks properly next time
                        busy = false; disarm(); prefs.edit().remove("reloadAfterUpdate").apply()
                        prefs.edit().putString("updNote", "The update needs your OK, so it didn’t install during your game. Open Settings › System › Updates and press Update.").apply()
                        runCatching { a.packageManager.packageInstaller.abandonSession(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)) }
                        Log.w("Alcove", "update needed approval during a game; disarmed")
                    }
                    st != PackageInstaller.STATUS_SUCCESS -> {
                        busy = false; fromDoneNow = false; prefs.edit().remove("reloadAfterUpdate").apply()
                        Log.w("Alcove", "update failed: $st ${i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                        emit(JSONObject().put("state", "error").put("message", i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android couldn’t install the update."))
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(r, IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED)
        else a.registerReceiver(r, IntentFilter(ACTION))
    }

    // ------------------------------------------------------------------ download + verify

    private val fetchLock = Any()

    /** Download (or reuse an earlier download) and verify. Progress goes to the UI unless quiet. One at a time: the
     *  background download and Update never write the same file together (that once lost a verified update). */
    private fun obtain(info: JSONObject, quiet: Boolean): File? = synchronized(fetchLock) { obtainLocked(info, quiet) }

    private fun obtainLocked(info: JSONObject, quiet: Boolean): File? {
        val apk = info.optJSONObject("apk") ?: run { if (!quiet) fail("This release has no APK attached."); return null }
        val file = File(dir, "Alcove-${info.optString("latest")}.apk")
        val want = apk.optString("sha256").lowercase()
        val have = file.isFile && want.isNotEmpty() && sha256(file) == want
        if (!have && !download(apk.optString("url"), file, apk.optLong("size"), quiet)) { if (!quiet) fail("The download didn’t finish. Check Wi-Fi and try again."); return null }
        if (!quiet) emit(JSONObject().put("state", "verifying"))
        if (want.isNotEmpty() && sha256(file) != want) { file.delete(); if (!quiet) fail("The download was damaged, so it wasn’t installed. Try again."); return null }
        if (!sameSigner(file)) { file.delete(); if (!quiet) fail("This update isn’t signed by the same key as your Alcove, so it can’t replace it. Install it from GitHub instead."); return null }
        dir.listFiles { f -> f.name.endsWith(".apk") && f != file }?.forEach { it.delete() }   // older downloads
        if (!quiet) Thread.sleep(700)   // let "Checking it's genuine" be seen
        return file
    }

    private fun download(url: String, target: File, size: Long, quiet: Boolean): Boolean = runCatching {
        val c = Net.open(url)
        try {
            if (c.responseCode != 200) return false
            val total = c.contentLengthLong.takeIf { it > 0 } ?: size
            val part = File(target.path + ".part")
            var done = 0L; var last = 0L
            c.inputStream.use { inp -> part.outputStream().use { out ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = inp.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    val now = System.currentTimeMillis()
                    if (!quiet && now - last > 150) { last = now; emit(JSONObject().put("state", "downloading").put("done", done).put("total", total)) }
                }
            } }
            if (!quiet) emit(JSONObject().put("state", "downloading").put("done", done).put("total", total))
            if (total > 0 && done != total) { part.delete(); return false }
            target.delete(); part.renameTo(target)
        } finally { c.disconnect() }
    }.getOrDefault(false)

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(1 shl 16)
        f.inputStream().use { s -> while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** The downloaded APK is this app, signed with exactly the certificate(s) we're signed with. */
    @Suppress("DEPRECATION")
    private fun sameSigner(f: File): Boolean {
        val pm = a.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val theirs = pm.getPackageArchiveInfo(f.path, flags) ?: return false
        if (theirs.packageName != a.packageName) return false
        val mine = pm.getPackageInfo(a.packageName, flags)
        fun certs(p: android.content.pm.PackageInfo) = p.signingInfo?.let { s -> (if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory)?.map { it.toCharsString() }?.toSet() } ?: emptySet()
        val m = certs(mine); val t = certs(theirs)
        return m.isNotEmpty() && t.isNotEmpty() && m.intersect(t).isNotEmpty()
    }
}
