package app.fittrack.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import app.fittrack.plugin.AiAttachment
import app.fittrack.plugin.tr
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** Why a file can't be attached, in words for the person. */
class AttachmentException(message: String) : IOException(message)

/** Reads picked photos and files into [AiAttachment]s. Blocking: call it off the main thread. */
object AttachmentLoader {
    /** Long edge of photos as sent: small print on a label stays readable, and the request stays cheap. */
    const val MAX_EDGE = 1568

    /** Photos straight from a camera can be this big; they are scaled down before sending. */
    private const val MAX_READ_BYTES = 40 * 1024 * 1024

    private fun dir(context: Context) = File(context.cacheDir, "attachments").apply { mkdirs() }

    /** An empty file for the camera app to write into, removing what earlier photos left behind. */
    fun newPhotoFile(context: Context): File {
        val dir = dir(context)
        dir.listFiles()?.forEach { it.delete() }
        return File(dir, "photo-${UUID.randomUUID()}.jpg")
    }

    fun photoUri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)

    /** @throws AttachmentException with a message for the person. */
    fun load(context: Context, uri: Uri): AiAttachment {
        val name = nameOf(context, uri)
        val mime = context.contentResolver.getType(uri).orEmpty()
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { readCapped(it, name) }
        } catch (e: AttachmentException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: throw AttachmentException(tr("Could not open {0}.", name))
        return fromBytes(context, name, mime, bytes)
    }

    fun loadPhoto(file: File): AiAttachment = image(tr("Photo") + ".jpg", file.readBytes())

    internal fun fromBytes(context: Context, name: String, mime: String, bytes: ByteArray): AiAttachment {
        if (bytes.isEmpty()) throw AttachmentException(tr("{0} is empty.", name))
        if (AiAttachment.isPdf(bytes)) return pdf(context, name, bytes)
        if (mime.startsWith("image/") && mime != "image/svg+xml") return image(name, bytes)
        val text = AiAttachment.decodeText(bytes)
        if (text == null) {
            // Some file managers don't say that a file is a picture.
            if (mime.isEmpty() || mime == "application/octet-stream") runCatching { image(name, bytes) }.getOrNull()?.let { return it }
            throw AttachmentException(tr("{0} can't be read. Attach a photo, a PDF or a text file (for Word or Excel, save it as PDF or CSV first).", name))
        }
        if (text.isBlank()) throw AttachmentException(tr("{0} is empty.", name))
        if (text.length > AiAttachment.MAX_TEXT_CHARS) {
            throw AttachmentException(tr("{0} is too long: text files can have up to {1} characters.", name, AiAttachment.MAX_TEXT_CHARS))
        }
        return AiAttachment.text(name, text)
    }

    private fun readCapped(input: java.io.InputStream, name: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > MAX_READ_BYTES) throw AttachmentException(tr("{0} is too big.", name))
        }
    }

    private fun nameOf(context: Context, uri: Uri): String {
        val shown = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return (shown ?: uri.lastPathSegment?.substringAfterLast('/')).orEmpty().ifBlank { tr("File") }.take(120)
    }

    private fun pdf(context: Context, name: String, bytes: ByteArray): AiAttachment {
        if (bytes.size > AiAttachment.MAX_PDF_BYTES) {
            throw AttachmentException(tr("{0} is too big: PDFs can have up to {1} MB.", name, AiAttachment.MAX_PDF_BYTES / (1024 * 1024)))
        }
        val copy = File(dir(context), "pages-${UUID.randomUUID()}.pdf")
        val pages = try {
            copy.writeBytes(bytes)
            ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
        } catch (_: SecurityException) {
            throw AttachmentException(tr("{0} is protected with a password.", name))
        } catch (_: IOException) {
            throw AttachmentException(tr("Could not open {0}.", name))
        } finally {
            copy.delete()
        }
        if (pages > AiAttachment.MAX_PDF_PAGES) {
            throw AttachmentException(tr("{0} has {1} pages; PDFs can have up to {2}.", name, pages, AiAttachment.MAX_PDF_PAGES))
        }
        return AiAttachment.pdf(name, bytes, pages)
    }

    /** Any picture Android can open (HEIC too) as an upright, scaled JPEG, without the location a camera stores in it. */
    private fun image(name: String, bytes: ByteArray): AiAttachment {
        val bitmap = try {
            if (Build.VERSION.SDK_INT >= 28) decode(bytes) else decodeOld(bytes)
        } catch (_: Exception) {
            null
        } ?: throw AttachmentException(tr("Could not open {0}.", name))
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return AiAttachment.image(name, out.toByteArray(), bitmap.width, bitmap.height)
    }

    @RequiresApi(28)
    private fun decode(bytes: ByteArray): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = MAX_EDGE.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
            }
        }

    /** Android 8: no ImageDecoder, so scaling and the camera's rotation are done here. */
    private fun decodeOld(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val degrees = runCatching {
            when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        val scale = (MAX_EDGE.toFloat() / max(raw.width, raw.height)).coerceAtMost(1f)
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postScale(scale, scale); postRotate(degrees) }, true)
    }
}
