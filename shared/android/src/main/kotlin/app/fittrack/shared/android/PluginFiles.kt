package app.fittrack.shared.android

import android.content.Context
import android.content.SharedPreferences
import app.fittrack.plugin.DataFolder
import java.io.File

/**
 * Where a plugin that is part of the app keeps what it has: the folders it names in its
 * [app.fittrack.plugin.SourcePlugin.dataFolders], so that every backup finds them, its settings, files that stay on
 * this phone, and caches. Plugins reach the app's files and settings only through here: PluginIsolationTest fails for
 * plugin code that goes another way. The names are the ones plugins always used, so nothing saved moves.
 */
class PluginFiles(context: Context, private val pluginId: String, private val folders: () -> List<DataFolder>) {
    private val app = context.applicationContext ?: context

    /** One of the plugin's own folders, or a folder inside one ("smarttrainer/activities"). Refused for any other. */
    fun folder(path: String): File {
        val top = path.substringBefore('/')
        require(folders().any { it.name == top }) { "$pluginId does not name the folder $top among its data folders" }
        return File(app.filesDir, path)
    }

    /** Files to share with other apps, such as a GPX of a run. Android may empty it. */
    val exports: File get() = File(app.cacheDir, EXPORTS)

    /** A cache of what can be fetched again, such as lists from the web. Android may empty it. */
    fun cache(name: String): File = File(app.cacheDir, name)

    /** A file that stays with this phone and is in no backup. */
    fun local(name: String): File = File(app.noBackupFilesDir, name)

    /** The plugin's settings, which backups carry. The same ones the host hands out as [app.fittrack.plugin.PluginSettings]. */
    val settings: SharedPreferences get() = app.getSharedPreferences(prefsName(pluginId), Context.MODE_PRIVATE)

    /** Settings that stay out of backups, such as encrypted keys. [name] is never one of the plugins' settings. */
    fun secrets(name: String): SharedPreferences {
        require(!name.startsWith(PREFIX)) { "$name holds settings that backups carry" }
        return app.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    companion object {
        private const val PREFIX = "plugin."
        /** Shared with other apps through the FileProvider (res/xml/file_paths.xml). */
        const val EXPORTS = "exports"

        /** The file of a plugin's settings. */
        fun prefsName(pluginId: String) = "$PREFIX$pluginId"
    }
}
