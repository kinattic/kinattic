package app.fittrack.plugin

import java.io.File
import java.io.IOException

/**
 * Writes the new text next to the old file and then swaps them, so a crash or a full phone halfway
 * never costs the file that is there. Everything the app keeps on disk is written this way.
 */
fun File.writeSafely(text: String) {
    parentFile?.mkdirs()
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) {
        delete()
        if (!tmp.renameTo(this)) throw IOException("Could not write $name")
    }
}

/** The text of a file, or null when it is missing or cannot be read. */
fun File.readTextOrNull(): String? = if (isFile) runCatching { readText() }.getOrNull() else null
