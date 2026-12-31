package app.fittrack.shared

import app.fittrack.plugin.readTextOrNull
import app.fittrack.plugin.writeSafely
import java.io.File

/** One JSON file. Damaged or missing reads as null, and a crash while writing keeps the old one. */
class JsonFile<T : Any>(private val file: File, private val encode: (T) -> String, private val decode: (String) -> T) {
    fun read(): T? = file.readTextOrNull()?.let { runCatching { decode(it) }.getOrNull() }

    @Synchronized
    fun write(value: T?) { if (value == null) file.delete() else file.writeSafely(encode(value)) }
}

/** Finished workouts on disk, one JSON file each, named by id. A damaged file never hides the others. */
class JsonFolder<T : Any>(
    private val dir: File,
    private val id: (T) -> String,
    private val startMs: (T) -> Long,
    private val encode: (T) -> String,
    private val decode: (String) -> T,
) {
    init { dir.mkdirs() }

    fun file(id: String) = File(dir, "$id.json")

    /** Newest first. */
    fun all(): List<T> = dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull(::read).sortedByDescending(startMs)

    fun get(id: String): T? = read(file(id))
    fun has(id: String): Boolean = file(id).exists()

    @Synchronized
    fun save(item: T) = file(id(item)).writeSafely(encode(item))

    fun delete(id: String) { file(id).delete() }

    private fun read(f: File): T? = f.readTextOrNull()?.let { runCatching { decode(it) }.getOrNull() }
}
