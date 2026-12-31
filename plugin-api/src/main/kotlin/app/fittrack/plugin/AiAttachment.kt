package app.fittrack.plugin

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * A photo, PDF or text file the person added to an AI request, already checked and in a form every
 * provider reads. Build one with [image], [pdf] or [text].
 */
class AiAttachment private constructor(
    val kind: Kind,
    /** File name as the person knows it, also told to the AI. */
    val name: String,
    val mimeType: String,
    /** What is sent; empty for [Kind.TEXT], which travels as [text]. */
    val bytes: ByteArray,
    val text: String = "",
    /** Pixel size of an image. */
    val width: Int = 0,
    val height: Int = 0,
    /** Pages of a PDF. */
    val pages: Int = 0,
) {
    enum class Kind { IMAGE, PDF, TEXT }

    /** Size in the request, for [MAX_TOTAL_BYTES]. */
    val size: Int get() = if (kind == Kind.TEXT) text.length else bytes.size

    companion object {
        const val MAX_FILES = 5
        const val MAX_PDF_PAGES = 50
        const val MAX_PDF_BYTES = 10 * 1024 * 1024
        /** About 60 000 tokens. */
        const val MAX_TEXT_CHARS = 200_000
        /** All files of a request together; a third larger once encoded, still under every provider's limit. */
        const val MAX_TOTAL_BYTES = 14 * 1024 * 1024

        fun image(name: String, jpeg: ByteArray, width: Int, height: Int) =
            AiAttachment(Kind.IMAGE, name, "image/jpeg", jpeg, width = width, height = height)

        fun pdf(name: String, bytes: ByteArray, pages: Int) = AiAttachment(Kind.PDF, name, "application/pdf", bytes, pages = pages)

        fun text(name: String, text: String) = AiAttachment(Kind.TEXT, name, "text/plain", ByteArray(0), text = text)

        fun isPdf(bytes: ByteArray): Boolean = String(bytes, 0, minOf(bytes.size, 5), Charsets.ISO_8859_1) == "%PDF-"

        /**
         * The file as text (CSV, GPX, JSON, notes ...), or null when it is something else. UTF-8 or
         * UTF-16 with a byte order mark; anything else readable counts as Windows-1252, which is what
         * Excel writes CSV files in.
         */
        fun decodeText(bytes: ByteArray): String? {
            fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all { bytes[it] == b[it].toByte() }
            if (starts(0xFF, 0xFE) || starts(0xFE, 0xFF)) return decode(bytes, Charsets.UTF_16)
            // Control characters other than tab, line breaks and form feed mean a binary file.
            if (bytes.any { it in 0..8 || it.toInt() == 11 || it in 14..31 }) return null
            val text = decode(bytes, Charsets.UTF_8) ?: decode(bytes, Charset.forName("windows-1252"))
            return text?.removePrefix("\uFEFF")
        }

        private fun decode(bytes: ByteArray, charset: Charset): String? = try {
            charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
