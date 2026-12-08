package app.alcove

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * Turns an emulator profile from emulators.json into an Android Intent and starts it.
 *
 * Profile:
 *   { "id": "duckstation", "name": "DuckStation", "packages": ["com.github.stenzek.duckstation"],
 *     "intent": { "action": "android.intent.action.MAIN",
 *                 "component": "{pkg}/com.github.stenzek.duckstation.EmulationActivity",
 *                 "data": "{file.uri}", "type": "application/octet-stream",
 *                 "extras": { "bootPath": "{file.uri}", "someFlag": true },
 *                 "flags": ["clear_task"] } }
 *
 * Placeholders: {file.path} {file.uri} {file.name} {file.base} {file.dir} {pkg} {core} {apk} {sdcard}
 * A platform refers to a profile as "id" or "id:core" (the core fills {core}, used by RetroArch).
 * If the exact component can't be started, falls back to a plain VIEW intent for that package.
 */
class GameLauncher(private val activity: Activity, private val storage: UiStorage, private val apps: AppRepository,
                   private val library: Library, private val db: GameDb) {

    companion object { private const val TAG = "OdinLaunch" }

    private fun profiles(): List<JSONObject> {
        val arr = storage.readJson("emulators.json")?.optJSONArray("emulators") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    fun profile(id: String) = profiles().firstOrNull { it.optString("id") == id }

    fun installedPackage(p: JSONObject): String? =
        p.optJSONArray("packages").strings().firstOrNull { apps.isInstalled(it) }

    /** [{id,name,installed:"pkg"|null}] for every profile. */
    fun statusJson(): String {
        val out = org.json.JSONArray()
        profiles().forEach { p ->
            out.put(JSONObject().put("id", p.optString("id")).put("name", p.optString("name", p.optString("id")))
                .put("installed", installedPackage(p) ?: JSONObject.NULL)
                .put("packages", p.optJSONArray("packages") ?: org.json.JSONArray()))
        }
        return out.toString()
    }

    private fun installed(ref: String): Boolean {
        val id = ref.substringBefore(':')
        return id == "chooser" || profile(id)?.let { installedPackage(it) } != null
    }

    /** Emulator ref to use: per-game override, then the platform choice in settings, then the first installed one. */
    fun resolve(game: Library.Game): String? {
        db.override(game.id)?.optString("emulator")?.takeIf { it.isNotEmpty() && installed(it) }?.let { return it }
        storage.readJson(UiStorage.SETTINGS)?.optJSONObject("platformEmulator")?.optString(game.platform)
            ?.takeIf { it.isNotEmpty() && installed(it) }?.let { return it }
        // a standalone app you have before a RetroArch core (we can't see whether the core is downloaded in RetroArch)
        val ok = library.platform(game.platform)?.json?.optJSONArray("emulators").strings()
            .filter { it.substringBefore(':') != "chooser" && installed(it) }
        return ok.firstOrNull { it.substringBefore(':') != "retroarch" } ?: ok.firstOrNull()
    }

    /** Returns null on success or a human-readable error. */
    fun launch(game: Library.Game, ref: String): String? {
        val (pid, core) = ref.split(':', limit = 2).let { it[0] to it.getOrNull(1).orEmpty() }
        if (pid == "chooser") return openWith(game)
        val p = profile(pid) ?: return "Unknown emulator profile \"$pid\""
        val pkg = installedPackage(p) ?: return "${p.optString("name", pid)} is not installed"
        val file = File(game.path)
        if (!file.isFile) return "ROM file is missing:\n${game.path}"
        val uri = RomProvider.uriFor(file.absolutePath)
        val vars = mapOf(
            "file.path" to file.absolutePath, "file.uri" to uri.toString(), "file.name" to file.name,
            "file.base" to game.base, "file.dir" to (file.parent ?: ""), "pkg" to pkg, "core" to core,
            "apk" to (apps.apkPath(pkg) ?: ""), "sdcard" to Environment.getExternalStorageDirectory().absolutePath,
        )
        fun fill(s: String) = Regex("\\{([a-z.]+)\\}").replace(s) { m -> vars[m.groupValues[1]] ?: m.value }

        val spec = p.optJSONObject("intent") ?: JSONObject()
        val intent = Intent(fill(spec.optString("action", Intent.ACTION_VIEW)))
        spec.optString("component").takeIf { it.isNotEmpty() }?.let { c ->
            val filled = fill(c)
            val (cp, cls) = filled.split('/', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            intent.component = ComponentName(cp, if (cls.startsWith(".")) cp + cls else cls)
        }
        if (intent.component == null) intent.setPackage(pkg)
        spec.optJSONArray("categories").strings().forEach { intent.addCategory(it) }
        val data = spec.optString("data").takeIf { it.isNotEmpty() && it != "null" }?.let { android.net.Uri.parse(fill(it)) }
        val type = spec.optString("type").takeIf { it.isNotEmpty() && it != "null" }?.let { fill(it) }
        when {
            data != null && type != null -> intent.setDataAndType(data, type)
            data != null -> intent.data = data
            type != null -> intent.type = type
        }
        spec.optJSONObject("extras")?.let { ex ->
            ex.keys().forEach { k ->
                when (val v = ex.get(k)) {
                    is Boolean -> intent.putExtra(k, v)
                    is Int -> intent.putExtra(k, v)
                    is Long -> intent.putExtra(k, v)
                    is Double -> intent.putExtra(k, v.toFloat())
                    else -> intent.putExtra(k, fill(v.toString()))
                }
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        spec.optJSONArray("flags").strings().forEach { f ->
            intent.addFlags(when (f) {
                "clear_task" -> Intent.FLAG_ACTIVITY_CLEAR_TASK
                "clear_top" -> Intent.FLAG_ACTIVITY_CLEAR_TOP
                "no_history" -> Intent.FLAG_ACTIVITY_NO_HISTORY
                "single_top" -> Intent.FLAG_ACTIVITY_SINGLE_TOP
                "multiple_task" -> Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                else -> 0
            })
        }
        // Grants the content URI even when it's passed as an extra instead of the data field.
        intent.clipData = ClipData.newRawUri(game.file, uri)

        Log.i(TAG, "launch ${game.file} with $ref: $intent extras=${intent.extras?.keySet()}")
        return try {
            activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION), fromBlack(activity))
            null
        } catch (e: Exception) {
            if (e !is ActivityNotFoundException && e !is SecurityException) return e.message ?: e.toString()
            Log.w(TAG, "component launch failed, trying plain VIEW for $pkg", e)
            val fallback = Intent(Intent.ACTION_VIEW).setDataAndType(uri, activity.contentResolver.getType(uri))
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { activity.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION), fromBlack(activity)); null }
                .getOrElse { "${p.optString("name", pid)} couldn't open this game (${e.javaClass.simpleName})" }
        }
    }

    private fun openWith(game: Library.Game): String? {
        val uri = RomProvider.uriFor(game.path)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, activity.contentResolver.getType(uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return runCatching {
            activity.startActivity(Intent.createChooser(view, "Open ${game.title} with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); null
        }.getOrElse { "No app can open this file" }
    }
}

/** Tracks the item that was launched so the session length can be recorded when Home comes back. */
/** The game you're playing, kept in prefs too: Alcove can be closed while you play (Android freeing memory, or a quiet
 *  update installing), and the session still counts when you come back. */
class Sessions(private val db: GameDb, private val prefs: android.content.SharedPreferences) {
    @Synchronized fun launched(itemId: String) {
        db.recordLaunch(itemId)
        prefs.edit().putString("sessId", itemId).putLong("sessStart", SystemClock.elapsedRealtime()).putLong("sessWall", System.currentTimeMillis()).apply()
    }

    /** The session that just ended (item id, seconds), for the "you played…" note. Read once. */
    @Volatile var last: Pair<String, Long>? = null

    /** A game is running (launched from Alcove and not back yet). */
    val active: Boolean @Synchronized get() = prefs.getString("sessId", null) != null

    /** Returns true if a session was recorded. Sessions under 10 s (failed launches) or over 16 h are ignored. */
    @Synchronized fun returned(): Boolean {
        val i = prefs.getString("sessId", null) ?: return false
        val start = prefs.getLong("sessStart", 0); val wall = prefs.getLong("sessWall", 0)
        prefs.edit().remove("sessId").remove("sessStart").remove("sessWall").apply()
        val now = SystemClock.elapsedRealtime()
        if (start <= 0 || start > now) return false   // the device restarted in between: no reliable length
        val secs = (now - start) / 1000
        if (secs < 10 || secs > 16 * 3600) return false
        db.addSession(i, wall, secs)
        last = i to secs
        return true
    }
}

/** Our own launch animation has already ended on black, so Android's app-opening animation is switched
 *  off entirely: the game's window appears straight away. */
fun fromBlack(ctx: android.content.Context): android.os.Bundle? {
    if (ctx !is Activity) return null
    val o = android.app.ActivityOptions.makeCustomAnimation(ctx, 0, 0)
    // Android 13+: no icon splash while the emulator starts, just a plain screen
    if (android.os.Build.VERSION.SDK_INT >= 33) o.setSplashScreenStyle(android.window.SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
    return o.toBundle()
}
