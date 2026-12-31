package app.fittrack.app.shell

import app.fittrack.ui.LocalSettingFinder
import app.fittrack.app.ui.SportSwitches
import app.fittrack.app.ui.Setup
import app.fittrack.app.plugins.upNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.Screen
import app.fittrack.app.Tab
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.DashboardScreen
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.currentCardChoices
import app.fittrack.app.ui.homeCard
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.latestWeightKg
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Composable
internal fun HomeTab(shell: Shell, tabs: List<Tab>, installed: List<InstalledPlugin>, off: Set<String>) {
    val app = shell.app
    val nav = shell.nav
    val dashboard by dashboardState(shell)
    val records by app.records.live.collectAsStateWithLifecycle()
    val choice by app.homeCards.choice.collectAsStateWithLifecycle()
    val sportsChosen by app.firstSteps.sportsChosen.collectAsStateWithLifecycle()
    val setupHidden by app.firstSteps.hidden.collectAsStateWithLifecycle()
    val finder = LocalSettingFinder.current
    val food = BuiltInPlugin.food
    val choices = currentCardChoices(app, installed, off)
    val cards = remember(choices, choice, dashboard) {
        choice.arrange(choices.map { it.id }).filter(choice::shows).mapNotNull { id ->
            homeCard(choices.first { it.id == id }, app, dashboard, installed) {
                BuiltInPlugin[id]?.let { nav.open(it.cardOpens) } ?: nav.openPlugin(id)
            }?.let { id to it }
        }
    }
    DashboardScreen(
        dashboard = dashboard,
        openLogForm = nav.toLogForm,
        onLogFormOpened = { nav.toLogForm = false },
        pluginNames = app.pluginNames(),
        onOpenTab = nav::openTab,
        onOpenVitals = { app.bandPage?.let { nav.open(Screen.PLUGIN_PAGE, plugin = it) } },
        onOpenSettings = { nav.open(Screen.SETTINGS) },
        onOpenCards = { nav.open(Screen.HOME_CARDS) },
        onOpenHelp = { nav.open(Screen.DOCS) },
        onOpenHistory = { nav.openTab(Tab.HISTORY) },
        onOpenBody = { nav.open(Screen.BODY) },
        latestWeightKg = remember(records) { records.latestWeightKg() },
        latestBody = remember(records) { HeartRateEnergy.bodyFrom(records, LocalDate.now().year) },
        onLogActivity = { app.logActivity(it) },
        onOpenWorkout = { nav.openCharts(it.id) },
        onDeleteWorkout = shell::deleteWorkout,
        isOn = { it !in off },
        tabs = tabs,
        installed = installed,
        onOpenPlugin = { nav.openPlugin(it.id) },
        pluginCards = cards,
        upNext = upNext(shell, records, off),
        onLogFood = { nav.toAddFood = true; food?.tab?.let(nav::openTab) },
        setup = Setup(
            sportsDone = sportsChosen || dashboard.recentSessions.isNotEmpty(),
            hidden = setupHidden,
            sports = { SportSwitches(app) },
            onSportsDone = app.firstSteps::choseSports,
            onOpen = { label -> food?.let { finder.find(it.id, label) }; food?.tab?.let(nav::openTab) },
            onHide = app.firstSteps::hide,
        ),
    )
}
