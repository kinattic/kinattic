package app.fittrack.smarttrainer.android.ui

import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.fittrack.ui.holdToRepeat
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.ScreenHeader
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

fun formatSpeed(kmh: Double, miles: Boolean) =
    if (miles) String.format(Locale.ROOT, "%.1f mph", kmh / 1.609344) else String.format(Locale.ROOT, "%.1f km/h", kmh)

fun formatDistance(m: Double, miles: Boolean) =
    if (miles) String.format(Locale.ROOT, "%.2f mi", m / 1609.344) else String.format(Locale.ROOT, "%.2f km", m / 1000)

@Composable
fun TopBar(title: String) {
    ScreenHeader(title, Modifier.padding(horizontal = 16.dp))
}

/** A live ride number in its own card, with average and best underneath. */
@Composable
fun MetricTile(
    label: String,
    value: String,
    unit: String,
    avg: String? = null,
    best: String? = null,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    FitCard(modifier, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
            Text(label.uppercase(), style = EyebrowStyle.copy(fontSize = 11.sp), color = FitColors.TextSecondary, modifier = Modifier.padding(start = 6.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 40.sp, fontWeight = FontWeight.Black)
            Text(" $unit", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
        }
        if (avg != null || best != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                avg?.let { Text(tr("avg {0}", it), style = MaterialTheme.typography.bodySmall) }
                best?.let { Text(tr("max {0}", it), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

/** Held down, the target power moves by at most one step in this time, so the resistance does not run away from the rider. */
private const val TARGET_REPEAT_MS = 200L

/** Round icon button used for the +/- target controls. */
@Composable
fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick, modifier = Modifier.size(52.dp).holdToRepeat(fastestMs = TARGET_REPEAT_MS, onStep = onClick),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White),
    ) { Icon(icon, description) }
}
