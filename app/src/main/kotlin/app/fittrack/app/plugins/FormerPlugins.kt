package app.fittrack.app.plugins

import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * A plugin that was part of the app and now comes as a file. The file keeps the id, the folder and the names of the
 * records it had, so everything goes on where it stopped once the file is installed.
 */
class FormerPlugin(
    /** Of the file that took its place. */
    val packId: String,
    val name: String,
    /** Where its data is, in the app's files. */
    val folder: String,
    /** How the ids of its records begin. */
    val recordPrefix: String,
    /** Turns the settings it had into those of the file. Does nothing the second time. */
    val adopt: (PluginSettings) -> Unit,
) {
    val id: String get() = InstalledPlugins.provenanceId(packId)
}

object FormerPlugins {
    val all: List<FormerPlugin> by lazy { listOf(FormerPlugin("huawei-band", tr("Huawei band"), "huaweiband", "hb-", ::adoptBand)) }

    operator fun get(provenanceId: String): FormerPlugin? = all.firstOrNull { it.id == provenanceId }

    /** Those with a device still paired whose file is not installed: until it is, nothing new comes in. */
    fun missing(installedPacks: Set<String>, settings: (provenanceId: String) -> PluginSettings): List<FormerPlugin> =
        all.filter { it.packId !in installedPacks && settings(it.id).getString(Watch.KEY_PAIRED) != null }

    /** The address, the last sync and the time of pairing are already where a watch keeps them. */
    private fun adoptBand(s: PluginSettings) {
        val keys = s.getString("keys") ?: return
        // Only what is really a key: with anything else the band pairs anew.
        if (s.getString(Watch.KEY_MEMORY) == null && runCatching { Json.parseToJsonElement(keys).jsonObject }.isSuccess) {
            val oxygen = s.getString("oxygenAnswer")
            s.putString(Watch.KEY_MEMORY, DeviceMemory.encode(listOfNotNull("keys" to keys, s.getString("known")?.let { "known" to "1" }, oxygen?.let { "oxygen" to it }).toMap()))
        }
        s.getString("autoHeartRate")?.toIntOrNull()?.let { listOf("off", "intervals", "always").getOrNull(it) }?.let { s.putString("setting.dayHeartRate", it) }
        if (s.getString("autoOxygen") == "1") s.putString("setting.autoOxygen", "on")
        listOf("keys", "known", "oxygenAnswer", "autoHeartRate", "autoOxygen").forEach { s.putString(it, null) }
    }
}
