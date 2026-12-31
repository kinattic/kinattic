package app.fittrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import app.fittrack.shared.PageOrders
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest

/** Where the orders people drag things into are kept. The host provides the lasting one. */
val LocalPageOrders = staticCompositionLocalOf {
    PageOrders(object : PluginSettings {
        private val kept = HashMap<String, String?>()
        override fun getString(key: String) = kept[key]
        override fun putString(key: String, value: String?) { kept[key] = value }
    })
}

private val LocalFeed = compositionLocalOf<FeedState?> { null }

/** One item being dragged along [list]; the others swap with it once it covers half of them. */
@Stable
internal class Mover(val list: LazyListState) {
    var id by mutableStateOf<String?>(null)
        private set
    var position by mutableFloatStateOf(0f)
    private var started = 0f
    private var grab = 0f
    /** The order while dragging. */
    var order by mutableStateOf<List<String>>(emptyList())
        private set
    /** The order last put on the screen, which [settle] works from. */
    var shown: List<String> = emptyList()
    private var idOf: (Any) -> String? = { null }

    fun start(id: String, at: Float, grab: Float, order: List<String>, idOf: (Any) -> String?) {
        this.order = order
        shown = order
        this.idOf = idOf
        this.grab = grab
        position = at
        started = at
        this.id = id
    }

    fun stop() { id = null }

    /** Where the dragged item's start edge is drawn. */
    val edge get() = position - grab

    /** How far the item with [key] is drawn from its place in the list. */
    fun shift(key: Any): Float = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { edge - it.offset } ?: 0f

    fun settle() {
        val id = id ?: return
        val units = list.layoutInfo.visibleItemsInfo.mapNotNull { i -> idOf(i.key)?.let { it to i } }
        val me = units.indexOfFirst { it.first == id }
        val at = shown.indexOf(id)
        if (me < 0 || at < 0) return
        fun middle(i: LazyListItemInfo) = i.offset + i.size / 2f
        val end = edge + units[me].second.size
        val next = units.getOrNull(me + 1)
        val prev = units.getOrNull(me - 1)
        val to = when {
            next != null && shown.getOrNull(at + 1) == next.first && end > middle(next.second) -> at + 1
            prev != null && shown.getOrNull(at - 1) == prev.first && edge < middle(prev.second) -> at - 1
            else -> return
        }
        val moved = shown.toMutableList().apply { add(to, removeAt(at)) }
        if (moved == order) return
        order = moved
        // The list would otherwise follow its first item to the new place.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
    }

    /** Pixels per frame to scroll while the finger is near an end of the list. */
    fun speed(zone: Float): Float {
        if (id == null) return 0f
        val info = list.layoutInfo
        val before = info.viewportStartOffset + zone - position
        val after = position - (info.viewportEndOffset - zone)
        return when {
            before > 0 && position < started -> -(before / zone).coerceAtMost(1f) * zone / 5
            after > 0 && position > started -> (after / zone).coerceAtMost(1f) * zone / 5
            else -> 0f
        }
    }
}

@Composable
private fun KeepMoving(mover: Mover) {
    val zone = with(LocalDensity.current) { 72.dp.toPx() }
    LaunchedEffect(mover) { snapshotFlow { mover.id to mover.list.layoutInfo }.collectLatest { mover.settle() } }
    LaunchedEffect(mover) {
        snapshotFlow { mover.speed(zone) }.collectLatest { speed ->
            while (speed != 0f) {
                withFrameNanos { }
                if (mover.list.scrollBy(speed) == 0f) break
            }
        }
    }
}

/** A row inside a feed whose tiles move sideways. */
internal class RowMover(val mover: Mover, val name: String) {
    var ids: List<String> = emptyList()
    var coordinates: LayoutCoordinates? = null
}

internal class FeedCell(val section: String, val key: String, val list: String?, val id: String, val toggle: FeedToggle? = null, val content: @Composable LazyItemScope.() -> Unit)

internal class FeedToggle(val label: String, val expanded: Boolean, val onClick: () -> Unit)

/**
 * State of a [ReorderableFeed]. [page] names its order in the [orders], so it must stay the same
 * from one version of the app to the next, like the ids of the sections.
 */
@Stable
class FeedState internal constructor(internal val page: String, internal val orders: PageOrders, val list: LazyListState) {
    internal val mover = Mover(list)
    /** The section or card the finger rests on, before it moves. */
    internal var held by mutableStateOf<String?>(null)
    /** The list being sorted, or null while a whole section moves. */
    internal var sorting by mutableStateOf<String?>(null)
    internal val movesSection get() = mover.id != null && sorting == null
    internal var fixed = 0
    internal var cells: List<FeedCell> by mutableStateOf(emptyList(), neverEqualPolicy())
    /** Section ids in the app's own order, and the ids of each sortable list. */
    internal var sections: List<String> = emptyList()
    internal var lists: Map<String, List<String>> = emptyMap()
    internal var coordinates: LayoutCoordinates? = null
    private val rows = mutableSetOf<RowMover>()
    /** Set by a child that uses long presses itself. */
    internal var taken = false
    /** The sheet to show and hide cards is open. */
    internal var choosing by mutableStateOf(false)

    internal fun add(row: RowMover) { rows += row }
    internal fun remove(row: RowMover) { rows -= row }

    /** Scrolls to the start of [section], wherever the person put it. */
    suspend fun scrollTo(section: String) {
        val i = cells.indexOfFirst { it.section == section }
        if (i >= 0) list.animateScrollToItem(fixed + i)
    }

    /**
     * The "Show fewer" button to hold at the bottom: its section is on the screen, its own place still further down.
     * "Show all" is never held: it shows only once the person reaches the end of the list (user, Dec 28).
     */
    internal val heldToggle: String? get() {
        if (mover.id != null) return null
        val info = list.layoutInfo
        val cell = info.visibleItemsInfo.asReversed().firstNotNullOfOrNull { i -> cells.firstOrNull { it.key == i.key } } ?: return null
        val at = cells.indexOf(cell)
        // Only the section's title showing: nothing to collapse yet.
        if (at == 0 || cells[at - 1].section != cell.section) return null
        val toggle = (at..cells.lastIndex).firstOrNull { cells[it].section == cell.section && cells[it].toggle != null } ?: return null
        if (cells[toggle].toggle?.expanded != true) return null
        val own = info.visibleItemsInfo.firstOrNull { it.key == cells[toggle].key }
        return cells[toggle].key.takeIf { own == null || own.offset + own.size > info.viewportEndOffset }
    }

    /** Back to where [section] starts, if that has scrolled out of sight. */
    internal fun showStart(section: String) {
        val i = fixed + cells.indexOfFirst { it.section == section }
        if (i >= fixed && list.firstVisibleItemIndex > i) list.requestScrollToItem(i)
    }

    internal fun nameOf(list: String) = "$page.$list"

    /** Moves one place without a finger, for accessibility services. */
    internal fun nudge(cell: FeedCell, by: Int): Boolean {
        val name = cell.list?.let(::nameOf) ?: page
        val all = cell.list?.let { lists[it] } ?: sections
        val id = if (cell.list != null) cell.id else cell.section
        val shown = shownIn(cell.list)
        val at = shown.indexOf(id)
        if (at + by !in shown.indices) return false
        orders.save(name, all, shown.toMutableList().apply { add(at + by, removeAt(at)) })
        return true
    }

    private fun shownIn(list: String?) = if (list == null) cells.map { it.section }.distinct() else cells.filter { it.list == list }.map { it.id }

    private fun rowAt(at: Offset): RowMover? = coordinates?.takeIf { it.isAttached }?.let { me ->
        rows.firstOrNull { r -> r.coordinates?.takeIf { it.isAttached }?.let { me.localBoundingBoxOf(it).contains(at) } == true }
    }

    internal suspend fun PointerInputScope.handleDrags(haptics: HapticFeedback, tallest: Float) = awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        taken = false
        val down = awaitFirstDown(requireUnconsumed = false)
        val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        if (taken) return@awaitEachGesture
        val y = press.position.y + list.layoutInfo.viewportStartOffset
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size } ?: return@awaitEachGesture
        val cell = cells.firstOrNull { it.key == item.key } ?: return@awaitEachGesture
        val row = rowAt(press.position)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        held = cell.key
        var end: (() -> Unit)? = null
        var moving: Mover? = null
        try {
            while (true) {
                // Ahead of the cards, the list and the tabs, so none of them takes the drag for a tap or a swipe.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == press.id } ?: break
                if (moving == null) {
                    if (change.changedToUpIgnoreConsumed()) break
                    val by = change.position - press.position
                    if (by.getDistance() < viewConfiguration.touchSlop / 2) continue
                    if (row != null && abs(by.x) > abs(by.y)) {
                        if (!startRow(row, press.position)) break
                        moving = row.mover
                        end = { endRow(row) }
                    } else {
                        start(cell, item, y, tallest)
                        moving = mover
                        end = ::end
                    }
                }
                event.changes.forEach { it.consume() }
                if (change.changedToUpIgnoreConsumed()) break
                if (moving === mover) mover.position = change.position.y + list.layoutInfo.viewportStartOffset
                else if (row != null) moving.position = inRow(row, change.position)
                moving.settle()
            }
        } finally {
            held = null
            end?.invoke()
        }
    }

    private fun start(cell: FeedCell, item: LazyListItemInfo, y: Float, tallest: Float) {
        val keys = cells.associateBy { it.key as Any }
        if (cell.list != null) {
            sorting = cell.list
            mover.start(cell.id, y, y - item.offset, shownIn(cell.list)) { k -> keys[k]?.takeIf { it.list == cell.list }?.id }
            return
        }
        // Sections shrink to their first card while one moves, so none is too tall to get past.
        val first = cells.first { it.section == cell.section }
        val grab = if (first.key == cell.key) (y - item.offset).coerceAtMost(tallest * 0.75f) else tallest / 8
        val order = shownIn(null)
        sorting = null
        mover.start(cell.section, y, grab, order) { k -> keys[k]?.section }
        list.requestScrollToItem(fixed + order.indexOf(cell.section), -(y - grab).toInt())
    }

    private fun end() {
        val id = mover.id ?: return
        val group = sorting
        if (group != null) {
            orders.save(nameOf(group), lists[group] ?: mover.order, mover.order)
        } else {
            val sizes = expanded
            orders.save(page, sections, mover.order)
            val before = mover.order.takeWhile { it != id }.sumOf { sizes[it] ?: 1 }
            list.requestScrollToItem(fixed + before, -mover.edge.toInt().coerceAtLeast(0))
        }
        mover.stop()
        sorting = null
    }

    /** How many cards each section has when nothing moves. */
    internal var expanded: Map<String, Int> = emptyMap()

    private fun inRow(row: RowMover, at: Offset): Float {
        val x = row.coordinates?.takeIf { it.isAttached }?.localPositionOf(coordinates!!, at)?.x ?: at.x
        return x + row.mover.list.layoutInfo.viewportStartOffset
    }

    private fun startRow(row: RowMover, at: Offset): Boolean {
        val x = inRow(row, at)
        val tile = row.mover.list.layoutInfo.visibleItemsInfo.firstOrNull { x >= it.offset && x < it.offset + it.size } ?: return false
        row.mover.start(tile.key as String, x, x - tile.offset, orders.arrange(row.name, row.ids)) { it as? String }
        return true
    }

    private fun endRow(row: RowMover) {
        if (row.mover.id == null) return
        orders.save(row.name, row.ids, row.mover.order)
        row.mover.stop()
    }
}

@Composable
fun rememberFeedState(page: String): FeedState {
    val orders = LocalPageOrders.current
    val list = rememberLazyListState()
    return remember(page, orders, list) { FeedState(page, orders, list) }
}

/** The cards of one section, in the order the app gives them. */
class FeedSection internal constructor(private val state: FeedState, private val id: String, internal val name: String? = null) {
    internal val cells = mutableListOf<FeedCell>()
    internal val lists = HashMap<String, List<String>>()

    fun item(key: String = "${cells.size}", content: @Composable LazyItemScope.() -> Unit) {
        cells += FeedCell(id, "$id/$key", null, key, content = content)
    }

    /**
     * "Show all" / "Show fewer" below a list. "Show fewer" stays at the bottom of the screen while the
     * person scrolls through the opened section, and collapsing goes back to the section's start.
     * "Show all" sits only at the end of the list.
     */
    fun toggle(label: String, expanded: Boolean, onToggle: () -> Unit) {
        val click = { if (expanded) state.showStart(id); onToggle() }
        cells += FeedCell(id, "$id/toggle", null, "toggle", FeedToggle(label, expanded, click)) {
            TextButton(onClick = click, modifier = Modifier.fillMaxWidth()) { Text(label, maxLines = 1, softWrap = false) }
        }
    }

    fun <T> items(items: List<T>, key: (T) -> String, content: @Composable LazyItemScope.(T) -> Unit) =
        items.forEach { t -> item(key(t)) { content(t) } }

    /**
     * Cards the person sorts among themselves by hold and drag, for lists without an order of their
     * own, such as routines. [list] names the order within the page. [filter] and [limit] hide some
     * of them, which then keep their places.
     */
    fun <T> sortable(list: String, items: List<T>, key: (T) -> String, limit: Int = Int.MAX_VALUE, filter: (T) -> Boolean = { true }, content: @Composable LazyItemScope.(T) -> Unit) {
        val byId = items.associateBy(key)
        val ids = byId.keys.toList()
        lists[list] = ids
        val mover = state.mover
        val order = if (mover.id != null && state.sorting == list) mover.order.filter { it in byId }.also { mover.shown = it }
        else state.orders.arrange(state.nameOf(list), ids).filter { filter(byId.getValue(it)) }.take(limit)
        order.forEach { id -> cells += FeedCell(this.id, "${this.id}/$list/$id", list, id) { content(byId.getValue(id)) } }
    }
}

class FeedScope internal constructor(private val state: FeedState) {
    internal val top = mutableListOf<@Composable LazyItemScope.() -> Unit>()
    internal val sections = LinkedHashMap<String, FeedSection>()
    internal val links = mutableListOf<Pair<String, () -> Unit>>()

    /** Stays at the top of the page: its title and settings button. */
    fun fixed(content: @Composable LazyItemScope.() -> Unit) { top += content }

    /**
     * What moves as one, such as a title with the cards below it. While it moves, only its first card shows.
     * With a [name] (translated) the person can hide it under "Show or hide cards" at the end of the page.
     */
    fun section(id: String, name: String? = null, content: FeedSection.() -> Unit) {
        val s = FeedSection(state, id, name).apply(content)
        if (s.cells.isNotEmpty()) sections[id] = s
    }

    /** A section that is a single card. */
    fun card(id: String, name: String? = null, content: @Composable LazyItemScope.() -> Unit) = section(id, name) { item("0", content) }

    /** A page of more cards to choose from, at the end of the sheet that shows and hides them (Home's plugin cards). */
    fun moreCards(label: String, onOpen: () -> Unit) { links += label to onOpen }
}

/**
 * A page of cards the person arranges by hold and drag. Every section of the page can go anywhere
 * below the title; the order is kept under the page's name. The page scrolls while a card is held
 * near its top or bottom.
 */
@Composable
fun ReorderableFeed(
    state: FeedState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
    spacing: Dp = FeedSpacing,
    content: FeedScope.() -> Unit,
) {
    state.orders.changes.collectAsState().value
    val scope = FeedScope(state).apply(content)
    val mover = state.mover
    val all = scope.sections.keys.toList()
    val hidden = state.orders.hidden(state.page)
    val ids = all.filter { it !in hidden || scope.sections.getValue(it).name == null }
    val moves = state.movesSection
    val order = if (moves) PageOrders.arrange(mover.order, ids).also { mover.shown = it } else state.orders.arrange(state.page, ids)
    val sections = order.map { scope.sections.getValue(it) }
    val cells = if (moves) sections.map { it.cells.first() } else sections.flatMap { it.cells }
    state.fixed = scope.top.size
    state.cells = cells
    state.sections = all
    state.expanded = scope.sections.mapValues { it.value.cells.size }
    state.lists = scope.sections.values.flatMap { it.lists.entries }.associate { it.key to it.value }

    val haptics = LocalHapticFeedback.current
    val tallest = with(LocalDensity.current) { TALLEST.toPx() }
    val up = tr("Move up")
    val down = tr("Move down")
    KeepMoving(mover)
    val held by remember(state) { derivedStateOf { state.heldToggle } }
    CompositionLocalProvider(LocalFeed provides state) {
        Box(modifier, propagateMinConstraints = true) {
            LazyColumn(
                Modifier
                    .onGloballyPositioned { state.coordinates = it }
                    .pointerInput(state) { with(state) { handleDrags(haptics, tallest) } },
                state = state.list,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                scope.top.forEachIndexed { i, c -> item(key = "#$i") { c() } }
                items(cells, key = { it.key }) { cell ->
                    val dragged = mover.id != null && mover.id == (if (state.sorting != null) cell.id.takeIf { cell.list == state.sorting } else cell.section)
                    val folded = moves && (scope.sections[cell.section]?.cells?.size ?: 1) > 1
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(
                                when {
                                    dragged -> Modifier.zIndex(1f).graphicsLayer { translationY = mover.shift(cell.key); lifted() }
                                    state.held == cell.key -> Modifier.graphicsLayer { lifted() }
                                    mover.id != null -> Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                    else -> Modifier
                                },
                            )
                            .then(if (moves) Modifier.atMost(TALLEST) else Modifier)
                            .then(if (folded) Modifier.clip(RoundedCornerShape(24.dp)).background(FitColors.Card).padding(horizontal = 16.dp, vertical = 10.dp) else Modifier)
                            .semantics {
                                // Dragging needs a finger; these give the same through accessibility services.
                                if (cell.list != null || cells.firstOrNull { it.section == cell.section } === cell) customActions = listOf(
                                    CustomAccessibilityAction(up) { state.nudge(cell, -1) },
                                    CustomAccessibilityAction(down) { state.nudge(cell, 1) },
                                )
                            },
                    ) { with(cell) { this@items.content() } }
                }
                if (!moves && scope.sections.values.any { it.name != null }) item(key = "#cards") {
                    ChooseCardsButton(scope.sections.count { it.key in hidden && it.value.name != null }) { state.choosing = true }
                }
            }
            cells.firstOrNull { it.key == held }?.toggle?.let { t ->
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) { HeldToggle(t.label, t.onClick) }
            }
            if (state.choosing) ChooseCardsSheet(state, scope, hidden)
        }
    }
}

/** At the end of every page whose cards have names. */
@Composable
private fun ChooseCardsButton(hidden: Int, onClick: () -> Unit) {
    val label = if (hidden > 0) tr("Show or hide cards ({0} hidden)", hidden) else tr("Show or hide cards")
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Icon(FitIcons.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}

/** One switch per named card of the page, in the page's order, hidden ones included. */
@Composable
private fun ChooseCardsSheet(state: FeedState, scope: FeedScope, hidden: Set<String>) {
    SettingsSheet(tr("Cards on this page"), onDismiss = { state.choosing = false }, inner = true) {
        SettingNote(tr("Switch off the cards you don't need. Hold and drag a card on the page to move it."))
        state.orders.arrange(state.page, scope.sections.keys.toList()).forEach { id ->
            val name = scope.sections.getValue(id).name ?: return@forEach
            SettingToggle(name, id !in hidden) { state.orders.setHidden(state.page, id, !it) }
        }
        scope.links.forEach { (label, open) ->
            TextButton(onClick = { state.choosing = false; open() }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        }
    }
}

private val TALLEST = 200.dp

private fun androidx.compose.ui.graphics.GraphicsLayerScope.lifted() { alpha = 0.9f; scaleX = 1.02f; scaleY = 1.02f }

/** Cuts off what is taller than [max]. */
private fun Modifier.atMost(max: Dp) = clip(RoundedCornerShape(24.dp)).layout { m, c ->
    val p = m.measure(c.copy(maxHeight = Constraints.Infinity))
    layout(p.width, minOf(p.height, max.roundToPx())) { p.place(0, 0) }
}

/** For content of a feed that uses long presses itself, such as a text field: they don't move the card. */
fun Modifier.keepsLongPress(): Modifier = composed {
    val feed = LocalFeed.current ?: return@composed Modifier
    pointerInput(feed) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); feed.taken = true } }
}

/**
 * A row of tiles inside a [ReorderableFeed]: hold one and drag it sideways to sort the row, or up
 * and down to move the whole row. [name] names the order.
 */
@Composable
fun <T> ReorderableRow(name: String, items: List<T>, key: (T) -> String, spacing: Dp = 12.dp, tile: @Composable (T) -> Unit) {
    val orders = LocalPageOrders.current
    val feed = LocalFeed.current
    orders.changes.collectAsState().value
    val list = rememberLazyListState()
    val row = remember(name, list) { RowMover(Mover(list), name) }
    val mover = row.mover
    val byId = items.associateBy(key)
    val ids = byId.keys.toList()
    row.ids = ids
    val order = if (mover.id != null) PageOrders.arrange(mover.order, ids).also { mover.shown = it } else orders.arrange(name, ids)
    val before = tr("Move left")
    val after = tr("Move right")
    fun nudge(id: String, by: Int): Boolean {
        val at = order.indexOf(id)
        if (at + by !in order.indices) return false
        orders.save(name, ids, order.toMutableList().apply { add(at + by, removeAt(at)) })
        return true
    }
    KeepMoving(mover)
    DisposableEffect(feed, row) { feed?.add(row); onDispose { feed?.remove(row) } }
    LazyRow(Modifier.keepsSwipes(always = false).onGloballyPositioned { row.coordinates = it }, state = list, horizontalArrangement = Arrangement.spacedBy(spacing)) {
        items(order, key = { it }) { id ->
            Column(
                Modifier
                    .then(
                        when {
                            mover.id == id -> Modifier.zIndex(1f).graphicsLayer { translationX = mover.shift(id); lifted() }
                            mover.id != null -> Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                            else -> Modifier
                        },
                    )
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(before) { nudge(id, -1) }, CustomAccessibilityAction(after) { nudge(id, 1) })
                    },
            ) { tile(byId.getValue(id)) }
        }
    }
}
