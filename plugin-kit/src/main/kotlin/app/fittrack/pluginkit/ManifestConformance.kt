package app.fittrack.pluginkit

import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginRole

/**
 * What every plugin that is part of the app has to say about itself, by the same rules for names, icons and colors as
 * [PluginConformance] has for plugins that come as a file. A test runs it on the app's plugins, so the build fails
 * when one of them is missing something.
 */
object ManifestConformance {
    private val id = Regex("[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*)+")

    /** What is wrong with [plugins] as the app's list, one line each; empty when they all fit in. */
    fun problems(plugins: List<PluginManifest>): List<String> = buildList {
        plugins.groupBy { it.id }.filterValues { it.size > 1 }.keys.forEach { add("$it: the id is used twice") }
        plugins.forEach { m -> addAll(problems(m).map { "${m.id}: $it" }) }

        fun <T> shared(what: String, of: (PluginManifest) -> T?, key: (T) -> String, same: (T) -> Any?) =
            plugins.mapNotNull(of).groupBy(key).filterValues { list -> list.distinctBy(same).size > 1 }.keys.forEach { add("$what $it: plugins that share it describe it differently") }
        shared("tab", { it.tab }, { it.key }, { it })
        shared("start button", { m -> m.start?.let { m to it } }, { it.second.key }, { (m, s) -> listOf(s.title, s.widget, m.tab?.key) })
        plugins.mapNotNull { it.tab }.distinctBy { it.key }.groupBy { it.place }.filterValues { it.size > 1 }.values.forEach { t -> add("tabs ${t.joinToString { it.key }}: they want the same place") }
        plugins.mapNotNull { m -> m.start?.widget?.let { it.first to m.start!!.key } }.distinct().groupBy { it.first }.filterValues { it.size > 1 }.values.forEach { t -> add("start buttons ${t.joinToString { it.second }}: they want the same place on the widget") }
    }

    fun problems(m: PluginManifest): List<String> = buildList {
        if (!id.matches(m.id)) add("the id is not of the form \"app.example.name\"")
        fun text(what: String, value: String, most: Int) {
            if (value.isBlank()) add("$what is empty") else if (value.length > most) add("$what is longer than $most characters")
        }
        text("name", m.name, 30)
        text("title", m.title, 40)
        text("version", m.version, 20)
        text("description", m.description, 200)
        text("brings", m.brings, 160)

        if (m.roles.isEmpty()) add("it has no role")
        // A tool may have nothing to record; whoever measures or records says what.
        if (m.roles.any { it == PluginRole.SPORT || it == PluginRole.SOURCE || it == PluginRole.WEARABLE } && m.produces.isEmpty()) add("\"produces\" is empty, but a sport or source records something")
        m.collects?.let { text("collects", it, 160) }
        if (m.collects == null && m.roles.any { it != PluginRole.TOOL }) add("\"collects\" is missing: it says on Data sources what comes in")

        icon("look", m.look.icon)?.let(::add)
        PluginColors.pairs(ColorScheme(m.look.light, m.look.dark)).forEach { (look, color, card) ->
            if (PluginColors.rgb(color) == null) add("$look: \"$color\" is not a color like \"#1A2B3C\"")
            else if (PluginColors.contrast(color, card) < PluginColors.MIN_CONTRAST) add("$look: $color cannot be seen well on that theme's cards ($card)")
        }
        m.look.gradient?.toList()?.filter { PluginColors.rgb(it) == null }?.forEach { add("gradient: \"$it\" is not a color like \"#1A2B3C\"") }

        m.tab?.let { t ->
            if (!Regex("[A-Z_]+").matches(t.key)) add("tab: the key \"${t.key}\" is not in capitals")
            text("tab label", t.label, 12)
            icon("tab", t.icon)?.let(::add)
        }
        m.start?.let { s ->
            text("start button", s.title, 20)
            text("start button detail", s.detail, 30)
            s.widget?.let { text("widget button", it.second, 12) }
            if (m.tab == null) add("a start button needs a tab to lead to")
        }
    }

    private fun icon(where: String, name: String): String? = if (name in UiSpec.icons) null else "$where: there is no icon \"$name\"; use ${UiSpec.icons.joinToString()}"
}
