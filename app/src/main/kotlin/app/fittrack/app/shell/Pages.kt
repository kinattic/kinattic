package app.fittrack.app.shell

import app.fittrack.sensors.android.SensorsPlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.planner.android.PlannerController
import app.fittrack.app.ui.PluginSwitches
import app.fittrack.app.ui.SettingsScreen
import app.fittrack.app.ui.LookScreen
import app.fittrack.app.ui.BackupScreen
import app.fittrack.app.plugins.failedStatus
import app.fittrack.ui.LocalSettingFinder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Over
import app.fittrack.app.Screen
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.toast
import app.fittrack.app.ui.BodyHistoryScreen
import app.fittrack.insights.WeighInClothes
import app.fittrack.app.ui.CollectedDataScreen
import app.fittrack.app.ui.CollectedDayScreen
import app.fittrack.app.ui.DataPlace
import app.fittrack.app.ui.PairDeviceScreen
import app.fittrack.ui.SettingFinder
import app.fittrack.app.ui.DevicesScreen
import app.fittrack.app.ui.Docs
import app.fittrack.app.ui.DocsScreen
import app.fittrack.smarttrainer.android.ui.HistoryScreen
import app.fittrack.app.ui.HomeCardsScreen
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.InstalledPluginScreen
import app.fittrack.app.ui.PageOver
import app.fittrack.app.ui.PluginsScreen
import app.fittrack.smarttrainer.android.ui.RideEditorScreen
import app.fittrack.smarttrainer.android.ui.RideEditorState
import app.fittrack.planner.android.ui.PlannerSettingsSheet
import app.fittrack.shared.ble.sensorKinds
import app.fittrack.shared.ble.DeviceRole

/** A full page, with the bottom bar but outside the tabs. */
@Composable
internal fun FullPage(shell: Shell, onPickFile: () -> Unit) {
    val app = shell.app
    val nav = shell.nav
    val finder = LocalSettingFinder.current
    when (nav.screen) {
        Screen.HOME -> Unit
        Screen.DEVICES -> Devices(app)
        Screen.PAIR_DEVICE -> PairDeviceScreen(app, onOpen = { id -> openSource(shell, id) }, onOpenPlugins = { nav.open(Screen.PLUGINS) })
        Screen.LOOK -> LookScreen(app, onAddFile = onPickFile, onOpenCards = { nav.open(Screen.HOME_CARDS) })
        Screen.BACKUP -> BackupScreen(app)
        Screen.SETTINGS -> SettingsScreen(
            app,
            onOpenPage = { nav.open(it) },
            onOpenSettingsOf = { id -> openSettingsOf(shell, id, finder) },
            onOpenSource = { id -> openSource(shell, id) },
            onOpenData = { nav.open(Screen.DATA) },
            // The document travels in the place's plugin slot, so back returns to the same one.
            onOpenGuide = { doc -> nav.open(Screen.DOCS, plugin = doc) },
            onOpenOption = { o ->
                if (o.lightsUp) finder.find(o.owner, o.label)
                o.opens(nav)
            },
        )
        Screen.DATA -> CollectedDataScreen(
            app, nav.plugin,
            onOpenSource = { id -> openSource(shell, id) },
            onOpenData = { id -> nav.open(Screen.DATA, plugin = id) },
            onOpenDay = { nav.open(Screen.DATA_DAY, plugin = it.encode()) },
        )
        Screen.DATA_DAY -> DataPlace.decode(nav.plugin)?.let { CollectedDayScreen(app, it, onOpenWorkout = nav::openCharts) }
        Screen.DOCS -> key(nav.plugin) { DocsScreen(start = nav.plugin.ifEmpty { Docs.GUIDE }, onOpenFile = { shell.preview(shell.files.docFile(it)) }) }
        Screen.HOME_CARDS -> HomeCardsScreen(app)
        Screen.PLUGINS -> PluginsScreen(app, onAddFile = onPickFile)
        Screen.INSTALLED_PLUGIN -> InstalledPluginScreen(app, nav.plugin, onOpenGuide = { nav.open(Screen.DOCS, plugin = it) }, onGone = nav::goBack)
        Screen.BODY -> {
            val dashboard by dashboardState(shell)
            BodyHistoryScreen(dashboard.body, suggestedClothesKg = { WeighInClothes.suggestedKg(app.records.live.value) }, onClothes = app::setClothes)
        }
        Screen.PLUGIN_PAGE -> PluginPage(shell, nav.plugin, onGone = nav::goBack) { nav.open(Screen.PLUGIN_PAGE, plugin = it) }
        Screen.HISTORY -> HistoryScreen(
            version = shell.rides.historyVersion,
            load = { app.trainer?.store?.list().orEmpty() },
            useMiles = shell.rides.useMiles,
            onShare = shell::share,
            toWorkout = shell.rideToWorkout,
            onDelete = { rides -> rides.forEach { app.trainer?.deleteRide(it.id) }; shell.rides.historyChanged() },
        )
    }
}

/** The page a plugin has of its own, built in or installed. */
@Composable
private fun PluginPage(shell: Shell, id: String, onGone: () -> Unit, onOpenPlugin: (id: String) -> Unit) {
    val app = shell.app
    val builtIn = BuiltInPlugin[id] ?: return InstalledPluginScreen(app, id, onGone = onGone)
    val host = rememberUiHost(shell, id, onOpenPlugin)
    if (id !in app.failedPlugins) builtIn.page?.invoke(host)
}

/** The settings of an activity, a sheet on its own page. Closing it returns to the settings, where it was opened. */
private fun openSettingsOf(shell: Shell, id: String, finder: SettingFinder) {
    val nav = shell.nav
    if (id == PlannerController.ID) { nav.openOver(Over.AI_SETTINGS); return }
    BuiltInPlugin[id]?.let { nav.open(it.opens) } ?: nav.openPlugin(id)
    val page = nav.place
    finder.openSettings(id) { if (nav.place == page) nav.goBack() }
}

/** Where a source is set up: its own page or the devices. */
private fun openSource(shell: Shell, id: String) {
    if (id in shell.app.failedPlugins) { shell.app.toast(failedStatus().detail); return }
    BuiltInPlugin[id]?.let { shell.nav.open(it.setUpAt) } ?: when {
        InstalledPlugin.list().none { it.id == id } -> shell.nav.open(Screen.PLUGINS)
        else -> shell.nav.open(Screen.INSTALLED_PLUGIN, plugin = id)
    }
}

@Composable
private fun Devices(app: FitTrackApp) {
    val controller = app.trainer?.controller ?: return
    val paired by controller.paired.collectAsStateWithLifecycle()
    val links by controller.links.collectAsStateWithLifecycle()
    val live by controller.live.collectAsStateWithLifecycle()
    val sensors by app.sensors.hub.devices.collectAsStateWithLifecycle()
    val trainer = paired[DeviceRole.TRAINER]
    DevicesScreen(
        trainer = trainer,
        trainerStatus = trainer?.let { links[it.address] },
        live = live,
        sensors = sensors,
        onPairTrainer = { controller.pair(DeviceRole.TRAINER, it) },
        onForgetTrainer = { controller.unpair(DeviceRole.TRAINER) },
        onPairSensor = { d -> app.sensors.hub.pair(d.address, d.name, d.roles.sensorKinds()) },
        trainerLog = { controller.journal.value },
        switches = { PluginSwitches(app, listOf(SmartTrainerPlugin.ID, SensorsPlugin.ID).filter { app.isOn(it) }) },
        onAllowed = app::bluetoothAllowed,
        onForgetSensor = { app.sensors.hub.forget(it); app.installedDevices.forget(it) },
    )
}

/** A page on top of unfinished work. [tabBar] gets the way out, which asks first when an editor has unsaved changes. */
@Composable
internal fun PageOverWork(shell: Shell, page: Over, tabBar: @Composable (leaving: (() -> Unit) -> Unit) -> Unit) {
    val app = shell.app
    val nav = shell.nav
    val editor = nav.editor.takeIf { page == Over.EDITOR }
    fun leaving(then: () -> Unit) { if (editor != null) editor.leave(then) else then() }
    val shut = nav::closeOver
    if (page == Over.AI_SETTINGS) {
        // A sheet like every other settings card, in its own window above the work it was opened from.
        PlannerSettingsSheet(app.planner, onDismiss = shut) { PluginSwitches(app, PlannerController.ID) }
        return
    }
    val saveFailed = shell::saveFailed
    PageOver(onClose = { if (editor != null) editor.back(shut) else shut() }, bottomBar = { tabBar(::leaving) }) {
        when (page) {
            Over.AI_SETTINGS -> Unit
            Over.BAND -> {
                var id by rememberSaveable { mutableStateOf(app.bandPage) }
                id?.let { shown -> PluginPage(shell, shown, onGone = shut) { id = it } }
            }
            Over.WORKOUT -> FinishedWorkout(shell, nav.chartsOf, onClose = shut)
            Over.EDITOR -> when (editor) {
                is RideEditorState -> RideEditorScreen(
                    editor,
                    ftpW = app.smartTrainer.controller.rideSettings().ftpW,
                    onSave = { shell.rides.saveMade(editor.draft, editor.id).onSuccess { shut() }.onFailure(saveFailed) },
                    onDelete = editor.id?.let { id -> {
                        shell.rides.workouts.firstOrNull { it.id == id }?.let(shell.rides::delete)
                        shut()
                    } },
                )
                null -> Unit
                // The other editors belong to the plugins whose things they edit.
                else -> app.screens.filter { it.pluginId !in app.failedPlugins }.any { s -> s.editor?.invoke(editor, rememberUiHost(shell, s.pluginId), shut) == true }
            }
        }
    }
}
