package app.fittrack.app.shell

import app.fittrack.shared.android.WeighInPlugin
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Velocity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Navigator
import app.fittrack.app.Tab
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.TabOrder
import app.fittrack.app.ui.TabPager
import app.fittrack.ui.LocalSidewaysTouch
import app.fittrack.ui.SidewaysTouch
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How much of the screen a slow swipe has to cover to turn the page; a quick flick needs less. */
private const val TURNS_AT = 0.2f
/** Rest after a swipe before the next pages are made ready, so that work never lands in the middle of one. */
private const val REST_MS = 150L

/** The tabs side by side, in the person's order. */
@Composable
internal fun TabPages(nav: Navigator, tabs: List<Tab>, content: @Composable (Tab) -> Unit) {
    // Swipe left/right between tabs in the user's order. The pager is very long and
    // repeats the tabs, so swiping past the last tab comes round to the first.
    val pager = rememberPagerState(initialPage = TabPager.startPage(tabs, nav.tab)) { TabPager.PAGE_COUNT }
    val order by rememberUpdatedState(tabs)
    // Pages kept drawn while out of sight: the one on screen and, once it rests, those next to it.
    // Building a page takes longer than a frame, so doing it as the finger moves would make the swipe stutter.
    var ready by remember { mutableStateOf(emptySet<Int>()) }
    val saved = rememberSaveableStateHolder()
    val touch = remember { SidewaysTouch() }
    val focus = LocalFocusManager.current

    // The page a swipe last turned to, so that following it does not move the pages again.
    val swipedTo = remember { intArrayOf(-1) }
    fun follow(page: Int) {
        val tab = TabPager.tabAt(order, page)
        if (tab == nav.tab) return
        swipedTo[0] = page
        focus.clearFocus()
        nav.jumpTo(tab)
    }

    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect(::follow) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage.takeIf { !pager.isScrollInProgress } }.collectLatest { page ->
            if (page == null) return@collectLatest
            val near = listOf(page, page + 1, page - 1)
            ready = ready.filterTo(mutableSetOf(page)) { it in near }
            for (next in near) if (next !in ready) {
                delay(REST_MS)
                ready = ready + next
            }
        }
    }
    LaunchedEffect(nav.tab, tabs) {
        val slide = nav.slideBack
        nav.slideBack = false
        // A swipe brought the person here. The pages may still be gliding into place, or be under the finger
        // again for the next swipe: moving them now would cut that short.
        val swiped = swipedTo[0]
        swipedTo[0] = -1
        if (swiped == pager.settledPage && TabPager.tabAt(tabs, swiped) == nav.tab) return@LaunchedEffect
        val target = TabPager.pageFor(tabs, nav.tab, pager.currentPage)
        if (slide) {
            try {
                pager.animateScrollToPage(target, animationSpec = tween(350, easing = FastOutSlowInEasing))
            } catch (e: CancellationException) {
                // Another tab was tapped: this effect restarts for it.
                currentCoroutineContext().ensureActive()
                // A finger caught the pages mid-slide: follow wherever they come to rest.
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                follow(pager.settledPage)
            }
        } else if (target != pager.currentPage || pager.currentPageOffsetFraction != 0f) {
            // The tab left behind closes, along with any dialog open on it.
            ready = emptySet()
            pager.scrollToPage(target)
        }
    }
    val turning = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = TURNS_AT)
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        flingBehavior = turning,
        verticalAlignment = Alignment.Top,
    ) { page ->
        val visible by remember(page) { derivedStateOf { abs(page - pager.currentPage - pager.currentPageOffsetFraction) < 1f } }
        Box(
            Modifier.fillMaxSize()
                .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
                .then(StaysPut { pager.settledPage == page && !pager.isScrollInProgress })
                .sharesSwipes(pager, turning, touch),
        ) {
            if (visible || page in ready) saved.SaveableStateProvider(page) {
                // Out of sight a page is stopped: it doesn't answer the back button, follow live readings or use GPS.
                val owner = rememberLifecycleOwner(maxLifecycle = if (visible) Lifecycle.State.RESUMED else Lifecycle.State.CREATED)
                CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalSidewaysTouch provides touch) { content(TabPager.tabAt(tabs, page)) }
            }
        }
    }
}

/**
 * Something on a page that gets the focus asks to be scrolled into view. Only the page at rest on screen may:
 * from any other, the pages would glide back to it in the middle of a swipe.
 */
private class StaysPut(private val atRest: () -> Boolean) : ModifierNodeElement<StaysPut.Node>() {
    override fun create() = Node(atRest)
    override fun update(node: Node) { node.atRest = atRest }
    override fun equals(other: Any?) = other is StaysPut && other.atRest === atRest
    override fun hashCode() = atRest.hashCode()

    class Node(var atRest: () -> Boolean) : Modifier.Node(), BringIntoViewModifierNode {
        override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
            if (atRest()) (this as DelegatableNode).bringIntoView { boundsProvider()?.let { r -> requireLayoutCoordinates().localBoundingBoxOf(childCoordinates, false).topLeft.let(r::translate) } }
        }
    }
}

/**
 * Settles who gets a sideways swipe on a page.
 *
 * A list still coasting from a flick up or down takes the next touch for itself, to stop, so a swipe
 * sideways right after scrolling would do nothing. This hands such a swipe to the [pager].
 * A row that moves sideways itself keeps its swipes: reaching its end doesn't turn the page as well.
 */
private fun Modifier.sharesSwipes(pager: PagerState, turning: FlingBehavior, touch: SidewaysTouch): Modifier = composed {
    val scope = rememberCoroutineScope()
    val coasting = remember { Coasting() }
    val watch = remember(touch) {
        object : NestedScrollConnection {
            /** A row on the page moved with this finger. */
            var rowMoved = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.SideEffect && available.y != 0f) {
                    val step = ++coasting.steps
                    coasting.on = true
                    // Over once no further step comes, however it ended.
                    scope.launch { repeat(3) { withFrameNanos { } }; if (coasting.steps == step) coasting.on = false }
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.x != 0f) rowMoved = true
                return if (rowMoved || touch.always) Offset(available.x, 0f) else Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (rowMoved || touch.always) Velocity(available.x, 0f) else Velocity.Zero
        }
    }
    nestedScroll(watch).pointerInput(pager, turning) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            watch.rowMoved = false
            touch.kept = false
            touch.always = false
            val caught = coasting.on
            val steps = coasting.steps
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            // A list caught while it coasts uses up the touch this early, but so does anything that can be tapped.
            if (!down.isConsumed || !caught || touch.kept) return@awaitEachGesture
            val speed = VelocityTracker().apply { addPointerInputChange(down) }
            var moves: Channel<Float>? = null
            try {
                while (true) {
                    // Ahead of the list.
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    speed.addPointerInputChange(change)
                    val by = change.position - down.position
                    if (moves == null) {
                        // Held still, it may be about to drag a card.
                        if (!change.pressed || abs(by.y) > viewConfiguration.touchSlop || change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) break
                        if (abs(by.x) <= viewConfiguration.touchSlop) continue
                        // The list coasts on, so this finger is on something else.
                        if (coasting.steps > steps + 1) break
                        moves = Channel<Float>(Channel.UNLIMITED).also { m ->
                            scope.launch {
                                pager.scroll(MutatePriority.UserInput) { for (x in m) scrollBy(-x) }
                                val v = speed.calculateVelocity().x
                                pager.scroll { with(turning) { performFling(-v) } }
                            }
                        }
                    } else moves.trySend(change.positionChange().x)
                    if (!change.pressed) break
                    change.consume()
                }
            } finally {
                moves?.close()
            }
        }
    }
}

/** Whether a list on the page is moving up or down by itself. */
private class Coasting {
    var on = false
    var steps = 0
}

/** Which tabs there are: the app's own whose plugin is on and those of installed plugins, in the person's order. */
@Stable
internal class TabBarState(private val app: FitTrackApp, private val all: List<Tab>) {
    // Plugins that are off keep their place in the order.
    private var order by mutableStateOf(TabOrder.load(app, all))

    /** [scales]: an installed plugin brings a scale, which the Weigh in tab then is for. */
    fun shown(off: Set<String>, plugins: List<Tab>, scales: Boolean = false) = order.filter {
        if (it in Tab.entries) BuiltInPlugin.isShown(it, off) || (it.name == WeighInPlugin.TAB.key && scales) else it in plugins
    }

    fun reorder(shown: List<Tab>) { order = TabOrder.merge(order, shown); TabOrder.save(app, order) }
}
