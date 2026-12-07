package app.alcove

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Hands ROM files to emulators as content:// URIs (what modern emulators expect).
 *   content://app.alcove.rom/<url-encoded absolute path>
 * Only files inside your configured ROM folders are served, read-only.
 */
class RomProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "app.alcove.rom"
        @Volatile var allowed: () -> List<String> = { emptyList() }

        fun uriFor(path: String): Uri = Uri.Builder().scheme("content").authority(AUTHORITY)
            .encodedPath("/" + Uri.encode(path)).build()

        private val MIME = mapOf(
            "iso" to "application/x-iso9660-image", "zip" to "application/zip", "7z" to "application/x-7z-compressed",
            "chd" to "application/octet-stream", "cue" to "application/x-cue",
        )
    }

    override fun onCreate() = true

    private fun fileFor(uri: Uri): File {
        val path = Uri.decode(uri.encodedPath?.removePrefix("/") ?: "")
        val f = File(path).canonicalFile
        val roots = allowed().map { File(it).canonicalPath }
        if (!f.isFile || roots.none { f.path == it || f.path.startsWith("$it/") }) throw FileNotFoundException(path)
        return f
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(uri: Uri): String =
        MIME[uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase() ?: ""] ?: "application/octet-stream"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val f = fileFor(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply {
            addRow(cols.map { c -> when (c) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
