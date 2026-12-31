package app.fittrack.ui

import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Space between the cards of a page. */
val FeedSpacing: Dp = 14.dp

private val ActionSize = 40.dp

/** The star that keeps a workout in the Favorites of its tab. */
@Composable
fun FavoriteButton(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, tint: Color = FitColors.TextSecondary) {
    IconButton(onClick = onToggle, modifier = modifier) {
        Icon(
            if (favorite) FitIcons.StarFilled else FitIcons.Star,
            if (favorite) tr("Remove from favorites") else tr("Add to favorites"),
            Modifier.size(22.dp),
            tint = if (favorite) FitColors.Warning else tint,
        )
    }
}

/** The first line of every workout: what kind it is, the share button, and the star in the top right corner. */
@Composable
fun WorkoutActionsRow(
    tag: String,
    color: Color,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    share: () -> ContentPack,
    modifier: Modifier = Modifier,
    tint: Color = FitColors.TextSecondary,
    /** Goes after the star, such as the trash can of an open workout. */
    last: @Composable () -> Unit = {},
) {
    // The buttons are bigger than the line and reach into the card's edge, so the star sits right in the corner.
    Row(modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f)) { Tag(tag, color) }
        Row(Modifier.offset(x = 9.dp)) {
            ShareContentButton(Modifier.requiredSize(ActionSize), tint = tint, build = share)
            FavoriteButton(favorite, onToggleFavorite, Modifier.requiredSize(ActionSize), tint = tint)
            last()
        }
    }
}

/** Starts a workout right from its card. */
@Composable
fun PlayButton(onClick: () -> Unit, color: Color, modifier: Modifier = Modifier, enabled: Boolean = true, contentColor: Color = FitColors.OnAccent, size: Dp = 48.dp) {
    FilledIconButton(
        onClick = onClick, enabled = enabled, modifier = modifier.size(size),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = contentColor),
    ) { Icon(FitIcons.Play, contentDescription = tr("Start"), Modifier.size(size * 0.42f)) }
}

/**
 * A workout to choose, the same on every tab: kind, share and star on top, then its name, its length
 * ([facts], such as "50 min · TSS 33") and what it is, with the play button on the right. [content] is
 * what the sport adds, such as the shape of the workout. A tap opens its [WorkoutSheet], where changing
 * it is. Without [onStart] there is nothing to start, as with a training plan.
 */
@Composable
fun WorkoutCard(
    tag: String,
    color: Color,
    title: String,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    share: () -> ContentPack,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    facts: String? = null,
    subtitle: String? = null,
    onStart: (() -> Unit)? = null,
    canStart: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    FitCard(modifier, onClick = onClick, padding = 18.dp) {
        WorkoutActionsRow(tag, color, favorite, onToggleFavorite, share)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                facts?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            onStart?.let { PlayButton(it, color, Modifier.padding(start = 14.dp), enabled = canStart) }
        }
        content()
    }
}

/**
 * A workout opened from its card, the same on every tab. [content] scrolls; the buttons in [start]
 * stay in view below it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutSheet(
    tag: String,
    color: Color,
    title: String,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    share: () -> ContentPack,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    /** Deletes the workout, once the user agrees; null when it can't be deleted. */
    onDelete: (() -> Unit)? = null,
    /** What the question before deleting says. */
    deleteText: String = "",
    start: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    FitSheet(onDismissRequest = onDismiss) {
        // On the cover screen the sheet is the whole page: Start stays at the bottom of the glass.
        val cover = LocalCoverScreen.current
        Column(Modifier.then(if (cover) Modifier.weight(1f) else Modifier).padding(horizontal = 24.dp).navigationBarsPadding()) {
            Column(
                Modifier.weight(1f, fill = cover).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(FeedSpacing),
            ) {
                WorkoutActionsRow(tag, color, favorite, onToggleFavorite, share) {
                    onDelete?.let { DeleteButton(tr("Delete workout"), title, deleteText, it, Modifier.requiredSize(ActionSize), tint = FitColors.TextSecondary) }
                }
                Text(title, style = MaterialTheme.typography.headlineMedium)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = FitColors.TextSecondary)
                content()
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = start)
        }
    }
}

/** What the Favorites section says while nothing is starred. */
@Composable
fun FavoritesHint() = FitCard {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(FitIcons.Star, null, Modifier.size(20.dp), tint = FitColors.Warning)
        Spacer(Modifier.width(10.dp))
        Text(tr("Tap the star on any workout to keep it here."), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The share button at the end of a finished workout's row. */
@Composable
fun ShareRowButton(onClick: () -> Unit) = IconButton(onClick = onClick, modifier = Modifier.padding(start = 4.dp).offset(x = 8.dp).size(ActionSize)) {
    Icon(FitIcons.Share, contentDescription = tr("Share"), tint = FitColors.TextSecondary)
}

/** Says what a route file gives away before it leaves the phone. */
@Composable
fun ShareRouteDialog(name: String, onShare: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = FitColors.Card,
    title = { Text(tr("Share the route?")) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(tr("The GPX file opens in Strava, Garmin Connect, map apps and others."), style = MaterialTheme.typography.bodyMedium)
            Text(tr("It holds the whole route with times, also where you started and finished, which may be your home. Heart rate, cadence and power are in it if they were recorded."), style = MaterialTheme.typography.bodyMedium)
        }
    },
    confirmButton = { TextButton(onClick = { onDismiss(); onShare() }) { Text(tr("Share")) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
)
