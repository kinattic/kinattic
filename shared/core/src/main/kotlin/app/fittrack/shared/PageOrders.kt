package app.fittrack.shared

import app.fittrack.plugin.PluginSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The order a person dragged things into: the cards of a page, or the entries of one of its lists.
 * Each order has a name ("home", "gym.routines") and holds ids. What was never moved keeps the
 * place the app gives it.
 */
class PageOrders(private val settings: PluginSettings) {
    private val saved = HashMap<String, List<String>>()
    private val _changes = MutableStateFlow(0)

    /** Counts up with every move, for screens to notice. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun saved(name: String) = saved.getOrPut(name) { settings.getString(name).orEmpty().split('\n').filter { it.isNotEmpty() } }

    /** [ids], given in the app's own order, in the person's order. */
    fun arrange(name: String, ids: List<String>): List<String> = arrange(saved(name), ids)

    /** Keeps [shown], ids in their new order. The other [ids], and those saved but not on the page now, keep their places. */
    fun save(name: String, ids: List<String>, shown: List<String>) {
        val next = shown.iterator()
        val moving = shown.toSet()
        val order = complete(saved(name), ids).map { if (it in moving) next.next() else it }
        saved[name] = order
        settings.putString(name, order.joinToString("\n"))
        _changes.value++
    }

    private val hiddenCards = HashMap<String, Set<String>>()

    private fun hiddenKey(page: String) = "$page#hidden"

    /** The cards of [page] the person switched off. */
    fun hidden(page: String): Set<String> = hiddenCards.getOrPut(page) { settings.getString(hiddenKey(page)).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet() }

    /** Shows or hides the card [id] of [page]; it keeps its place either way. */
    fun setHidden(page: String, id: String, hide: Boolean) {
        val now = hidden(page)
        val next = if (hide) now + id else now - id
        if (next == now) return
        hiddenCards[page] = next
        settings.putString(hiddenKey(page), next.sorted().joinToString("\n").ifEmpty { null })
        _changes.value++
    }

    companion object {
        /** Name of the settings file; backups carry it. */
        const val PREFS = "app.order"

        fun arrange(order: List<String>, ids: List<String>): List<String> {
            if (order.isEmpty()) return ids
            val present = ids.toSet()
            return complete(order, ids).filter { it in present }
        }

        /** [order] with the missing [ids] added, each right after the one it follows in the app's own order. */
        private fun complete(order: List<String>, ids: List<String>): List<String> {
            val known = order.toMutableSet()
            val all = order.distinct().toMutableList()
            ids.forEachIndexed { i, id -> if (known.add(id)) all.add(if (i == 0) 0 else all.indexOf(ids[i - 1]) + 1, id) }
            return all
        }
    }
}
