package app.fittrack.plugin

/**
 * One thing a person can set in a plugin, for the search on the settings page.
 *
 * @param label exactly as written next to it on the plugin's page: the search leads there by this text.
 * @param detail what it does, shown under the label.
 * @param words other words people may look for it with, never shown.
 * @param page where it is, if not on the page of the plugin's other options.
 */
data class PluginOption(val label: String, val detail: String = "", val words: String = "", val page: String? = null)

/** The [options] of a plugin and the name of the page or sheet they are on, such as "Gym settings". */
data class PluginOptions(val page: String, val options: List<PluginOption>)
