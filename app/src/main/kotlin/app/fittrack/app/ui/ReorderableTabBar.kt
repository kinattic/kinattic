package app.fittrack.app.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.fittrack.app.Tab
import app.fittrack.ui.FitColors
import kotlin.math.roundToInt

/**
 * The user's order of the bottom tabs. Kept in a "plugin." prefs file so whole-app
 * backups carry it. Stored as tab names; names that no longer exist are dropped
 * and tabs added in later versions go at the end, so the saved order never breaks.
 */
object TabOrder {
    const val PREFS = "plugin.app.navigation"
    const val KEY = "tabOrder"

    /** [known]: every tab there is, those of installed plugins included. */
    fun parse(raw: String?, known: List<Tab> = Tab.entries): List<Tab> {
        val saved = raw.orEmpty().split(',').mapNotNull { n -> known.firstOrNull { it.name == n.trim() } }.distinct()
        return saved + known.filter { it !in saved }
    }

    fun format(order: List<Tab>): String = order.joinToString(",") { it.name }

    fun load(context: Context, known: List<Tab> = Tab.entries): List<Tab> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null), known)

    fun save(context: Context, order: List<Tab>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, format(order)).apply()
    }

    /** New full order after the [shown] tabs were rearranged; tabs of plugins that are off keep their place. */
    fun merge(full: List<Tab>, shown: List<Tab>): List<Tab> {
        val next = shown.iterator()
        return full.map { if (it in shown) next.next() else it }
    }

    /** [order] with the tab at [from] moved to [to]. */
    fun move(order: List<Tab>, from: Int, to: Int): List<Tab> =
        if (from == to || from !in order.indices || to !in order.indices) order
        else order.toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * Bottom tab bar whose buttons can be rearranged: long press one, then drag it
 * sideways and the others make room. A tap still switches tabs. [compact] gives the
 * slim icon-only look used on the Galaxy Z Flip cover screen.
 */
@Composable
fun ReorderableTabBar(
    tabs: List<Tab>,
    selected: Tab,
    onSelect: (Tab) -> Unit,
    onReorder: (List<Tab>) -> Unit,
    compact: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    // Local copy while a drag is in progress; follows [tabs] otherwise.
    var order by remember(tabs) { mutableStateOf(tabs) }
    var dragging by remember { mutableStateOf<Tab?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rowWidth by remember { mutableIntStateOf(0) }
    val commit by rememberUpdatedState(onReorder)
    // One highlight pill that glides to the selected tab, rather than each button lighting up.
    val selectedIndex = order.indexOf(selected)
    val pillAt by animateFloatAsState(
        selectedIndex.coerceAtLeast(0).toFloat(),
        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
        label = "pill",
    )
    val accent = FitColors.Accent

    Row(
        Modifier
            .fillMaxWidth()
            .background(FitColors.Card)
            .windowInsetsPadding(
                if (compact) WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                else WindowInsets.navigationBars,
            )
            .height(if (compact) 52.dp else 60.dp)
            .padding(horizontal = if (compact) 8.dp else 4.dp)
            .onSizeChanged { rowWidth = it.width }
            .drawBehind {
                // While the selected tab itself is being dragged it carries its own pill.
                if (selectedIndex < 0 || order.isEmpty() || dragging == selected) return@drawBehind
                val slot = size.width / order.size
                val pill = if (compact) Size(slot - 8.dp.toPx(), 40.dp.toPx()) else Size(52.dp.toPx(), 32.dp.toPx())
                drawRoundRect(
                    accent,
                    topLeft = Offset(slot * (pillAt + 0.5f) - pill.width / 2, (size.height - pill.height) / 2),
                    size = pill,
                    cornerRadius = CornerRadius(pill.height / 2),
                )
            },
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        order.forEach { t ->
            // key() keeps each button's gesture alive while it changes place in the row.
            key(t) {
                val isDragged = dragging == t
                val lift by animateFloatAsState(if (isDragged) 1.12f else 1f, label = "lift")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationX = if (isDragged) dragOffset else 0f
                            scaleX = lift
                            scaleY = lift
                        }
                        .pointerInput(t, tabs) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    dragging = t
                                    dragOffset = 0f
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.x
                                    val slot = if (order.isEmpty()) 0f else rowWidth.toFloat() / order.size
                                    if (slot <= 0f) return@detectDragGesturesAfterLongPress
                                    val from = order.indexOf(t)
                                    // Move one slot each time the button passes halfway over a neighbour.
                                    val steps = (dragOffset / slot).roundToInt()
                                    val to = (from + steps).coerceIn(0, order.lastIndex)
                                    if (to != from) {
                                        order = TabOrder.move(order, from, to)
                                        dragOffset -= (to - from) * slot
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    dragging = null
                                    dragOffset = 0f
                                    if (order != tabs) commit(order)
                                },
                                onDragCancel = {
                                    dragging = null
                                    dragOffset = 0f
                                    if (order != tabs) commit(order)
                                },
                            )
                        }
                        // No caption under the icons (each screen has its title); the name is still
                        // read out by screen readers from the icon, and the selected state with it.
                        .selectable(
                            selected = t == selected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) { onSelect(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    TabButton(t, on = t == selected, lifted = isDragged, compact = compact)
                }
            }
        }
    }
}

@Composable
private fun TabButton(t: Tab, on: Boolean, lifted: Boolean, compact: Boolean) {
    val tint by animateColorAsState(if (on) Color.White else if (lifted) FitColors.TextPrimary else FitColors.TextSecondary, label = "tint")
    // The gliding pill behind the row marks the selected tab; a lifted button gets its own.
    val pill = when {
        lifted && on -> FitColors.Accent
        lifted -> FitColors.TextSecondary.copy(alpha = 0.35f)
        else -> Color.Transparent
    }
    if (compact) {
        Box(
            Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 4.dp).clip(CircleShape).background(pill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(t.icon, contentDescription = t.label, tint = tint, modifier = Modifier.size(22.dp))
        }
        return
    }
    Box(
        Modifier.width(52.dp).height(32.dp).clip(CircleShape).background(pill),
        contentAlignment = Alignment.Center,
    ) {
        Icon(t.icon, contentDescription = t.label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/**
 * Maps the swipeable tab pager's pages to tabs. The pager has [PAGE_COUNT] pages that
 * repeat the tab order over and over, and starts in the middle, so swiping keeps
 * going round in both directions.
 */
object TabPager {
    const val PAGE_COUNT = 70_000

    fun tabAt(order: List<Tab>, page: Int): Tab = order[Math.floorMod(page, order.size)]

    fun startPage(order: List<Tab>, tab: Tab): Int {
        val middle = PAGE_COUNT / 2
        return middle - Math.floorMod(middle, order.size) + order.indexOf(tab).coerceAtLeast(0)
    }

    /** Page showing [tab] closest to [current], so a tap moves at most half a lap. */
    fun pageFor(order: List<Tab>, tab: Tab, current: Int): Int {
        val n = order.size
        val idx = order.indexOf(tab).coerceAtLeast(0)
        var delta = Math.floorMod(idx - Math.floorMod(current, n), n)
        if (delta > n / 2) delta -= n
        val target = current + delta
        // Far from the middle after a very long session: jump back there.
        return if (target < n || target >= PAGE_COUNT - n) startPage(order, tab) else target
    }
}
