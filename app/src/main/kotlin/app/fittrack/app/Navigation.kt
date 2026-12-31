package app.fittrack.app

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import app.fittrack.app.plugins.Destination
import app.fittrack.app.plugins.pluginIcon
import app.fittrack.insights.History
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.tr
import app.fittrack.ui.EditorState
import app.fittrack.ui.FitIcons

enum class Screen { HOME, DEVICES, HISTORY, PLUGIN_PAGE, SETTINGS, LOOK, PAIR_DEVICE, BACKUP, BODY, PLUGINS, HOME_CARDS, INSTALLED_PLUGIN, DOCS, DATA, DATA_DAY }

/** Pages that open on top of unfinished work instead of replacing it. */
enum class Over { AI_SETTINGS, BAND, EDITOR, WORKOUT }

/** Somewhere in the app that back can return to: a full-screen page or, for HOME, one of the tabs. */
data class Place(val screen: Screen, val tab: Tab, val plugin: String = "") {
    /** Names the page's saved scroll position. */
    val key get() = "$screen:$plugin"
}

/** A button of the bottom bar. Home and History are the app's own, the others are brought by plugins: a built-in one names it in its manifest, an installed one in its file, by its id. */
class Tab(val name: String, val label: String, val icon: ImageVector) {
    constructor(place: TabPlace) : this(place.key, place.label, pluginIcon(place.icon))

    /** Place among [entries], -1 for that of an installed plugin. */
    val ordinal: Int get() = entries.indexOf(this)

    // By name, so a plugin's tab stays the same tab when its file is read again.
    override fun equals(other: Any?) = other is Tab && other.name == name
    override fun hashCode() = name.hashCode()
    override fun toString() = name

    companion object {
        val DASHBOARD = Tab("DASHBOARD", tr("Home"), FitIcons.Home)
        val HISTORY = Tab("HISTORY", tr("History"), FitIcons.History)

        /** Home, History and the tabs of the built-in plugins, in the order they start in. */
        var entries: List<Tab> = listOf(DASHBOARD, HISTORY)
            private set

        /** The tabs the built-in plugins name; those with the same key are one. */
        internal fun start(places: List<TabPlace>) {
            val own = places.distinctBy { it.key }.sortedBy { it.place }
            entries = listOf(DASHBOARD) + own.filter { it.place < TabPlace.HISTORY }.map(::Tab) + HISTORY + own.filter { it.place > TabPlace.HISTORY }.map(::Tab)
        }
    }
}

/**
 * Where in the app the person is and how back returns from there. New pages open through these functions;
 * nothing sets the place directly.
 */
@Stable
class Navigator(start: Tab) {
    var place by mutableStateOf(Place(Screen.HOME, start))
        private set
    val screen get() = place.screen
    val tab get() = place.tab
    /** The plugin whose page is open; on the guide's page, the document; on the data pages, whose data ([DataPlace]). */
    val plugin get() = place.plugin

    /** Where back goes: the pages passed through on the way here, newest last. */
    private var trail by mutableStateOf(emptyList<Place>())
    val canGoBack get() = trail.isNotEmpty() || tab != Tab.DASHBOARD

    /** The pages slide over when it was back that changed the tab; tapping a tab still jumps straight there. */
    var slideBack = false
    /** Eases a page in when back closes the one on top of it. */
    var enter by mutableStateOf(Animatable(1f))
        private set

    /** A page laid over whatever is open, half-filled forms and pop-ups included, so closing it returns to them as they were. */
    var over by mutableStateOf<Over?>(null)
        private set
    /** The page an editor was opened from when that is itself laid over the app: closing the editor returns to it. */
    private var under: Over? = null
    /** The ride, run or training plan being written while an editor is open. */
    var editor by mutableStateOf<EditorState?>(null)
        private set
    /** Id of the workout whose charts are open. */
    var chartsOf by mutableStateOf("")
        private set

    /** Bumped when jumping to a workout in progress, so a minimised session screen opens again. */
    var ongoingFocus by mutableIntStateOf(0)
        private set
    /** Home opens the form to log an activity. */
    var toLogForm by mutableStateOf(false)
    /** The Food tab opens its search for a food. */
    var toAddFood by mutableStateOf(false)

    /** Tabs of installed plugins that are shown. */
    var pluginTabs: List<Tab> = emptyList()

    private fun show(p: Place) { over = null; under = null; place = p }

    /** Opens a page from the one on screen, which back returns to. */
    fun open(screen: Screen, tab: Tab = this.tab, plugin: String = "") {
        val there = Place(screen, tab, plugin)
        if (there == place) return
        trail = trail + place
        onOpen(there)
        show(there)
    }

    /** Told about each page that is opened anew, not returned to. */
    var onOpen: (Place) -> Unit = {}

    fun openTab(to: Tab) = open(Screen.HOME, to)

    fun open(to: Destination) = when (to) {
        is Destination.ToTab -> openTab(to.tab)
        is Destination.ToPage -> open(to.screen)
        is Destination.ToPluginPage -> open(Screen.PLUGIN_PAGE, plugin = to.id)
        Destination.LogForm -> { toLogForm = true; openTab(Tab.DASHBOARD) }
    }

    /** Opens an installed plugin's page: its own tab if it has one. */
    fun openPlugin(id: String) {
        val own = pluginTabs.firstOrNull { it.name == id }
        if (own != null) openTab(own) else open(Screen.INSTALLED_PLUGIN, plugin = id)
    }

    /** A tab picked in the bottom bar, by a swipe or by a widget: nothing behind it but Home. */
    fun jumpTo(to: Tab) { trail = emptyList(); show(Place(Screen.HOME, to)) }

    /** The tab on screen is gone (its plugin was turned off): Home takes its place. */
    fun leaveTab() { place = place.copy(tab = Tab.DASHBOARD) }

    fun goBack() {
        val to = trail.lastOrNull() ?: Place(Screen.HOME, Tab.DASHBOARD)
        trail = trail.dropLast(1)
        if (to.screen != screen || to.plugin != plugin) enter = Animatable(0f)
        else if (to.tab != tab) slideBack = true
        show(to)
    }

    fun openOver(page: Over) { over = page }
    fun closeOver() { over = under; under = null }
    fun edit(e: EditorState) { editor = e; under = over; over = Over.EDITOR }
    fun openCharts(workoutId: String) { chartsOf = workoutId; over = Over.WORKOUT }

    /** Back to a workout in progress, from wherever in the app. */
    fun openOngoing(to: Tab) { over = null; under = null; openTab(to); ongoingFocus++ }
    /** The same, when it was not a tap in the app that asked for it. */
    fun jumpToOngoing(to: Tab) { jumpTo(to); ongoingFocus++ }
}
