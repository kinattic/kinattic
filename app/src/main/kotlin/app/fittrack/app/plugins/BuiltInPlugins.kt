package app.fittrack.app.plugins

import app.fittrack.plugin.readableBy
import app.fittrack.ui.PluginUiHost
import app.fittrack.ui.PluginScreens
import app.fittrack.ui.FitColors
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Screen
import app.fittrack.app.Tab
import app.fittrack.app.ui.pluginIcons
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginOptions
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.Record
import app.fittrack.plugin.SourcePlugin
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.PluginColors
import app.fittrack.plugin.WearablePlugin
import app.fittrack.ui.ColorPair
import app.fittrack.ui.FitAccents
import app.fittrack.ui.FitIcons

/** Where a tap on a plugin leads. */
sealed interface Destination {
    data class ToTab(val tab: Tab) : Destination
    data class ToPage(val screen: Screen) : Destination
    /** The page a plugin brings itself, see [PluginPages]. */
    data class ToPluginPage(val id: String) : Destination
    /** The form on Home to log an activity by hand. */
    data object LogForm : Destination
}

/**
 * A plugin that is part of the app, as the screens need it: what its [PluginManifest] says, with the icon and colors
 * ready to draw. The app adds nothing about a plugin here; only its pages are wired up, in [PluginPages].
 */
class BuiltInPlugin(val plugin: SourcePlugin, /** The screens it draws itself. */ val screens: PluginScreens? = null) {
    private val m: PluginManifest = plugin.manifest
    private val pages = PluginPages.of(m)

    val id: String get() = m.id
    val name: String get() = m.title
    /** What goes away when it is turned off. */
    val what: String get() = m.brings
    val collects: String? get() = m.collects
    val isSport: Boolean = PluginRole.SPORT in m.roles
    val icon: ImageVector = pluginIcon(m.look.icon)
    val colors: ColorPair = colorPair(m.look.light, m.look.dark) ?: FitAccents.Accent
    val color: Color get() = colors.current
    /** Behind white text, on its start button. */
    val gradient: Brush get() = m.look.gradient?.let { (a, b) -> color(a)?.let { from -> color(b)?.let { to -> Brush.linearGradient(listOf(from, to)) } } } ?: FitColors.gradient(color)
    /** Its button in the bottom bar, which other plugins may share. */
    val tab: Tab? = m.tab?.let(::Tab)
    /** Its own page. A tab here is only shown while a plugin that opens it is on. */
    val opens: Destination = pages.opens ?: tab?.let { Destination.ToTab(it) } ?: Destination.ToPluginPage(m.id)
    /** Where to set it up as a source, when that is not its own page. */
    val setUpAt: Destination = pages.setUpAt ?: opens
    /** It works with a device or an app that can be connected, so it is among the devices of the settings. */
    val isDevice: Boolean = pages.setUpAt != null || m.roles.any { it == PluginRole.SOURCE || it == PluginRole.WEARABLE || it == PluginRole.CONTROLLER }
    /** Where its card on Home leads. */
    val cardOpens: Destination = pages.cardOpens ?: opens
    /** Draws its page, for a [Destination.ToPluginPage] or a scale on the Weigh in tab. */
    val page: (@Composable (PluginUiHost) -> Unit)? = screens?.page
    /** Every workout uses it, so it cannot be turned off during any of them. */
    val usedByWorkouts: Boolean get() = m.usedByWorkouts

    /** It knows a band: its card shows the band's day, and is on Home from the start. */
    val isBand: Boolean = plugin is WearablePlugin
    /** It reads what other apps saved, so there is no device to forget: its pages offer to disconnect it, which turns it off. */
    val disconnects: Boolean = plugin is WearablePlugin && !plugin.direct

    /** False while a card makes no sense because no band is connected: then it is not on offer either. */
    fun hasCard(app: FitTrackApp): Boolean = !isBand || app.hasBand(id)

    /** What can be set in it, for the search in the settings. Found on the page it [opens]. */
    fun options(app: FitTrackApp): PluginOptions? = if (id in app.failedPlugins) null else plugin.guarded("options", null) { options }

    companion object {
        /** In the order of the settings. Set once, when the app has created its plugins. */
        var all: List<BuiltInPlugin> = emptyList()
            private set

        internal fun start(plugins: List<SourcePlugin>, screens: List<PluginScreens>) {
            all = plugins.map { p -> BuiltInPlugin(p, screens.firstOrNull { it.pluginId == p.manifest.id }) }
            Tab.start(all.mapNotNull { it.plugin.manifest.tab })
        }

        /** Where food is logged. */
        val food: BuiltInPlugin? get() = all.firstOrNull { Metric.DIETARY_ENERGY in it.plugin.manifest.produces }

        operator fun get(id: String): BuiltInPlugin? = all.firstOrNull { it.id == id }

        /** Whether [tab] has anything to show with the plugins in [off] turned off. Home and History belong to no plugin. */
        fun isShown(tab: Tab, off: Set<String>): Boolean = all.filter { it.tab == tab }.let { owners -> owners.isEmpty() || owners.any { it.id !in off } }
    }
}

/** The icon with a name plugins use; a plain one for a name this version does not know. */
internal fun pluginIcon(name: String): ImageVector = pluginIcons[name] ?: FitIcons.Bolt

/** "#RRGGBB" for the light and the dark look, or null when one of them is not a color. */
internal fun colorPair(light: String?, dark: String?): ColorPair? {
    val l = light?.let(::color) ?: return null
    val d = dark?.let(::color) ?: return null
    return ColorPair(l, d)
}

internal fun color(hex: String): Color? = PluginColors.rgb(hex)?.let { Color(0xFF000000L or it.toLong()) }

/** What a plugin answers with the [records] there are, asked again when they or the plugin itself change. */
@Composable
internal fun <T> SourcePlugin.answer(what: String, records: List<Record>, otherwise: T, ask: SourcePlugin.(List<Record>) -> T): T {
    val change by remember(this) { guarded("changes", kotlinx.coroutines.flow.emptyFlow<Any?>()) { changes } }.collectAsStateWithLifecycle(null)
    // Only what it may read, as everywhere else (PluginManifest.reads).
    val readable = remember(this, records) { records.readableBy(manifest.id, manifest.reads) }
    return remember(this, readable, change) { guarded(what, otherwise) { ask(readable) } }
}

/** How far a plugin is set up, for its entry in the settings. */
@Composable
internal fun statusOf(app: FitTrackApp, plugin: SourcePlugin, records: List<Record>): PluginStatus =
    if (plugin.manifest.id in app.failedPlugins) failedStatus() else plugin.answer("status", records, failedStatus()) { status(it) }

/** For a plugin that could not start, see [FitTrackApp.failedPlugins]. */
internal fun failedStatus() = PluginStatus(PluginStatus.State.NEEDED, tr("Could not start. What it recorded is safe. Close the app and open it again."))
