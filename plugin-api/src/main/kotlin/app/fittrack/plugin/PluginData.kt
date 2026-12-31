package app.fittrack.plugin

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * [name] in the app's files, which belongs to one plugin; [label] says what is in it. Backups take it along, and
 * a restore checks its [files] first and names it in its report.
 *
 * Raise [format] when a change means older versions of the plugin could no longer read the files: an older app then
 * leaves the folder out of a restore and says so, instead of loading data it would misread.
 */
class DataFolder(val name: String, val label: String, val format: Int = 1, val files: List<SavedFile>)

/**
 * One kind of file a plugin saves, with the reader the plugin itself uses.
 *
 * [serializer] describes it, so a test can tell when the format changed; [read] throws for a file this version
 * can't read. [lines]: one item per line, so one bad line doesn't make the whole file unreadable.
 */
class SavedFile(
    /** Never rename it: the test that watches the formats knows the file by it. */
    val name: String,
    /** Where it is, inside the plugin's folder. */
    val path: Regex,
    val serializer: KSerializer<*>?,
    val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
    val lines: Boolean = false,
    /** For files that are not JSON: a description of the layout. */
    val layout: String? = null,
    private val readText: ((String) -> Unit)? = null,
) {
    fun read(text: String) {
        if (readText != null) return readText.invoke(text)
        if (lines) text.lineSequence().filter { it.isNotBlank() }.forEach { readLine(it) }
        else json.decodeFromString(checkNotNull(serializer), text)
    }

    fun readLine(line: String) { json.decodeFromString(checkNotNull(serializer), line) }
}

/** A copy of something for other apps, such as a ride as TCX, put into every backup under [path]. */
class ExportFile(val path: String, val text: () -> String)
