package app.alcove

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.StatFs
import android.text.format.DateFormat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date

/** Live device stats for the status bar and hardware widgets. */
class DeviceInfo(private val ctx: Context, private val library: Library) {

    fun status(): JSONObject {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val battTemp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1).takeIf { it > 0 }?.let { it / 10.0 }
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val currentUa = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrDefault(Int.MIN_VALUE)
        val now = Date()
        val is24 = DateFormat.is24HourFormat(ctx)
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val wifiLevel = if (wifi) runCatching {
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION") wm.calculateSignalLevel(wm.connectionInfo.rssi)
        }.getOrDefault(3) else 0
        return JSONObject()
            .put("battery", if (level >= 0 && scale > 0) level * 100 / scale else -1)
            .put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
            .put("plugged", plugged != 0)
            .put("batteryTemp", battTemp ?: JSONObject.NULL)
            .put("currentMa", if (currentUa != Int.MIN_VALUE && currentUa != 0) currentUa / 1000 else JSONObject.NULL)
            .put("cpuTemp", cpuTemp() ?: JSONObject.NULL)
            .put("time", DateFormat.format(if (is24) "HH:mm" else "h:mm", now).toString())
            .put("ampm", if (is24) "" else DateFormat.format("a", now).toString())
            .put("date", DateFormat.format("EEEE, MMMM d", now).toString())
            .put("is24h", is24).put("epoch", now.time)
            .put("wifi", wifi).put("online", caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
            .put("wifiLevel", wifiLevel)
            .put("powerSave", ctx.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true)
    }

    fun storage(): JSONArray = JSONArray().apply {
        library.volumes().forEach { (path, label) ->
            runCatching { StatFs(path) }.getOrNull()?.let { s ->
                put(JSONObject().put("label", label).put("path", path).put("free", s.availableBytes).put("total", s.totalBytes))
            }
        }
    }

    /** Average CPU core temperature in °C (per-core maxima spike too much to be useful), if readable. */
    private fun cpuTemp(): Double? {
        val zones = File("/sys/class/thermal").listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
        val core = Regex("^(cpu|cpuss|cpu_therm|cpu-[0-9])")
        val temps = zones.mapNotNull { z ->
            val type = runCatching { File(z, "type").readText().trim().lowercase() }.getOrNull() ?: return@mapNotNull null
            if (!core.containsMatchIn(type)) return@mapNotNull null
            val v = runCatching { File(z, "temp").readText().trim().toDouble() }.getOrNull() ?: return@mapNotNull null
            (if (v > 1000) v / 1000 else v).takeIf { it in 5.0..125.0 }
        }
        return if (temps.isEmpty()) null else temps.average()
    }
}

/** RetroAchievements profile summary (username + web API key from Settings). Cached for 10 minutes. */
class RetroAchievements(private val secrets: Secrets, private val cacheDir: File) {
    private val cache get() = File(cacheDir, "ra.json")

    fun cached(): String? = cache.takeIf { it.isFile }?.readText()

    fun refresh(force: Boolean = false): String? {
        val user = secrets["raUser"] ?: return null
        val key = secrets["raKey"] ?: return null
        if (!force && cache.isFile && System.currentTimeMillis() - cache.lastModified() < 600_000) return cached()
        val raw = Net.text("https://retroachievements.org/API/API_GetUserSummary.php?u=${Net.enc(user)}&y=${Net.enc(key)}&g=4&a=6") ?: return cached()
        val s = runCatching { JSONObject(raw) }.getOrNull() ?: return cached()
        val out = JSONObject()
            .put("user", s.optString("User", user))
            .put("points", s.optInt("TotalPoints"))
            .put("softcore", s.optInt("TotalSoftcorePoints"))
            .put("rank", s.opt("Rank") ?: JSONObject.NULL)
            .put("avatar", s.optString("UserPic").takeIf { it.isNotEmpty() }?.let { "https://retroachievements.org$it" } ?: JSONObject.NULL)
        val recent = JSONArray()
        s.optJSONArray("RecentlyPlayed")?.let { arr ->
            for (i in 0 until minOf(4, arr.length())) arr.optJSONObject(i)?.let { g ->
                recent.put(JSONObject().put("title", g.optString("Title")).put("console", g.optString("ConsoleName"))
                    .put("icon", "https://retroachievements.org" + g.optString("ImageIcon")).put("last", g.optString("LastPlayed")))
            }
        }
        out.put("recentGames", recent)
        val badges = JSONArray()
        s.optJSONObject("RecentAchievements")?.let { games ->
            games.keys().forEach { gid ->
                val achs = games.optJSONObject(gid) ?: return@forEach
                achs.keys().forEach { aid ->
                    achs.optJSONObject(aid)?.let { a ->
                        badges.put(JSONObject().put("title", a.optString("Title")).put("game", a.optString("GameTitle"))
                            .put("points", a.optInt("Points")).put("date", a.optString("DateAwarded"))
                            .put("badge", "https://media.retroachievements.org/Badge/${a.optString("BadgeName")}.png"))
                    }
                }
            }
        }
        out.put("badges", badges)
        cache.writeText(out.toString())
        return out.toString()
    }
}
