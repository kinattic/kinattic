package app.fittrack.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.fittrack.app.Tab
import app.fittrack.app.plugins.colorPair
import app.fittrack.app.plugins.pluginIcon
import app.fittrack.content.ContentLibrary
import app.fittrack.insights.Records
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.Formula
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PluginColors
import app.fittrack.pluginkit.PluginGuide
import app.fittrack.shared.docs.Block
import app.fittrack.pluginkit.ScreenValues
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.pluginkit.StatSpec
import app.fittrack.pluginkit.UiSpec
import app.fittrack.pluginkit.number
import app.fittrack.pluginkit.promptInfo
import app.fittrack.plugin.I18n
import app.fittrack.content.ContentPack
import app.fittrack.insights.MarkerEffects
import app.fittrack.ui.ColorPair
import app.fittrack.ui.FitAccents
import app.fittrack.ui.FitIcons
import java.time.LocalDate

/** An installed plugin of either kind, as the screens need it. */
class InstalledPlugin(val sport: SportPlugin?, val device: DevicePlugin?) {
    val pack: ContentPack = sport?.pack ?: device!!.pack
    val ui: UiSpec = sport?.spec?.ui ?: device!!.spec.ui
    val id: String = InstalledPlugins.provenanceId(pack.id)
    val label: String get() = sport?.label ?: device!!.label
    /** A band or watch, whose data shows where that of every band does. */
    val isWatch: Boolean get() = device?.isWatch == true
    val icon: ImageVector = pluginIcon(ui)
    val colors: ColorPair = pluginColors(ui)
    val color: Color get() = colors.current
    /** Text and icons on something filled with [color]: black or white, whichever is easier to read. */
    val onColor: Color get() = color.let { if (PluginColors.contrast(it.hex(), "#000000") >= PluginColors.contrast(it.hex(), "#FFFFFF")) Color.Black else Color.White }

    /** Its part of the user guide; empty for a plugin from before they had one. */
    val guide: List<Block> get() = (sport?.spec?.guide ?: device?.spec?.guide)?.let { PluginGuide.blocks(pack.id, label, it) }.orEmpty()

    /** Its bottom bar button, if it asks for one. */
    val tab: Tab? = ui.tab?.let { Tab(id, pack.text(it.label), icon) }

    /** Its sessions, newest first. */
    fun sessions(records: List<Record>): List<SessionRecord> =
        records.filterIsInstance<SessionRecord>().filter { it.provenance.pluginId == id }.sortedByDescending { it.startEpochMs }

    /** Everything its cards can show. [records] must be live ones. */
    fun values(records: List<Record>, settings: Map<String, String>, nowMs: Long = System.currentTimeMillis()): Map<String, Double> {
        val answers = ui.settings.mapNotNull { s -> (settings[s.key]?.let(s::number) ?: s.number(s.default))?.let { s.key to it } }
        val own = if (sport != null) ScreenValues.ofSport(sessions(records), nowMs)
        else ScreenValues.ofDevice(device!!.readings(records), todayKcal(records) ?: 0.0, device.spec.marker?.normal ?: 0.0, nowMs)
        return own + answers
    }

    /** What today's readings do to today's burn; null without a profile and a weight, or for a sport. */
    fun todayKcal(records: List<Record>): Double? {
        val p = device ?: return null
        val profile = Records.latestProfile(records) ?: return null
        val weight = Records.weighIns(records).lastOrNull()?.value ?: return null
        return MarkerEffects(records, plugins = listOf(p)).kcalOn(LocalDate.now(), profile, weight)
    }

    /** What it can attach to an AI request; null for a controller, which records nothing. */
    val promptInfo: PromptInfo? get() = sport?.promptInfo() ?: device!!.promptInfo { records, _ -> todayKcal(records) ?: 0.0 }

    companion object {
        /** Plugins that are on, or [all] of them. One that this version cannot read is left out. */
        fun list(all: Boolean = false): List<InstalledPlugin> =
            (if (all) InstalledPlugins.sports.installed else InstalledPlugins.sports.items).map { InstalledPlugin(it, null) } +
                (if (all) InstalledPlugins.devices.installed else InstalledPlugins.devices.items).map { InstalledPlugin(null, it) }
    }
}

/** "3", "36.8", or a dash when there is nothing to show yet. */
internal fun StatSpec.show(values: Map<String, Double>): String =
    Formula.parse(value).evaluate(values)?.let { String.format(I18n.locale, "%.${decimals}f", it) } ?: "–"

/** The plugins that are on, following every install, switch and delete. */
@Composable
internal fun installedPlugins(): List<InstalledPlugin> {
    val content by ContentLibrary.state.collectAsState()
    return remember(content) { InstalledPlugin.list() }
}

/** Icon names a plugin can use, see UiSpec.icons. */
internal val pluginIcons: Map<String, ImageVector> = mapOf(
    "bike" to FitIcons.Bike, "dumbbell" to FitIcons.Dumbbell, "food" to FitIcons.Food, "flame" to FitIcons.Flame, "scale" to FitIcons.Scale,
    "heart" to FitIcons.Heart, "bolt" to FitIcons.Bolt, "moon" to FitIcons.Moon, "steps" to FitIcons.Steps, "watch" to FitIcons.Watch,
    "clock" to FitIcons.Clock, "sparkle" to FitIcons.Sparkle, "run" to FitIcons.Run, "route" to FitIcons.Route, "star" to FitIcons.Star,
)

/** The color names of plugins made before they brought colors of their own, see UiSpec.color. */
internal val namedColors: Map<String, ColorPair> = mapOf(
    "blue" to FitAccents.Accent, "orange" to FitAccents.Energy, "indigo" to FitAccents.Cycling, "pink" to FitAccents.Strength, "green" to FitAccents.Nutrition,
    "cyan" to FitAccents.Weight, "yellow" to FitAccents.Warning, "purple" to FitAccents.Planner, "magenta" to FitAccents.Vitals, "lime" to FitAccents.Running,
)

private fun pluginColors(ui: UiSpec): ColorPair {
    return colorPair(ui.colors?.light, ui.colors?.dark) ?: namedColors[ui.color] ?: FitAccents.Energy
}

private fun Color.hex() = "#%06X".format(toArgb() and 0xFFFFFF)

/** The plugin's own path, drawn like the app's icons; anything unusable falls back to a plain one. */
internal fun pluginIcon(ui: UiSpec): ImageVector {
    ui.icon?.let { return pluginIcon(it) }
    val nodes = runCatching { addPathNodes(ui.iconPath) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return FitIcons.Bolt
    return ImageVector.Builder("plugin", 24.dp, 24.dp, 24f, 24f)
        .addPath(nodes, stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        .build()
}

/** Answers to plugins' settings, and whether their tab is wanted. Kept in each plugin's own prefs, so backups carry them. */
class PluginAnswers(private val settings: (provenanceId: String) -> app.fittrack.plugin.PluginSettings, private val onChange: (provenanceId: String) -> Unit = {}) {
    private val _version = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Changes with every answer, so screens and totals follow. */
    val version: kotlinx.coroutines.flow.StateFlow<Int> get() = _version

    fun of(provenanceId: String, keys: List<String>): Map<String, String> {
        val s = settings(provenanceId)
        return keys.mapNotNull { k -> s.getString("setting.$k")?.let { k to it } }.toMap()
    }

    fun set(provenanceId: String, key: String, value: String) { settings(provenanceId).putString("setting.$key", value); _version.value++; onChange(provenanceId) }

    fun showsTab(provenanceId: String) = settings(provenanceId).getString("show.tab") != "0"
    fun setTab(provenanceId: String, on: Boolean) { settings(provenanceId).putString("show.tab", if (on) "1" else "0"); _version.value++ }
}
