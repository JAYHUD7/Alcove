package app.alcove

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Installed apps, classified into shelves so native games are first-class, not an "Apps" drawer:
 *   android    games Android itself flags as games
 *   ports      native PC/console ports and recompilations (pocket-hollow, NFS MW recomp, GTA…)
 *   streaming  Moonlight, Steam Link, PS Remote Play, Xbox / GeForce Now…
 *   pc         Windows wrappers (Winlator, GameHub, Mobox…)
 *   apps       everything else, including emulators themselves
 * Classification comes from the virtual platforms in platforms.json ("packages" / "packagePatterns"),
 * and you can move any app to any shelf (stored as an override).
 */
class AppRepository(private val ctx: Context, private val storage: UiStorage, private val db: GameDb) {

    data class Entry(val pkg: String, val label: String, val component: ComponentName, val info: ApplicationInfo,
                     val installed: Long, val isSystem: Boolean, val isGame: Boolean, val autoPlatform: String)

    lateinit var library: Library
    private val pm: PackageManager = ctx.packageManager
    private val iconDir = File(ctx.cacheDir, "icons2").apply { mkdirs() }
    @Volatile private var cached: List<Entry>? = null

    fun invalidate() { cached = null }
    fun invalidatePackage(pkg: String) { File(iconDir, "$pkg.png").delete(); cached = null }

    /** Emulator packages (from emulators.json) are tools, not games. */
    private fun emulatorPackages(): Set<String> {
        val arr = storage.readJson("emulators.json")?.optJSONArray("emulators") ?: return emptySet()
        return (0 until arr.length()).flatMap { arr.optJSONObject(it)?.optJSONArray("packages").strings() }.toSet()
    }

    @Synchronized
    fun entries(): List<Entry> {
        cached?.let { return it }
        val emus = emulatorPackages()
        val virtual = library.platforms.filter { it.packages.isNotEmpty() || it.packagePatterns.isNotEmpty() }
        val out = LinkedHashMap<String, Entry>()
        for (category in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
            val list = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), PackageManager.ResolveInfoFlags.of(0))
            for (ri in list) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName
                if (pkg == ctx.packageName || out.containsKey(pkg)) continue
                val app = ai.applicationInfo
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                val isGame = app.category == ApplicationInfo.CATEGORY_GAME || (app.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                val auto = when {
                    pkg in emus -> "apps"
                    else -> virtual.firstOrNull { v -> pkg in v.packages || v.packagePatterns.any { r -> r.containsMatchIn(pkg) } }?.id
                        ?: if (isGame) "android" else "apps"
                }
                out[pkg] = Entry(pkg, label, ComponentName(pkg, ai.name), app,
                    runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L),
                    (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0,
                    isGame, auto)
            }
        }
        return out.values.sortedBy { it.label.lowercase() }.also { cached = it }
    }

    /** Entries with their shelf after user overrides. */
    fun entriesWithPlatform(): List<Pair<Entry, String>> {
        val ov = db.allOverrides()
        return entries().map { e -> e to (ov[e.pkg]?.optString("platform")?.takeIf { it.isNotEmpty() } ?: e.autoPlatform) }
    }

    fun entry(pkg: String) = entries().firstOrNull { it.pkg == pkg }

    fun launch(pkg: String): Boolean {
        val e = entry(pkg)
        val intent = if (e != null) Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(e.component)
        else pm.getLaunchIntentForPackage(pkg) ?: pm.getLeanbackLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return runCatching { ctx.startActivity(intent, fromBlack(ctx)); true }.getOrDefault(false)
    }

    fun isInstalled(pkg: String): Boolean = runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    fun apkPath(pkg: String): String? = runCatching { pm.getApplicationInfo(pkg, 0).sourceDir }.getOrNull()
    fun artUrl(id: String): String? = storage.findArt(id)?.let { storage.urlFor(it) }

    /** 192px PNG of an app icon, cached on disk. Served to the UI at https://odin.local/_icon/<pkg>.png */
    fun iconPng(pkg: String): ByteArray? {
        val f = File(iconDir, "$pkg.png")
        if (f.isFile) return f.readBytes()
        val d = runCatching { entry(pkg)?.let { pm.getActivityIcon(it.component) } ?: pm.getApplicationIcon(pkg) }.getOrNull() ?: return null
        val bytes = render(d, 192)
        runCatching { f.writeBytes(bytes) }
        return bytes
    }

    private fun render(d: Drawable, size: Int): ByteArray {
        val bmp = if (d is BitmapDrawable && d.bitmap != null) Bitmap.createScaledBitmap(d.bitmap, size, size, true)
        else Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); d.setBounds(0, 0, size, size); d.draw(c) }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** Legacy JSON (kept for custom HTML that used v1's getInstalledApps). */
    fun legacyJson(): String = JSONArray().apply {
        entriesWithPlatform().forEach { (e, pid) ->
            put(JSONObject().put("packageName", e.pkg).put("label", e.label).put("icon", "_icon/${e.pkg}.png")
                .put("isGame", e.isGame).put("isSystem", e.isSystem).put("platform", pid).put("installed", e.installed))
        }
    }.toString()
}
