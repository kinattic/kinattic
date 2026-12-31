package app.fittrack.ui


import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Big screen title with an optional eyebrow line above it and actions on the right. No page draws a
 * back button: the phone's back does it, so a page with something behind it needs a BackHandler.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                eyebrow?.let { Text(it.uppercase(), style = EyebrowStyle, color = FitColors.TextSecondary) }
                Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // Same colour for the buttons of every page.
            CompositionLocalProvider(LocalContentColor provides FitColors.TextSecondary) { actions() }
        }
    }
}

/** Section title inside a scrolling feed, with an optional text action. */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    // As tall with an action as without, so every section keeps the same distance to its cards.
    Row(modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** The basic surface of the app: a rounded card, charcoal or white. */
@Composable
fun FitCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = FitColors.Card,
    padding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/**
 * A card painted with a gradient, for the main action or highlight of a screen. Its text is white in
 * both looks of the app; [deep] = false is for [FitColors.HeroGradient], where text follows the look.
 */
@Composable
fun HeroCard(
    brush: Brush,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 22.dp,
    deep: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val card = @Composable {
        Column(
            modifier
                .clip(shape)
                .background(brush)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
    if (deep) OnColor(card) else card()
}

/** The empty part of a bar or ring, on a card of either kind. */
val TrackColor: Color
    @Composable get() = if (LocalOnColor.current) Color.White.copy(alpha = 0.08f) else FitColors.TextPrimary.copy(alpha = 0.08f)

/** Small rounded label, e.g. a workout category or a connection state. */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false, fontSize: TextUnit = 10.sp) {
    Text(
        text.uppercase(),
        style = EyebrowStyle.copy(fontSize = fontSize, letterSpacing = 1.2.sp),
        color = if (filled) Color.White else color,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(if (filled) color else color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** A number with its label above and unit beside it. */
@Composable
fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    valueSize: TextUnit = 26.sp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Column(modifier) {
        // Long labels (e.g. "GRASA SUBCUTÁNEA") shrink to stay whole on one line instead of being cut.
        Text(
            label.uppercase(), style = EyebrowStyle.copy(fontSize = 10.sp, letterSpacing = 0.12.em), color = labelColor, maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.sp, stepSize = 0.5.sp),
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1, softWrap = false,
                // Long numbers shrink to fit their column instead of being cut off.
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = valueSize),
                modifier = Modifier.weight(1f, fill = false),
            )
            unit?.let { Text(" $it", style = MaterialTheme.typography.bodySmall, color = labelColor, modifier = Modifier.padding(bottom = 4.dp), maxLines = 1) }
        }
    }
}

/**
 * A row of [Stat]s spread across the card: the first sits at the left edge, the last at the right
 * edge and the rest are evenly spaced between, so the numbers use the whole width instead of
 * bunching into equal left-aligned columns. When they don't fit at full size, the space is shared
 * out (short ones keep their size) and long values shrink.
 *
 * Pass [columns] when several rows are stacked in one card: every row then uses the same equal
 * columns (first column left, last right, the others centred), so the stats line up down the card.
 */
@Composable
fun StatRow(modifier: Modifier = Modifier, columns: Int = 0, gap: Dp = 12.dp, content: @Composable () -> Unit) {
    Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
        val width = constraints.maxWidth
        if (measurables.isEmpty()) return@Layout layout(width, 0) {}
        val n = measurables.size
        val gapPx = gap.roundToPx()
        if (columns > 0) {
            val cell = (width - gapPx * (columns - 1)) / columns
            val placeables = measurables.map { it.measure(Constraints(maxWidth = cell.coerceAtLeast(0), maxHeight = constraints.maxHeight)) }
            return@Layout layout(width, placeables.maxOf { it.height }) {
                placeables.forEachIndexed { i, p ->
                    val col = i.coerceAtMost(columns - 1)
                    val left = col * (cell + gapPx)
                    val x = when (col) {
                        0 -> left
                        columns - 1 -> left + cell - p.width
                        else -> left + (cell - p.width) / 2
                    }
                    p.placeRelative(x, 0)
                }
            }
        }
        val available = (width - gapPx * (n - 1)).coerceAtLeast(0)
        val natural = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val widths = natural.toIntArray()
        if (natural.sum() > available) {
            // Share the space: items narrower than an equal share keep their width, the rest split what is left.
            var left = available
            val open = natural.indices.toMutableList()
            var changed = true
            while (changed && open.isNotEmpty()) {
                changed = false
                val share = left / open.size
                for (i in open.toList()) if (natural[i] <= share) { widths[i] = natural[i]; left -= natural[i]; open.remove(i); changed = true }
            }
            if (open.isNotEmpty()) open.forEach { widths[it] = left / open.size }
        }
        val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints(maxWidth = widths[i].coerceAtLeast(0), maxHeight = constraints.maxHeight)) }
        val height = placeables.maxOf { it.height }
        layout(width, height) {
            if (n == 1) { placeables[0].placeRelative(0, 0); return@layout }
            val space = (width - placeables.sumOf { it.width }).coerceAtLeast(0).toFloat() / (n - 1)
            var x = 0f
            placeables.forEach { p -> p.placeRelative(x.roundToInt(), 0); x += p.width + space }
        }
    }
}

/** Circular progress with content in the middle. */
@Composable
fun RingProgress(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    stroke: Dp = 12.dp,
    track: Color = TrackColor,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val tl = Offset(s / 2, s / 2)
            drawArc(track, -90f, 360f, false, tl, arcSize, style = Stroke(s))
            val sweep = 360f * progress.coerceIn(0f, 1f)
            if (sweep > 0f) drawArc(color, -90f, sweep, false, tl, arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

/** Thin rounded progress bar. */
@Composable
fun BarProgress(progress: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(TrackColor)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).clip(CircleShape).background(color))
    }
}

/** A round tinted badge holding an icon. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 44.dp, filled: Boolean = false) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 3)).background(if (filled) Color.White.copy(alpha = 0.2f) else color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) Color.White else color, modifier = Modifier.size(size * 0.55f))
    }
}

/** One row of a list card: badge, title and subtitle, a trailing value, and a button such as [ShareRowButton]. */
@Composable
fun ListRow(
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    // An action takes room, so the text may then use a second line.
    subtitleLines: Int = if (action != null) 2 else 1,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis)
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false) }
        action?.invoke()
    }
}
