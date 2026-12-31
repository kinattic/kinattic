package app.fittrack.app

import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.plugin.PluginSettings
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.shared.PageOrders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Which plugins have their summary card on Home; [HomeOrder] has where it is. Every plugin can have one and
 * starts without it, so installing something never changes Home by itself. The card of a band or watch
 * is there as soon as one is paired, until the person switches it off.
 */
class HomeCards(private val settings: PluginSettings) {
    data class Choice(val on: Set<String>, val off: Set<String>, val order: List<String>) {
        fun shows(pluginId: String) = pluginId in on || (startsOn(pluginId) && pluginId !in off)

        /** [ids] in the order kept by versions up to 0.1.229, where Home starts from. */
        fun arrange(ids: List<String>): List<String> = order.filter { it in ids } + ids.filter { it !in order }
    }

    private fun list(key: String) = settings.getString(key).orEmpty().split(',').filter { it.isNotBlank() }
    private val _choice = MutableStateFlow(Choice(list(ON).toSet(), list(OFF).toSet(), list(ORDER)))
    val choice: StateFlow<Choice> = _choice

    fun set(pluginId: String, on: Boolean) {
        val c = _choice.value
        if (on == c.shows(pluginId)) return
        save(c.copy(on = if (on) c.on + pluginId else c.on - pluginId, off = if (on) c.off - pluginId else c.off + pluginId))
    }

    private fun save(c: Choice) {
        settings.putString(ON, c.on.sorted().joinToString(","))
        settings.putString(OFF, c.off.sorted().joinToString(","))
        _choice.value = c
    }

    companion object {
        /** Name of its settings; a "plugin." file, so backups carry it. */
        const val PREFS = "app.home"
        private const val ON = "cards.on"

        private fun startsOn(id: String) = BuiltInPlugin[id]?.isBand == true || InstalledPlugins.devices.installed.any { it.isWatch && it.provenanceId == id }
        private const val OFF = "cards.off"
        private const val ORDER = "cards.order"
    }
}

/** The cards of Home by id, as [PageOrders] keeps their order. The ids are saved: never rename one. */
object HomeOrder {
    const val PAGE = "home"
    const val START_CARDS = "home.start"

    const val NEXT = "next"
    const val TODAY = "today"
    const val START = "start"
    const val SETUP = "setup"
    const val WEEK = "week"
    const val ENERGY = "energy"
    const val WEIGHT = "weight"
    const val BODY = "body"
    const val RECENT = "recent"
    fun plugin(id: String) = "plugin:$id"

    /** Every card Home can have, in the order it starts with, with [plugins] in theirs. */
    fun all(plugins: List<String>) = listOf(NEXT, SETUP, TODAY) + plugins.map(::plugin) + listOf(START, WEEK, ENERGY, WEIGHT, BODY, RECENT)

    /** [plugins] as their cards follow each other on Home. */
    fun arrange(orders: PageOrders, plugins: List<String>): List<String> {
        val byCard = plugins.associateBy(::plugin)
        return orders.arrange(PAGE, all(plugins)).mapNotNull(byCard::get)
    }

    /** Gives [plugins], in their new order, the places on Home they had among them. */
    fun save(orders: PageOrders, plugins: List<String>) = orders.save(PAGE, all(plugins), plugins.map(::plugin))
}

/** What a new person did about setting up, beyond what the records tell. */
class FirstSteps(private val settings: PluginSettings) {
    private val _sportsChosen = MutableStateFlow(settings.getString(SPORTS) == "true")
    /** They went through the list of sports. */
    val sportsChosen: StateFlow<Boolean> = _sportsChosen
    private val _hidden = MutableStateFlow(settings.getString(HIDDEN) == "true")
    /** They don't want to see the card about it. */
    val hidden: StateFlow<Boolean> = _hidden

    fun choseSports() { settings.putString(SPORTS, "true"); _sportsChosen.value = true }
    fun hide() { settings.putString(HIDDEN, "true"); _hidden.value = true }

    private companion object { const val SPORTS = "setup.sports"; const val HIDDEN = "setup.hidden" }
}
