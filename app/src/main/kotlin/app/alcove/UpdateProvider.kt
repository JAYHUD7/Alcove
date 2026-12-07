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
 * Hands a downloaded update to Android's package installer (content://app.alcove.update/<file>.apk).
 * Not exported: the installer only gets a one-time read grant for the one file. Only verified update APKs in
 * cacheDir/update are ever served.
 */
class UpdateProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "app.alcove.update"
        private val NAME = Regex("Alcove-[A-Za-z0-9._-]+[.]apk")
        fun uri(f: File): Uri = Uri.parse("content://$AUTHORITY/${f.name}")
    }
    private fun file(uri: Uri): File {
        val name = uri.lastPathSegment ?: throw FileNotFoundException()
        if (!NAME.matches(name)) throw FileNotFoundException(name)
        return File(File(context!!.cacheDir, "update"), name).takeIf { it.isFile } ?: throw FileNotFoundException(name)
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read only")
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val f = file(uri)
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf(f.name, f.length())) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
