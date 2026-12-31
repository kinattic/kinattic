package app.fittrack.app.shell

import app.fittrack.app.plugins.hasPairedDevice
import app.fittrack.shared.android.WeighInPlugin
import kotlinx.coroutines.delay
import app.fittrack.ui.LocalSettingFinder
import app.fittrack.ui.SettingFinder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FileSharing
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Navigator
import app.fittrack.app.Screen
import app.fittrack.app.Tab
import app.fittrack.app.toast
import app.fittrack.app.ui.ImportContentDialog
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.InstalledPluginScreen
import app.fittrack.app.ui.LifetimeScreen
import app.fittrack.app.ui.OngoingBar
import app.fittrack.app.ui.ReorderableTabBar
import app.fittrack.app.ui.UpdateReportDialog
import app.fittrack.app.ui.installedPlugins
import app.fittrack.content.ContentLibrary
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.shared.android.BlePermissions
import app.fittrack.ui.FitColors
import app.fittrack.ui.LocalCoverScreen
import app.fittrack.ui.LocalDeleteWorkout
import app.fittrack.ui.LocalWorkoutCharts
import app.fittrack.ui.LocalWorkoutPage
import kotlinx.coroutines.flow.MutableStateFlow

/** What the system asked the app to show: a widget's tab, a workout to return to, a file to add. */
class Requests {
    val tab = MutableStateFlow<Tab?>(null)
    /** Id of an installed sport being tracked, whose page to show. */
    val plugin = MutableStateFlow<String?>(null)
    /** A content file opened with the app (from WhatsApp, a file manager...), to preview and add. */
    val file = MutableStateFlow<Uri?>(null)
}

/** How long a setting found by the search stays lit. */
private const val FOUND_MS = 3_000L

/** The whole app on screen: the bottom bar, the page in it and whatever lies on top. */
@Composable
fun AppShell(app: FitTrackApp, requests: Requests) {
    val context = LocalContext.current
    val nav = remember { Navigator(app.ongoingTab() ?: Tab.DASHBOARD) }
    val shell = remember { Shell(app, nav, FileSharing(context), requests.file) }

    // Keeps each full-screen page's scroll position while another one is open.
    val pageState = rememberSaveableStateHolder()
    nav.onOpen = { pageState.removeState(it.key) }

    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val installed = installedPlugins()
    val answers by app.pluginAnswers.version.collectAsStateWithLifecycle()
    val pluginTabs = remember(installed, answers) { installed.filter { app.pluginAnswers.showsTab(it.id) }.mapNotNull { it.tab } }
    nav.pluginTabs = pluginTabs
    // Bottom tab order: long press a tab and drag it to rearrange.
    val knownTabs = remember(installed) { Tab.entries + InstalledPlugin.list(all = true).mapNotNull { it.tab } }
    val bar = remember(knownTabs) { TabBarState(app, knownTabs) }
    val tabs = bar.shown(off, pluginTabs, scales = installed.any { it.device?.isScale == true }).let { remember(it) { it } }
    // Its plugin was turned off, or a widget asked for a tab that is off. Settled here, before the pager looks the tab up.
    if (nav.tab !in tabs) nav.leaveTab()

    FollowRequests(app, nav, requests)
    WeighInNotice(app, nav)
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    LaunchedEffect(content) { shell.rides.reload() }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        app.bluetoothAllowed()
    }
    LaunchedEffect(Unit) {
        // Somebody new is asked when they pair something, not before they have seen the app.
        if (app.hasPairedDevice() && !BlePermissions.hasBluetooth(app)) permissions.launch(BlePermissions.required)
    }

    AskForNotifications(app)

    val fileToOpen by requests.file.collectAsStateWithLifecycle()
    fileToOpen?.let { uri ->
        key(uri) {
            ImportContentDialog(
                load = { shell.files.readContentFile(uri) },
                onAdded = { shown -> if (shown != null && shown in tabs) nav.openTab(shown) },
                onOpenPlugin = nav::openPlugin,
                onDismiss = { requests.file.value = null },
            )
        }
    }
    // One dialog at a time: the report waits for a file the app was opened with.
    if (fileToOpen == null) UpdateReportDialog(app.updateCheck)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) shell.preview(it) }

    // A trainer ride just finished: its summary waits for the Done button, before anything else.
    val summary = rideSummary(shell)

    // Back returns to the page this one was opened from. With nothing behind it, any other tab goes to
    // Home first; back on Home leaves the app. Declared before the screens, so a handler inside one of
    // them (closing a sub-screen) is asked first.
    BackHandler(enabled = nav.canGoBack) { nav.goBack() }
    LaunchedEffect(nav.enter) { nav.enter.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }

    // The bottom bar is on every page, with any workout going on elsewhere in the app above it.
    // [leaving] wraps the way out of a page that may hold unsaved changes.
    val tabBar: @Composable (leaving: (() -> Unit) -> Unit, onSelect: (Tab) -> Unit) -> Unit = { leaving, onSelect ->
        Column {
            OngoingBar(
                app,
                showing = when {
                    nav.over != null -> null
                    nav.screen == Screen.HOME -> nav.tab.name
                    nav.screen == Screen.INSTALLED_PLUGIN -> nav.plugin
                    else -> null
                },
                onOpenTab = { to -> leaving { nav.openOngoing(to) } },
                onOpenPlugin = { id -> leaving { nav.closeOver(); nav.openPlugin(id) } },
            )
            ReorderableTabBar(tabs = tabs, selected = nav.tab, onSelect = onSelect, onReorder = bar::reorder, compact = LocalCoverScreen.current)
        }
    }

    // Where a setting picked in the search is: it stays lit for a moment.
    val finder = remember { SettingFinder() }
    LaunchedEffect(finder.wanted) {
        val wanted = finder.wanted ?: return@LaunchedEffect
        delay(FOUND_MS)
        // A page showing a workout has no room for its settings.
        if (!wanted.found && app.isBusy(wanted.owner)) app.toast(tr("Finish what you are recording first, then open this setting."))
        finder.done(wanted)
    }

    // One page for the finished workouts of every sport, also where a plugin shows it inside its own pages.
    val workoutPage: @Composable (String, Boolean, () -> Unit) -> Unit = remember(shell) { { id, finished, onClose -> FinishedWorkout(shell, id, finished, onClose) } }
    CompositionLocalProvider(LocalWorkoutCharts provides nav::openCharts, LocalWorkoutPage provides workoutPage, LocalDeleteWorkout provides shell::deleteWorkout, LocalSettingFinder provides finder) {
        if (summary != null) summary() else Scaffold(containerColor = FitColors.Background, bottomBar = { tabBar({ it() }, nav::jumpTo) }) { inner ->
            Box(
                Modifier.padding(inner).consumeWindowInsets(inner).fillMaxSize().graphicsLayer {
                    alpha = nav.enter.value
                    translationX = -size.width * 0.2f * (1f - nav.enter.value)
                },
            ) {
                if (nav.screen != Screen.HOME) pageState.SaveableStateProvider(nav.place.key) { FullPage(shell, onPickFile = { picker.launch(arrayOf("*/*")) }) }
                else TabPages(nav, tabs) { shown ->
                    when (shown) {
                        Tab.DASHBOARD -> HomeTab(shell, tabs, installed, off)
                        Tab.HISTORY -> {
                            val history by historyState(shell)
                            LifetimeScreen(history, app.pluginNames(), onOpenWorkout = nav::openCharts, onDeleteWorkouts = shell::deleteWorkouts)
                        }
                        in Tab.entries -> PluginTab(shown, TabContext(shell, installed, off))
                        else -> InstalledPluginScreen(app, shown.name, onOpenGuide = { nav.open(Screen.DOCS, plugin = it) })
                    }
                }
            }
        }
    }

    // Last, so its window is above any dialog it was opened from.
    nav.over?.let { page ->
        CompositionLocalProvider(LocalDeleteWorkout provides shell::deleteWorkout, LocalWorkoutPage provides workoutPage) {
            PageOverWork(shell, page) { leaving ->
                // The summary of a ride just finished waits for its Done button, so there is nowhere else to go from it.
                // Picking the tab it was opened from goes back to the work underneath; another tab leaves it.
                if (summary == null) tabBar(leaving) { to -> leaving { nav.jumpTo(to) } }
            }
        }
    }
}

/** Goes where a widget, a notification or the cover screen asked to. */
@Composable
private fun FollowRequests(app: FitTrackApp, nav: Navigator, requests: Requests) {
    val tab by requests.tab.collectAsStateWithLifecycle()
    LaunchedEffect(tab) {
        tab?.let {
            requests.tab.value = null
            if (it == app.ongoingTab()) nav.jumpToOngoing(it) else nav.jumpTo(it)
        }
    }
    val plugin by requests.plugin.collectAsStateWithLifecycle()
    LaunchedEffect(plugin) { plugin?.let { nav.openPlugin(it); requests.plugin.value = null } }
    // Moving onto the Flip cover screen: show the workout in progress, not whichever tab was open.
    val cover = LocalCoverScreen.current
    LaunchedEffect(cover) {
        if (cover) app.ongoingTab()?.let(nav::jumpToOngoing) ?: app.ongoingSport()?.let(nav::openPlugin)
    }
}

/** A weigh-in can land while another screen is open: say so. */
@Composable
private fun WeighInNotice(app: FitTrackApp, nav: Navigator) {
    LaunchedEffect(app, nav) {
        app.weighIns.collect { kg ->
            if (!(nav.screen == Screen.HOME && nav.tab.name == WeighInPlugin.TAB.key)) app.toast(tr("Weigh-in saved: {0} kg", "%.1f".format(I18n.locale, kg)), Toast.LENGTH_SHORT)
        }
    }
}
