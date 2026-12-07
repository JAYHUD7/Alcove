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
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Updates from GitHub Releases, inside Alcove.
 *
 *  check     GET api.github.com/repos/<repo>/releases/latest (no account; cached 6 h). Newer = higher version than ours.
 *  download  the release's .apk asset into cacheDir/update, with progress → odinOnUpdate({state:'downloading', …})
 *  verify    SHA-256 against the digest GitHub lists for the asset, and the signing certificate against the one
 *            this copy of Alcove is signed with. Anything else is refused (a debug build can't take a release APK).
 *  install   a PackageInstaller session; Android shows its own "Update this app?" confirmation.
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
    @Volatile private var busy = false

    val current: String get() = runCatching { a.packageManager.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: "0"

    private fun emit(o: JSONObject) = a.js("window.odinOnUpdate && window.odinOnUpdate($o)")
    private fun fail(msg: String) { busy = false; emit(JSONObject().put("state", "error").put("message", msg)) }

    /** {current, latest, newer, name, notes, published, url, apk:{name,size,url,sha256}} or {current, error}. */
    fun check(force: Boolean): JSONObject {
        val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < 6 * 3_600_000L
        val raw = if (!force && fresh) cache.readText() else
            Net.text("https://api.github.com/repos/$REPO/releases/latest", mapOf("Accept" to "application/vnd.github+json"))
                ?.also { runCatching { cache.writeText(it) } } ?: cache.takeIf { it.isFile }?.readText()
        val out = JSONObject().put("current", current)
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

    /** Download, verify and hand to Android's installer. Progress and results arrive through odinOnUpdate. */
    fun install() {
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
                val info = check(false)
                val apk = info.optJSONObject("apk") ?: return@Thread fail("This release has no APK attached.")
                if (!info.optBoolean("newer")) return@Thread fail("You already have the latest version.")
                val file = File(dir, "Alcove-${info.optString("latest")}.apk")
                if (!download(apk.optString("url"), file, apk.optLong("size"))) return@Thread fail("The download didn’t finish. Check Wi-Fi and try again.")
                emit(JSONObject().put("state", "verifying"))
                val want = apk.optString("sha256")
                if (want.isNotEmpty() && sha256(file) != want.lowercase()) { file.delete(); return@Thread fail("The download was damaged, so it wasn’t installed. Try again.") }
                if (!sameSigner(file)) { file.delete(); return@Thread fail("This update isn’t signed by the same key as your Alcove, so it can’t replace it. Install it from GitHub instead.") }
                emit(JSONObject().put("state", "installing"))
                commit(file)
            } catch (e: Exception) { fail("Something went wrong: ${e.message ?: e.javaClass.simpleName}") }
        }.apply { name = "updater" }.start()
    }

    private fun download(url: String, target: File, size: Long): Boolean = runCatching {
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
                    if (now - last > 150) { last = now; emit(JSONObject().put("state", "downloading").put("done", done).put("total", total)) }
                }
            } }
            emit(JSONObject().put("state", "downloading").put("done", done).put("total", total))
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

    private fun commit(apk: File) {
        val installer = a.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(a.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            apk.inputStream().use { inp -> s.openWrite("alcove.apk", 0, apk.length()).use { out -> inp.copyTo(out); s.fsync(out) } }
            listen()
            val pi = PendingIntent.getBroadcast(a, id, Intent(ACTION).setPackage(a.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(pi.intentSender)
        }
    }

    private var listening = false
    private fun listen() {
        if (listening) return; listening = true
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (confirm != null) a.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        emit(JSONObject().put("state", "confirm"))
                    }
                    PackageInstaller.STATUS_SUCCESS -> { busy = false; emit(JSONObject().put("state", "done")) }   // usually we're restarted first
                    PackageInstaller.STATUS_FAILURE_ABORTED -> { busy = false; emit(JSONObject().put("state", "cancelled")) }
                    else -> fail(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { "Android couldn’t install it: $it" } ?: "Android couldn’t install the update.")
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(r, IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED)
        else a.registerReceiver(r, IntentFilter(ACTION))
    }
}
