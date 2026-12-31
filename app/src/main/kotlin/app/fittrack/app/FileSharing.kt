package app.fittrack.app

import android.content.Context
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import app.fittrack.content.ContentException
import app.fittrack.content.ContentPack
import app.fittrack.content.ShareFile
import app.fittrack.plugin.tr
import java.io.ByteArrayOutputStream
import java.io.File

/** Files leaving the app through the share sheet, and content files coming in. */
class FileSharing(private val context: Context) {
    private fun send(file: File, type: String, subject: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            this.type = type
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, title))
    }

    fun tcx(file: File, name: String) = send(file, "application/vnd.garmin.tcx+xml", name, tr("Export ride (TCX)"))

    fun gpx(file: File, name: String, title: String) = send(file, "application/gpx+xml", name, title)

    /** Sends workouts, exercises, plans... as a .fittrack file. */
    fun content(build: () -> ContentPack) {
        runCatching {
            val pack = build()
            val name = pack.text(pack.name)
            val file = File(File(context.cacheDir, "exports/share").apply { deleteRecursively(); mkdirs() }, ShareFile.fileName(name))
            file.writeText(ContentPack.encode(pack))
            // Messengers pass unknown files on untouched with this type.
            send(file, "application/octet-stream", name, tr("Share {0}", name))
        }.onFailure { context.toast((it as? ContentException)?.message ?: tr("This item cannot be shared.")) }
    }

    fun readContentFile(uri: Uri): ContentPack {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > ContentPack.MAX_BYTES) throw ContentException(tr("This is not a KinAttic content file."))
                }
                out.toByteArray()
            }
        }.getOrElse { throw it as? ContentException ?: ContentException(tr("Could not read the file")) }
        return ContentPack.parse(bytes.decodeToString())
    }

    /** An example file from the user guide, copied out of the app's assets so it opens like a shared one. */
    fun docFile(asset: String): Uri {
        val file = File(File(context.cacheDir, "docs-files").apply { mkdirs() }, asset.substringAfterLast('/'))
        context.assets.open(asset).use { input -> file.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(file)
    }
}

internal fun Context.toast(text: String, length: Int = Toast.LENGTH_LONG) = Toast.makeText(this, text, length).show()
