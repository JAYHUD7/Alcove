package app.alcove

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * RetroAchievements, built in. Achievements themselves unlock inside the emulator (RetroArch, PPSSPP, DuckStation…,
 * signed in to the same account); Alcove shows your profile, matches each game in the library to its
 * RetroAchievements entry, and shows progress and badges per game.
 *
 * Matching: cartridge systems by the official RetroAchievements hash of the file (exact, the same hash the
 * emulator sends), disc systems and anything unhashed by title against the system's game list.
 * Everything is cached in cacheDir/ra: game lists for a week, your progress for 10 minutes.
 * Web API: https://api-docs.retroachievements.org (username + personal Web API key, sent as u= and y=).
 */
class RetroAchievements(private val secrets: Secrets, cacheDir: File, private val library: Library) {
    private val dir = File(cacheDir, "ra").apply { mkdirs() }
    private val summaryFile = File(dir, "summary.json")
    private val progressFile = File(dir, "progress.json")
    private val matchFile = File(dir, "match.json")
    private val hashFile = File(dir, "hashes.json")
    private val setsFile = File(dir, "sets.json")
    private val lock = Any()

    val signedIn get() = secrets["raUser"] != null && secrets["raKey"] != null

    companion object {
        private const val API = "https://retroachievements.org/API"
        const val SITE = "https://retroachievements.org"
        const val MEDIA = "https://media.retroachievements.org"

        /** Alcove platform id → RetroAchievements console id. */
        val CONSOLES = mapOf(
            "genesis" to 1, "n64" to 2, "snes" to 3, "gb" to 4, "gba" to 5, "gbc" to 6, "nes" to 7, "pce" to 8, "supergrafx" to 8,
            "segacd" to 9, "32x" to 10, "sms" to 11, "psx" to 12, "lynx" to 13, "ngp" to 14, "ngpc" to 14, "gg" to 15, "gc" to 16,
            "jaguar" to 17, "nds" to 18, "wii" to 19, "ps2" to 21, "pokemini" to 24, "atari2600" to 25, "arcade" to 27, "vb" to 28,
            "msx" to 29, "sg1000" to 33, "saturn" to 39, "dreamcast" to 40, "psp" to 41, "3do" to 43, "coleco" to 44, "intv" to 45,
            "vectrex" to 46, "atari7800" to 51, "ws" to 53, "wsc" to 53, "neocd" to 56, "pcecd" to 76, "fds" to 81,
        )
        /** Systems whose hash is the MD5 of the file, with the header rules below. Disc systems match by title. */
        private val HASHED = setOf("genesis", "n64", "snes", "gb", "gba", "gbc", "nes", "pce", "supergrafx", "32x", "sms", "lynx",
            "ngp", "ngpc", "gg", "jaguar", "nds", "pokemini", "atari2600", "arcade", "vb", "sg1000", "coleco", "intv", "vectrex",
            "atari7800", "ws", "wsc", "fds", "msx")
        private const val MAX_HASH = 256L shl 20

        /** Award kinds RetroAchievements uses, best first. Beaten = finished the game; mastered = every achievement (hardcore). */
        val AWARD_RANK = listOf("mastered", "completed", "beaten-hardcore", "beaten-softcore")

        fun normTitle(t: String): String = Library.norm(Library.parseTitle(t.replace(Regex("\\s*[|:]\\s*"), " - ")).first)
    }

    private fun auth(): String? {
        val u = secrets["raUser"] ?: return null; val k = secrets["raKey"] ?: return null
        return "u=${Net.enc(u)}&y=${Net.enc(k)}"
    }
    private fun get(endpoint: String, query: String): String? = Net.text("$API/$endpoint.php?$query")
    private fun read(f: File): String? = runCatching { f.takeIf { it.isFile }?.readText() }.getOrNull()
    private fun fresh(f: File, ms: Long) = f.isFile && System.currentTimeMillis() - f.lastModified() < ms
    private fun img(path: String?) = path?.takeIf { it.isNotBlank() && it != "null" }?.let { if (it.startsWith("http")) it else SITE + it }

    // ------------------------------------------------------------------ account

    /** Checks the username and key against the server, then keeps them. Returns {ok, error?, user?}. */
    fun signIn(user: String, key: String): JSONObject {
        val raw = Net.text("$API/API_GetUserProfile.php?u=${Net.enc(user.trim())}&y=${Net.enc(key.trim())}")
            ?: return JSONObject().put("ok", false).put("error", "Couldn’t reach RetroAchievements. Check the username, the key and Wi-Fi.")
        val p = runCatching { JSONObject(raw) }.getOrNull()
        if (p == null || p.optString("User").isEmpty()) return JSONObject().put("ok", false).put("error", "That username and key don’t match. Copy the Web API key from your RetroAchievements settings.")
        secrets.set("raUser", p.optString("User")); secrets.set("raKey", key.trim())
        signOutCaches()
        return JSONObject().put("ok", true).put("user", p.optString("User")).put("points", p.optInt("TotalPoints"))
            .put("avatar", img(p.optString("UserPic")) ?: JSONObject.NULL)
    }

    fun signOut() { secrets.set("raUser", null); secrets.set("raKey", null); signOutCaches() }
    private fun signOutCaches() { listOf(summaryFile, progressFile).forEach { it.delete() }; dir.listFiles { f -> f.name.startsWith("game-") }?.forEach { it.delete() } }

    // ------------------------------------------------------------------ profile

    fun cachedSummary(): String? = if (signedIn) read(summaryFile) else null

    /** Profile, points, rank and recent badges. Cached 10 minutes. */
    fun summary(force: Boolean): String? {
        val a = auth() ?: return null
        if (!force && fresh(summaryFile, 600_000)) return read(summaryFile)
        val s = get("API_GetUserSummary", "$a&g=5&a=12")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return read(summaryFile)
        val out = JSONObject()
            .put("user", s.optString("User", secrets["raUser"]))
            .put("points", s.optInt("TotalPoints")).put("softcore", s.optInt("TotalSoftcorePoints")).put("truePoints", s.optInt("TotalTruePoints"))
            .put("rank", s.opt("Rank").takeIf { it is Number } ?: JSONObject.NULL).put("ranked", s.optInt("TotalRanked"))
            .put("avatar", img(s.optString("UserPic")) ?: JSONObject.NULL)
            .put("since", s.optString("MemberSince")).put("motto", s.optString("Motto"))
            .put("presence", s.optString("RichPresenceMsg"))
        val badges = JSONArray()
        s.optJSONObject("RecentAchievements")?.let { games ->
            games.keys().forEach { gid ->
                val achs = games.optJSONObject(gid) ?: return@forEach
                achs.keys().forEach { aid ->
                    achs.optJSONObject(aid)?.let { x ->
                        badges.put(JSONObject().put("title", x.optString("Title")).put("desc", x.optString("Description")).put("game", x.optString("GameTitle"))
                            .put("gameId", gid.toIntOrNull() ?: 0).put("points", x.optInt("Points")).put("date", x.optString("DateAwarded"))
                            .put("hc", x.optInt("HardcoreAchieved") == 1).put("badge", "$MEDIA/Badge/${x.optString("BadgeName")}.png"))
                    }
                }
            }
        }
        out.put("badges", JSONArray((0 until badges.length()).map { badges.getJSONObject(it) }.sortedByDescending { it.optString("date") }))
        runCatching { summaryFile.writeText(out.toString()) }
        return out.toString()
    }

    // ------------------------------------------------------------------ progress across all games

    /** gameId → {n, hc, max, award, awardDate, title, icon, console}. Every game you've earned something in. */
    private fun progress(force: Boolean): JSONObject {
        val a = auth() ?: return JSONObject()
        if (!force && fresh(progressFile, 600_000)) read(progressFile)?.let { return JSONObject(it) }
        val out = JSONObject(); var off = 0
        while (true) {
            val page = get("API_GetUserCompletionProgress", "$a&c=500&o=$off")?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: return read(progressFile)?.let { JSONObject(it) } ?: out
            val res = page.optJSONArray("Results") ?: JSONArray()
            for (i in 0 until res.length()) res.optJSONObject(i)?.let { r ->
                out.put(r.optInt("GameID").toString(), JSONObject().put("n", r.optInt("NumAwarded")).put("hc", r.optInt("NumAwardedHardcore"))
                    .put("max", r.optInt("MaxPossible")).put("award", r.optString("HighestAwardKind").takeIf { it.isNotEmpty() && it != "null" } ?: JSONObject.NULL)
                    .put("awardDate", r.optString("HighestAwardDate").takeIf { it.isNotEmpty() && it != "null" } ?: JSONObject.NULL)
                    .put("title", r.optString("Title")).put("icon", img(r.optString("ImageIcon")) ?: JSONObject.NULL).put("console", r.optString("ConsoleName")))
            }
            off += res.length()
            if (res.length() == 0 || off >= page.optInt("Total")) break
        }
        runCatching { progressFile.writeText(out.toString()) }
        return out
    }

    /** What the UI needs on start: {signedIn, matches: {itemId: gameId}, progress: {gameId: …}} from cache. */
    fun cachedState(): String = JSONObject().put("signedIn", signedIn).put("user", secrets["raUser"] ?: JSONObject.NULL)
        .put("matches", read(matchFile)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject())
        .put("sets", read(setsFile)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject())
        .put("progress", if (signedIn) read(progressFile)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject() else JSONObject()).toString()

    /** Matches new games and refreshes progress. Returns the new state, or null when nothing changed. */
    fun sync(forceProgress: Boolean): String? = synchronized(lock) {
        if (!signedIn) return null
        val before = cachedState()
        runCatching { matchAll() }
        runCatching { progress(forceProgress) }
        val after = cachedState()
        if (after == before) null else after
    }

    // ------------------------------------------------------------------ one game

    /** Every achievement in a game with your unlocks. Cached 2 minutes (forced after you play). */
    fun game(gameId: Int, force: Boolean): String? {
        val a = auth() ?: return null
        val f = File(dir, "game-$gameId.json")
        if (!force && fresh(f, 120_000)) return read(f)
        val g = get("API_GetGameInfoAndUserProgress", "$a&g=$gameId")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return read(f)
        val list = JSONArray()
        g.optJSONObject("Achievements")?.let { m ->
            m.keys().asSequence().mapNotNull { m.optJSONObject(it) }.sortedWith(compareBy({ it.optInt("DisplayOrder") }, { it.optInt("ID") })).forEach { x ->
                val hc = x.optString("DateEarnedHardcore").takeIf { it.isNotEmpty() && it != "null" }
                val sc = x.optString("DateEarned").takeIf { it.isNotEmpty() && it != "null" }
                list.put(JSONObject().put("id", x.optInt("ID")).put("title", x.optString("Title")).put("desc", x.optString("Description"))
                    .put("points", x.optInt("Points")).put("type", x.optString("type").takeIf { it.isNotEmpty() && it != "null" } ?: JSONObject.NULL)
                    .put("badge", "$MEDIA/Badge/${x.optString("BadgeName")}.png").put("earned", hc ?: sc ?: JSONObject.NULL).put("hc", hc != null)
                    .put("rarity", if (g.optInt("NumDistinctPlayers") > 0) x.optInt("NumAwarded") * 100.0 / g.optInt("NumDistinctPlayers") else JSONObject.NULL))
            }
        }
        val out = JSONObject().put("id", gameId).put("title", g.optString("Title")).put("console", g.optString("ConsoleName"))
            .put("icon", img(g.optString("ImageIcon")) ?: JSONObject.NULL).put("players", g.optInt("NumDistinctPlayers"))
            .put("n", g.optInt("NumAwardedToUser")).put("hc", g.optInt("NumAwardedToUserHardcore")).put("max", g.optInt("NumAchievements"))
            .put("award", g.optString("HighestAwardKind").takeIf { it.isNotEmpty() && it != "null" } ?: JSONObject.NULL)
            .put("achievements", list)
        runCatching { f.writeText(out.toString()) }
        // keep the all-games progress in step with what we just saw
        runCatching {
            val p = read(progressFile)?.let { JSONObject(it) } ?: JSONObject()
            if (out.optInt("n") > 0) { p.put(gameId.toString(), (p.optJSONObject(gameId.toString()) ?: JSONObject()).put("n", out.optInt("n")).put("hc", out.optInt("hc"))
                .put("max", out.optInt("max")).put("award", out.opt("award")).put("title", out.optString("title")).put("icon", out.opt("icon")).put("console", out.optString("console")))
                progressFile.writeText(p.toString()) }
        }
        return out.toString()
    }

    // ------------------------------------------------------------------ matching

    private class Console(val byHash: Map<String, Int>, val byTitle: Map<String, Int>, val info: Map<Int, JSONObject>)

    /** A system's games that have achievements, with their hashes. Cached a week (they're large). */
    private fun console(cid: Int): Console? {
        val f = File(dir, "list-$cid.json")
        val raw = if (fresh(f, 7 * 86_400_000L)) read(f) else {
            val a = auth() ?: return null
            get("API_GetGameList", "$a&i=$cid&f=1&h=1")?.takeIf { it.trimStart().startsWith("[") }?.also { runCatching { f.writeText(it) } } ?: read(f)
        } ?: return null
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return null
        val byHash = HashMap<String, Int>(); val byTitle = HashMap<String, Int>(); val info = HashMap<Int, JSONObject>()
        for (i in 0 until arr.length()) {
            val g = arr.optJSONObject(i) ?: continue
            val id = g.optInt("ID"); val title = g.optString("Title")
            info[id] = JSONObject().put("max", g.optInt("NumAchievements")).put("points", g.optInt("Points")).put("title", title).put("icon", img(g.optString("ImageIcon")) ?: JSONObject.NULL)
            g.optJSONArray("Hashes")?.let { h -> for (k in 0 until h.length()) byHash[h.optString(k).lowercase()] = id }
            // hacks, homebrew, prototypes and subsets only ever match by hash
            if (title.startsWith("~") || title.contains("[Subset", true)) continue
            byTitle.putIfAbsent(normTitle(title), id)
        }
        return Console(byHash, byTitle, info)
    }

    private fun matchAll() {
        val matches = read(matchFile)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        val hashes = read(hashFile)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        val sets = read(setsFile)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        val consoles = HashMap<Int, Console?>()
        var changed = false
        for (g in library.games) {
            val cid = CONSOLES[g.platform] ?: continue
            if (matches.has(g.id)) continue
            val c = consoles.getOrPut(cid) { console(cid) } ?: continue
            var id = 0
            if (g.platform in HASHED) {
                val key = "${g.size}:${g.mtime}"
                val h = hashes.optJSONObject(g.path)?.takeIf { it.optString("k") == key }?.optString("h")
                    ?: runCatching { hash(g.platform, File(g.path)) }.getOrNull()?.also { hashes.put(g.path, JSONObject().put("k", key).put("h", it)) }
                if (h != null) id = c.byHash[h] ?: 0
            }
            if (id == 0) id = c.byTitle[normTitle(g.title)] ?: 0
            if (id != 0) c.info[id]?.let { sets.put(id.toString(), it) }
            matches.put(g.id, id)   // 0 = looked, no achievements set: not looked up again until the cache is cleared
            changed = true
        }
        if (changed) { runCatching { matchFile.writeText(matches.toString()) }; runCatching { hashFile.writeText(hashes.toString()) }; runCatching { setsFile.writeText(sets.toString()) } }
    }

    /** Forget matches (after a scan changed files, they're redone for new ids only; this clears everything). */
    fun rematch() = synchronized(lock) { matchFile.delete(); setsFile.delete(); dir.listFiles { f -> f.name.startsWith("list-") }?.forEach { it.delete() } }

    // ------------------------------------------------------------------ hashing (docs.retroachievements.org › Game Identification)

    fun hash(platform: String, f: File): String? {
        if (!f.isFile) return null
        if (platform == "arcade") return md5(f.nameWithoutExtension.toByteArray())
        if (f.extension.equals("zip", true)) {
            ZipFile(f).use { z ->
                val e = z.entries().asSequence().filter { !it.isDirectory }.maxByOrNull { it.size } ?: return null
                if (e.size !in 1..MAX_HASH) return null
                return hashBytes(platform, z.getInputStream(e).use { it.readBytes() })
            }
        }
        if (f.length() !in 1..MAX_HASH) return null
        if (platform == "nds") return RandomAccessFile(f, "r").use { nds(it) }
        if (platform == "n64") return hashBytes(platform, f.readBytes())
        val head = ByteArray(minOf(128L, f.length()).toInt()).also { b -> f.inputStream().use { it.read(b) } }
        val skip = skipFor(platform, head, f.length())
        return f.inputStream().use { s -> s.skipFully(skip); md5(s) }
    }

    private fun hashBytes(platform: String, b: ByteArray): String? = when (platform) {
        "n64" -> md5(n64BigEndian(b))
        "nds" -> nds(object : Seekable { override fun read(pos: Long, len: Int): ByteArray = ByteArray(len).also { o -> if (pos < b.size) System.arraycopy(b, pos.toInt(), o, 0, minOf(len.toLong(), b.size - pos).toInt()) } })
        else -> { val s = skipFor(platform, b.copyOf(minOf(128, b.size)), b.size.toLong()).toInt(); md5(b.copyOfRange(s, b.size)) }
    }

    private fun skipFor(platform: String, h: ByteArray, size: Long): Long {
        fun starts(vararg x: Int) = h.size >= x.size && x.indices.all { h[it].toInt() and 0xff == x[it] }
        return when (platform) {
            "nes" -> if (starts(0x4E, 0x45, 0x53, 0x1A)) 16 else 0
            "fds" -> if (starts(0x46, 0x44, 0x53, 0x1A)) 16 else 0
            "lynx" -> if (starts(0x4C, 0x59, 0x4E, 0x58, 0x00)) 64 else 0
            "atari7800" -> if (h.size > 10 && h[0].toInt() == 1 && String(h, 1, 9, Charsets.US_ASCII) == "ATARI7800") 128 else 0
            "snes" -> if (size % 8192 == 512L) 512 else 0
            "pce", "supergrafx" -> if (size % 131072 == 512L) 512 else 0
            else -> 0
        }
    }

    /** .z64 is big-endian; .v64 swaps each byte pair; .n64 reverses each 4 bytes. */
    private fun n64BigEndian(b: ByteArray): ByteArray {
        if (b.isEmpty()) return b
        val first = b[0].toInt() and 0xff
        val out = b.copyOf()
        if (first == 0x37) for (i in 0 until out.size - 1 step 2) { val t = out[i]; out[i] = out[i + 1]; out[i + 1] = t }
        else if (first == 0x40) for (i in 0 until out.size - 3 step 4) { out[i] = b[i + 3]; out[i + 1] = b[i + 2]; out[i + 2] = b[i + 1]; out[i + 3] = b[i] }
        return out
    }

    private interface Seekable { fun read(pos: Long, len: Int): ByteArray }

    private fun nds(f: RandomAccessFile): String? = nds(object : Seekable {
        override fun read(pos: Long, len: Int): ByteArray = ByteArray(len).also { o -> if (pos < f.length()) { f.seek(pos); f.read(o, 0, minOf(len.toLong(), f.length() - pos).toInt()) } }
    })

    /** The 0x160-byte header, the ARM9 and ARM7 code and the 0xA00-byte icon/title block. */
    private fun nds(s: Seekable): String? {
        val hd = s.read(0, 0x160)
        fun u32(o: Int) = (hd[o].toLong() and 0xff) or ((hd[o + 1].toLong() and 0xff) shl 8) or ((hd[o + 2].toLong() and 0xff) shl 16) or ((hd[o + 3].toLong() and 0xff) shl 24)
        val arm9 = u32(0x20); val arm9n = u32(0x2C); val arm7 = u32(0x30); val arm7n = u32(0x3C); val icon = u32(0x68)
        if (arm9n + arm7n > 16L shl 20) return null
        val md = MessageDigest.getInstance("MD5")
        md.update(hd); md.update(s.read(arm9, arm9n.toInt())); md.update(s.read(arm7, arm7n.toInt()))
        if (icon != 0L) md.update(s.read(icon, 0xA00))
        return md.digest().hex()
    }

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).hex()
    private fun md5(s: InputStream): String {
        val md = MessageDigest.getInstance("MD5"); val buf = ByteArray(1 shl 16)
        while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        return md.digest().hex()
    }
    private fun InputStream.skipFully(n: Long) { var left = n; while (left > 0) { val k = skip(left); if (k <= 0) { if (read() < 0) break; left-- } else left -= k } }
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
