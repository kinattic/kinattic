package app.fittrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.tr
import app.fittrack.shared.BandHeartRate

/** On the page of a finished workout without a strap: fetches what the band measured. */
@Composable
fun BandHeartRateCard(message: String?, color: Color, onFetch: () -> Unit, onOpenBand: () -> Unit) {
    FitCard(padding = 16.dp) {
        Text(tr("Heart rate from your band"), style = MaterialTheme.typography.titleMedium)
        Text(
            tr("No strap recorded this workout. If you wore your band, KinAttic looks for the heart rate it measured for a few minutes after you finish. You can also fetch it here once the band has synced."),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onFetch, colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = FitColors.OnAccent)) { Text(tr("Get band heart rate")) }
            TextButton(onClick = onOpenBand) { Text(tr("Band settings")) }
        }
        message?.let { BandMessage(it) }
    }
}

/** What the last lookup of the band's heart rate found. */
@Composable
fun BandMessage(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)

/** During a workout with only a band: why the heart rate is late, or missing. */
@Composable
fun BandLiveNote(devices: List<SensorDevice>, hasHeartRate: Boolean) {
    if (!BandHeartRate.isOnlySource(devices)) return
    Text(
        if (hasHeartRate) tr("Heart rate from your band arrives a few minutes late.")
        else tr("Waiting for your band's heart rate. If none arrives after a few minutes, check the band in Settings › Devices."),
        style = MaterialTheme.typography.bodySmall,
    )
}
