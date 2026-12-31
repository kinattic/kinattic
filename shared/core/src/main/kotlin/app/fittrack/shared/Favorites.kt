package app.fittrack.shared

import app.fittrack.plugin.PluginSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ids of the workouts a person starred, kept in the plugin's settings (and so in backups). */
class Favorites(private val settings: PluginSettings, private val key: String = "favorites") {
    private val _ids = MutableStateFlow(settings.getString(key).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet())
    val ids: StateFlow<Set<String>> = _ids.asStateFlow()

    fun toggle(id: String) {
        _ids.value = _ids.value.let { if (id in it) it - id else it + id }
        settings.putString(key, _ids.value.joinToString("\n"))
    }
}
