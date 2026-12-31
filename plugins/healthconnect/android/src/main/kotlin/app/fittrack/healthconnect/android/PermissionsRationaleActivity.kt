package app.fittrack.healthconnect.android

import app.fittrack.plugin.tr

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitTheme

/** The privacy note Health Connect links to from its permission screen. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FitTheme {
                Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(tr("How KinAttic uses your health data"), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            tr("KinAttic reads steps, distance, heart rate, blood oxygen, sleep, workouts, active calories, ") +
                                tr("weight and body fat that your band, watch or other apps saved in Health Connect.") + " " +
                                tr("It also reads the steps this phone counts itself."),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            tr("It copies them into a file on this phone to show your dashboard, trends and goal projections. ") +
                                tr("Nothing is uploaded or shared, and KinAttic never writes to Health Connect."),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(tr("You can remove access at any time in Health Connect settings."), style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { finish() }) { Text(tr("Close")) }
                    }
                }
            }
        }
    }
}
