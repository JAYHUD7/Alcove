package app.alcove

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest

/**
 * Serves images at the size they're shown: /_img/<width>/<path>. Decoding a 1080x1550 box art for a
 * 300 px tile costs ~6.7 MB of memory per image; a 300 px WebP costs ~0.4 MB. Results are cached on disk.
 */
class ImageResizer(private val cacheDir: File) {
    private val dir get() = File(cacheDir, "img").also { it.mkdirs() }

    /** blur: 0 none, -1 default strength (width / 40), else the radius in pixels of the resized image. */
    fun get(src: File, width: Int, blur: Int = 0): File? {
        if (!src.isFile) return null
        val w = width.coerceIn(48, 2048)
        val key = MessageDigest.getInstance("SHA-1").digest("${src.absolutePath}|${src.lastModified()}|$w|b$blur".toByteArray()).joinToString("") { "%02x".format(it) }
        val out = File(dir, "$key.webp")
        if (out.isFile) return out
        return synchronized(this) {
            if (out.isFile) return@synchronized out
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(src.absolutePath, bounds)
                if (bounds.outWidth <= 0) return@runCatching null
                if (bounds.outWidth <= w && blur == 0) return@runCatching src   // already small enough: serve the original
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= w) sample *= 2
                val bmp = BitmapFactory.decodeFile(src.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
                val h = (bmp.height.toLong() * w / bmp.width).toInt().coerceAtLeast(1)
                var scaled = if (bmp.width > w) Bitmap.createScaledBitmap(bmp, w, h, true).also { if (it !== bmp) bmp.recycle() } else bmp
                if (blur != 0) scaled = softened(scaled, if (blur > 0) blur else (scaled.width / 40).coerceAtLeast(2))
                val tmp = File(dir, "$key.tmp")
                tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, it) }
                scaled.recycle()
                tmp.renameTo(out); out
            }.getOrNull()
        }
    }

    /** A small image blurred and a little more saturated, done once and cached: shown full screen it looks like the
     *  live blur(…) saturate(…) filter it stands in for, at no GPU cost. Three box passes ≈ a gaussian. */
    private fun softened(src: Bitmap, r: Int): Bitmap {
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).drawBitmap(src, 0f, 0f, android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.25f) })
        })
        src.recycle()
        val px = IntArray(w * h); out.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) { boxPass(px, tmp, w, h, r, true); boxPass(tmp, px, w, h, r, false) }
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }
    /** One box-blur pass along rows (horizontal) or columns, clamping at the edges. */
    private fun boxPass(a: IntArray, b: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val n = if (horizontal) w else h; val lines = if (horizontal) h else w; val d = 2 * r + 1
        for (l in 0 until lines) {
            var sr = 0; var sg = 0; var sb = 0
            val at = { i: Int -> val k = i.coerceIn(0, n - 1); if (horizontal) l * w + k else k * w + l }
            for (i in -r..r) { val c = a[at(i)]; sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255 }
            for (i in 0 until n) {
                b[at(i)] = (0xFF shl 24) or ((sr / d) shl 16) or ((sg / d) shl 8) or (sb / d)
                val o = a[at(i - r)]; val p = a[at(i + r + 1)]
                sr += ((p shr 16) and 255) - ((o shr 16) and 255); sg += ((p shr 8) and 255) - ((o shr 8) and 255); sb += (p and 255) - (o and 255)
            }
        }
    }

    /** Keeps the cache bounded (oldest first). */
    fun trim(maxBytes: Long = 150L * 1024 * 1024) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) { if (total <= maxBytes) break; total -= f.length(); f.delete() }
    }
}
