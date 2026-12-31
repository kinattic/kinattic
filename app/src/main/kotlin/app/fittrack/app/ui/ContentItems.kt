package app.fittrack.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.fittrack.app.Tab
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.pluginIcon
import app.fittrack.content.BringsContent
import app.fittrack.content.ContentPack
import app.fittrack.content.ContentSection
import app.fittrack.content.LanguagePack
import app.fittrack.content.Sections
import app.fittrack.content.str
import app.fittrack.insights.ManualActivity
import app.fittrack.plugin.tr
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons

/** How the app names one section of a pack, and the tab its items show up on. */
class SectionInfo(val title: String, val icon: ImageVector, val color: Color, val tab: Tab, val section: ContentSection<*>) {
    val name: String get() = section.name

    /** Items the app can really use, so a file full of unknown things does not promise anything. */
    fun usable(pack: ContentPack): Int = section.read(pack).size

    /** Item names in the app's language. */
    fun names(pack: ContentPack): List<String> =
        pack.content[name].orEmpty().mapNotNull { o -> (o.str("name") ?: o.str("training_name") ?: o.str("title") ?: o.str("label") ?: o.str("text"))?.let(pack::text) }
}

/** Every section this version of the app understands, in the order it is listed: the app's own and those of its plugins. */
val sectionInfos: List<SectionInfo>
    get() = (
        listOf(
            SectionInfo(tr("Activities"), FitIcons.Flame, FitColors.Energy, Tab.DASHBOARD, ManualActivity.section),
            SectionInfo(tr("Languages"), FitIcons.Settings, FitColors.Accent, Tab.DASHBOARD, LanguagePack.section),
        ) + BuiltInPlugin.all.flatMap { p ->
            (p.plugin as? BringsContent)?.contentKinds.orEmpty().map { k -> SectionInfo(k.title, k.icon?.let(::pluginIcon) ?: p.icon, p.color, p.tab ?: Tab.DASHBOARD, k.section) }
        }
    ).sortedBy { Sections.all.indexOf(it.name) }

/** "17 Ride workouts · 3 Foods". */
fun contentSummary(pack: ContentPack): String =
    sectionInfos.mapNotNull { s -> s.usable(pack).takeIf { it > 0 }?.let { "$it ${s.title}" } }.joinToString(" · ")
