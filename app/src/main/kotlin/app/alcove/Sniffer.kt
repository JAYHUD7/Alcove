package app.alcove

import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.zip.Inflater
import java.util.zip.ZipFile

/**
 * Works out which system a game file belongs to from its contents, for extensions several systems share
 * (.iso .chd .cue .bin .zip …), so games are found wherever they live, whatever the folder is called.
 * Reads a few KB per file. Returns a platform id, or null when it can't tell (the file is then left to
 * folder names, as before) — never a guess that could send a game to the wrong emulator.
 */
object Sniffer {

    /** [ext] lower-case; [allowed] = platforms that use this extension (an answer outside it is ignored). */
    fun identify(f: File, ext: String, allowed: Set<String>, uniqueExt: Map<String, String>): String? =
        runCatching { sniff(f, ext, uniqueExt) }.getOrNull()?.takeIf { it in allowed }

    private fun sniff(f: File, ext: String, uniqueExt: Map<String, String>): String? = when (ext) {
        "iso", "gcm", "img", "bin", "mdf" -> disc(f) ?: if (ext == "bin") cartridge(f) else null
        "gcz" -> RandomAccessFile(f, "r").use { r ->
            if (r.leInt(0) != 0xB10BC001.toInt()) null else if (r.leInt(4) == 1) "wii" else "gc" }
        "rvz", "wia" -> RandomAccessFile(f, "r").use { r ->
            when (r.beInt(0x48)) { 1 -> "gc"; 2 -> "wii"; else -> null } }
        "ciso" -> RandomAccessFile(f, "r").use { r -> nintendo(r, 0x8000) }
        "cso" -> cso(f)
        "pbp" -> RandomAccessFile(f, "r").use { r ->
            val psar = r.leInt(0x24).toLong()
            val m = r.str(psar, 12)
            if (m.startsWith("PSISOIMG") || m.startsWith("PSTITLEIMG")) "psx" else "psp" }
        "cue", "gdi" -> sheet(f)
        "ccd" -> File(f.parentFile, f.nameWithoutExtension + ".img").takeIf { it.isFile }?.let { disc(it) }
        "mds" -> File(f.parentFile, f.nameWithoutExtension + ".mdf").takeIf { it.isFile }?.let { disc(it) }
        "m3u" -> f.readLines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?.let { File(f.parentFile, it) }?.takeIf { it.isFile }?.let { sniff(it, it.extension.lowercase(Locale.ROOT), uniqueExt) }
        "chd" -> chd(f)
        "exe" -> RandomAccessFile(f, "r").use { r -> if (r.str(0, 8) == "PS-X EXE") "psx" else if (r.str(0, 2) == "MZ") "dos" else null }
        "elf" -> RandomAccessFile(f, "r").use { r -> if (r.str(1, 3) == "ELF" && r.beShort(0x12) == 20) "gc" else null }   // PowerPC
        "zip" -> zip(f, uniqueExt)
        else -> null
    }

    // ------------------------------------------------------------------ discs

    /** A disc image, 2048-byte sectors or raw 2352 (with sync header). */
    private fun disc(f: File): String? = RandomAccessFile(f, "r").use { r ->
        nintendo(r, 0)?.let { return it }
        val raw = r.length() >= 2352 && r.bytes(0, 12).contentEquals(SYNC)
        val sec = if (raw) 2352L else 2048L
        val off = if (raw) (if (r.bytes(15, 1)[0].toInt() == 2) 24L else 16L) else 0L   // mode 2 has an 8-byte subheader
        val s0 = r.str(off, 256)
        when {
            s0.startsWith("SEGA SEGASATURN") -> return "saturn"
            s0.startsWith("SEGADISCSYSTEM") || s0.startsWith("SEGA SEGA CD") || s0.startsWith("SEGA MEGA CD") -> return "segacd"
            s0.startsWith("SEGA SEGAKATANA") -> return "dreamcast"
            r.bytes(off, 7).contentEquals(OPERA) -> return "3do"
        }
        if (r.str(off + sec, 0x400).contains("PC Engine CD-ROM SYSTEM")) return "pcecd"
        val pvd = off + 16 * sec
        if (r.str(pvd + 1, 5) != "CD001") return null
        val system = r.str(pvd + 8, 32).trim()
        if (system.startsWith("PSP GAME")) return "psp"
        // ISO 9660: look in the root directory for the boot file
        val rootLba = r.leInt(pvd + 156 + 2).toLong(); val rootLen = r.leInt(pvd + 156 + 10).coerceIn(0, 16 * 2048)
        val dir = ByteArray(rootLen).also { readSectors(r, rootLba, sec, off, it) }
        val files = dirEntries(dir)
        files["SYSTEM.CNF"]?.let { (lba, len) ->
            val cnf = ByteArray(len.coerceIn(0, 2048)).also { readSectors(r, lba, sec, off, it) }.toString(Charsets.ISO_8859_1)
            return if (cnf.contains("BOOT2")) "ps2" else if (cnf.contains("BOOT")) "psx" else null
        }
        if ("IPL.TXT" in files) return "neocd"
        if (system.startsWith("PLAYSTATION")) return if (r.length() > 900L * 1024 * 1024) "ps2" else "psx"
        null
    }

    /** GameCube / Wii disc header magic, at [base]. */
    private fun nintendo(r: RandomAccessFile, base: Long): String? {
        if (r.length() < base + 0x20) return null
        return when {
            r.beInt(base + 0x1C) == 0xC2339F3D.toInt() -> "gc"
            r.beInt(base + 0x18) == 0x5D1C9EA3 -> "wii"
            else -> null
        }
    }

    /** CUE/GDI sheet: identify the first data track's file. A first track of audio means PC Engine CD or Neo Geo CD. */
    private fun sheet(f: File): String? {
        val lines = f.readLines()
        if (f.extension.equals("gdi", true)) return "dreamcast"
        val firstTrack = lines.firstOrNull { it.trim().startsWith("TRACK", true) }?.uppercase(Locale.ROOT) ?: return null
        val files = lines.mapNotNull { Regex("""FILE\s+"([^"]+)"""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)
            ?: Regex("""FILE\s+(\S+)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
            .map { File(f.parentFile, it) }.filter { it.isFile }
        for (bin in files.take(3)) disc(bin)?.let { return it }
        // PC Engine CD keeps its boot sector in track 2 (track 1 is a "don't play this in a CD player" warning)
        if ("AUDIO" in firstTrack) for (bin in files.drop(1).take(2)) RandomAccessFile(bin, "r").use { r ->
            val raw = r.bytes(0, 12).contentEquals(SYNC); val sec = if (raw) 2352L else 2048L; val off = if (raw) 16L else 0L
            if (r.str(off + sec, 0x400).contains("PC Engine CD-ROM SYSTEM")) return "pcecd"
        }
        return null
    }

    /** CSO (PSP / PS2 compressed ISO): inflate the sector holding the volume descriptor. */
    private fun cso(f: File): String? = RandomAccessFile(f, "r").use { r ->
        if (r.str(0, 4) != "CISO") return null
        val total = r.leLong(8); val block = r.leInt(16); val align = r.bytes(21, 1)[0].toInt() and 0xFF
        if (block <= 0 || total <= 0) return null
        fun sector(lba: Long): ByteArray? {
            val bi = (lba * 2048 / block).toInt()
            val a = r.leInt(0x18 + 4L * bi).toLong() and 0xFFFFFFFFL; val b = r.leInt(0x18 + 4L * (bi + 1)).toLong() and 0xFFFFFFFFL
            val plain = a and 0x80000000L != 0L
            val start = (a and 0x7FFFFFFFL) shl align; val end = (b and 0x7FFFFFFFL) shl align
            val data = r.bytes(start, (end - start).toInt().coerceIn(0, block + 64))
            val out = if (plain) data else ByteArray(block).also { o -> Inflater(true).run { setInput(data); inflate(o); end() } }
            val within = ((lba * 2048) % block).toInt()
            return out.copyOfRange(within, (within + 2048).coerceAtMost(out.size))
        }
        val pvd = sector(16) ?: return null
        if (String(pvd, 1, 5, Charsets.ISO_8859_1) != "CD001") return null
        if (String(pvd, 8, 32, Charsets.ISO_8859_1).startsWith("PSP GAME")) "psp" else "ps2"
    }

    /** CHD: its (uncompressed) metadata says GD-ROM, DVD or CD; the CD's first track type narrows it. */
    private fun chd(f: File): String? = RandomAccessFile(f, "r").use { r ->
        if (r.str(0, 8) != "MComprHD" || r.beInt(12) != 5) return null
        var meta = r.beLong(48); var tracks = 0; var first: String? = null; var n = 0
        while (meta != 0L && n++ < 200) {
            val tag = r.str(meta, 4); val len = r.beInt(meta + 4) and 0xFFFFFF; val next = r.beLong(meta + 8)
            when (tag) {
                "CHGD" -> return "dreamcast"
                "DVD " -> return "ps2"          // chdman createdvd: PS2 by far (PSP images are almost always ISO/CSO)
                "CHT2", "CHTR", "CHCD" -> { tracks++; if (first == null) first = r.str(meta + 16, len.coerceAtMost(200)) }
            }
            meta = next
        }
        val t = first ?: return null
        when {
            "TYPE:AUDIO" in t -> "pcecd"
            "TYPE:MODE2" in t -> "psx"
            else -> null                     // MODE1 data: Saturn, Sega CD, 3DO, Neo Geo CD all look alike here
        }
    }

    /** A .bin that isn't a disc: Mega Drive / Genesis cartridges carry "SEGA" in their header. */
    private fun cartridge(f: File): String? = RandomAccessFile(f, "r").use { r ->
        if (r.length() < 0x200) null else if (r.str(0x100, 16).let { it.startsWith("SEGA") || it.startsWith(" SEGA") }) "genesis" else null
    }

    /** A .zip holding one kind of cartridge (game.sfc inside game.zip): that system. */
    private fun zip(f: File, uniqueExt: Map<String, String>): String? = ZipFile(f).use { z ->
        val kinds = z.entries().asSequence().take(64).filter { !it.isDirectory }
            .mapNotNull { uniqueExt[it.name.substringAfterLast('.', "").lowercase(Locale.ROOT)] }.toSet()
        kinds.singleOrNull()
    }

    // ------------------------------------------------------------------ helpers

    private val SYNC = byteArrayOf(0, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, 0)
    private val OPERA = byteArrayOf(1, 0x5A, 0x5A, 0x5A, 0x5A, 0x5A, 1)

    private fun readSectors(r: RandomAccessFile, lba: Long, sec: Long, off: Long, into: ByteArray) {
        var done = 0; var l = lba
        while (done < into.size) {
            val n = minOf(2048, into.size - done)
            r.seek(l * sec + off); r.readFully(into, done, n); done += n; l++
        }
    }

    /** name → (lba, length) for an ISO 9660 directory. */
    private fun dirEntries(d: ByteArray): Map<String, Pair<Long, Int>> {
        val out = HashMap<String, Pair<Long, Int>>(); var i = 0
        while (i < d.size) {
            val len = d[i].toInt() and 0xFF
            if (len == 0) { i = (i / 2048 + 1) * 2048; continue }
            if (i + 33 > d.size) break
            val nl = d[i + 32].toInt() and 0xFF
            if (i + 33 + nl > d.size) break
            val name = String(d, i + 33, nl, Charsets.ISO_8859_1).substringBefore(';').uppercase(Locale.ROOT)
            val lba = (d[i + 2].toLong() and 0xFF) or ((d[i + 3].toLong() and 0xFF) shl 8) or ((d[i + 4].toLong() and 0xFF) shl 16) or ((d[i + 5].toLong() and 0xFF) shl 24)
            val size = (d[i + 10].toInt() and 0xFF) or ((d[i + 11].toInt() and 0xFF) shl 8) or ((d[i + 12].toInt() and 0xFF) shl 16) or ((d[i + 13].toInt() and 0xFF) shl 24)
            out[name] = lba to size
            i += len
        }
        return out
    }

    private fun RandomAccessFile.bytes(at: Long, n: Int): ByteArray {
        if (at < 0 || at >= length()) return ByteArray(0)
        val b = ByteArray(minOf(n.toLong(), length() - at).toInt()); seek(at); readFully(b); return b
    }
    private fun RandomAccessFile.str(at: Long, n: Int) = String(bytes(at, n), Charsets.ISO_8859_1)
    private fun RandomAccessFile.beInt(at: Long): Int { val b = bytes(at, 4); if (b.size < 4) return 0
        return ((b[0].toInt() and 0xFF) shl 24) or ((b[1].toInt() and 0xFF) shl 16) or ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF) }
    private fun RandomAccessFile.leInt(at: Long): Int { val b = bytes(at, 4); if (b.size < 4) return 0
        return ((b[3].toInt() and 0xFF) shl 24) or ((b[2].toInt() and 0xFF) shl 16) or ((b[1].toInt() and 0xFF) shl 8) or (b[0].toInt() and 0xFF) }
    private fun RandomAccessFile.beShort(at: Long): Int { val b = bytes(at, 2); return if (b.size < 2) 0 else ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF) }
    private fun RandomAccessFile.beLong(at: Long): Long = (beInt(at).toLong() shl 32) or (beInt(at + 4).toLong() and 0xFFFFFFFFL)
    private fun RandomAccessFile.leLong(at: Long): Long = (leInt(at).toLong() and 0xFFFFFFFFL) or (leInt(at + 4).toLong() shl 32)
}
