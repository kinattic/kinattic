package app.fittrack.app

import app.fittrack.app.ui.sectionInfos
import app.fittrack.content.ContentSection
import app.fittrack.plugin.Record
import app.fittrack.plugin.SavedFile
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.LiveState
import kotlinx.serialization.json.Json

/**
 * Every kind of file the app keeps in its private storage, with the reader the app itself uses. The app
 * has two of its own; the others are what each plugin says it saves (see [app.fittrack.plugin.DataFolder]).
 * The backup uses this list to check each file before a restore and to report the ones this
 * version can't read, and BackupFormatsTest uses it to catch a format change made without raising
 * the version of its area.
 *
 * Paths are relative to filesDir.
 */
object BackupFormats {
    /** [file], which is in the data area [area]: a plugin's folder, or a file of the app's own. */
    class Format(val area: String, val file: SavedFile) {
        val name get() = file.name
        val serializer get() = file.serializer
        val json get() = file.json
        val lines get() = file.lines
        val layout get() = file.layout

        fun read(text: String) = file.read(text)
        fun readLine(line: String) = file.readLine(line)
        fun matches(relativePath: String) = file.path.matches(if (relativePath == area) area else relativePath.removePrefix("$area/")) && (relativePath == area || relativePath.startsWith("$area/"))
    }

    private val own = listOf(
        Format("records.jsonl", SavedFile("record", Regex("records\\.jsonl"), Record.serializer(), lines = true)),
        Format("live-sport.json", SavedFile("plugin sport in progress", Regex("live-sport\\.json"), LiveState.serializer(), Json { ignoreUnknownKeys = true })),
    )

    val all: List<Format> get() = own + Backup.pluginFolders.flatMap { folder -> folder.files.map { Format(folder.name, it) } }

    /** Files checked by their own rules elsewhere: installed packs carry their own versions. */
    private val elsewhere = Regex("content/.*")

    fun of(relativePath: String): Format? = all.firstOrNull { it.matches(relativePath) }

    fun checkedElsewhere(relativePath: String) = elsewhere.matches(relativePath)

    /** How each content pack section is read, to find items in a pack this version can't use. */
    val sections: Map<String, ContentSection<*>> by lazy {
        (sectionInfos.map { it.section } + InstalledPlugins.sports + InstalledPlugins.devices).associateBy { it.name }
    }
}
