package app.fittrack.app.ui

import app.fittrack.shared.android.BlePermissions
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.ClipboardManager
import android.content.ClipData
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.latest
import app.fittrack.shared.ble.sensorKinds
import app.fittrack.shared.android.BleScanner
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.LiveReadings
import app.fittrack.shared.ble.PairedDevice
import app.fittrack.shared.android.ScannedDevice
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Stat
import kotlinx.coroutines.flow.catch

private enum class ScanFor { TRAINER, SENSOR }

/**
 * The one place to pair devices, opened from every activity tab: the smart trainer (rides) and
 * any number of shared sensors (heart rate straps, power meters, cadence/speed sensors) that
 * every workout connects to and records.
 */
@Composable
fun DevicesScreen(
    trainer: PairedDevice?,
    trainerStatus: LinkStatus?,
    live: LiveReadings,
    sensors: List<SensorDevice>,
    onPairTrainer: (ScannedDevice) -> Unit,
    onForgetTrainer: () -> Unit,
    onPairSensor: (ScannedDevice) -> Unit,
    onForgetSensor: (address: String) -> Unit,
    trainerLog: () -> List<String>,
    /** The switches of the plugins behind this page, shown at its end. */
    switches: @Composable () -> Unit = {},
    /** Bluetooth was just allowed. */
    onAllowed: () -> Unit = {},
) {
    var scanning by remember { mutableStateOf<ScanFor?>(null) }
    val context = LocalContext.current
    var wanted by remember { mutableStateOf<ScanFor?>(null) }
    // Without the permission the search still opens, and says what is missing.
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (BlePermissions.hasBluetooth(context)) onAllowed()
        scanning = wanted
    }
    fun scan(what: ScanFor) { if (BlePermissions.hasBluetooth(context)) scanning = what else { wanted = what; permissions.launch(BlePermissions.required) } }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            ScreenHeader(
                when (scanning) { ScanFor.TRAINER -> tr("Find trainer"); ScanFor.SENSOR -> tr("Find a device"); null -> tr("Devices") },
                eyebrow = tr("Pairing"),
            )
            when (scanning) {
                ScanFor.TRAINER -> ScanList(setOf(DeviceRole.TRAINER), exclude = emptySet()) { onPairTrainer(it); scanning = null }
                ScanFor.SENSOR -> ScanList(
                    setOf(DeviceRole.HEART_RATE, DeviceRole.POWER_METER, DeviceRole.CADENCE_SENSOR),
                    exclude = setOfNotNull(trainer?.address) + sensors.map { it.address },
                ) { onPairSensor(it); scanning = null }
                null -> DeviceList(trainer, trainerStatus, live, sensors, ::scan, onForgetTrainer, onForgetSensor, trainerLog, switches)
            }
        }
    }
    if (scanning != null) androidx.activity.compose.BackHandler { scanning = null }
}

@Composable
private fun DeviceList(
    trainer: PairedDevice?,
    trainerStatus: LinkStatus?,
    live: LiveReadings,
    sensors: List<SensorDevice>,
    onScan: (ScanFor) -> Unit,
    onForgetTrainer: () -> Unit,
    onForgetSensor: (String) -> Unit,
    trainerLog: () -> List<String>,
    switches: @Composable () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val power = live.powerW ?: sensors.latest(Metric.POWER)?.toInt()
                val cadence = live.cadenceRpm ?: sensors.latest(Metric.CADENCE)?.toInt()
                val heart = sensors.latest(Metric.HEART_RATE)?.toInt() ?: live.heartRate
                LiveStat(tr("Power"), power?.toString() ?: "–", "W", FitColors.Cycling, Modifier.weight(1f))
                LiveStat(tr("Cadence"), cadence?.toString() ?: "–", "rpm", FitColors.Nutrition, Modifier.weight(1f))
                LiveStat(tr("Heart"), heart?.toString() ?: "–", "bpm", FitColors.Strength, Modifier.weight(1f))
            }
        }

        item { SectionTitle(tr("Smart trainer")) }
        item {
            FitCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val up = trainerStatus?.state == LinkStatus.State.CONNECTED
                    IconBadge(FitIcons.Bike, if (up) FitColors.Nutrition else FitColors.Cycling)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(trainer?.name ?: tr("FTMS trainer"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                trainer == null -> tr("Needed for rides. Controls resistance in ERG workouts.")
                                up -> tr("Connected")
                                else -> trainerStatus?.error ?: tr("Connecting… pedal to wake it up")
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (trainer != null) TextButton(onClick = onForgetTrainer) { Text(tr("Forget")) }
                    else OutlinedButton(onClick = { onScan(ScanFor.TRAINER) }) { Text(tr("Pair")) }
                }
                // Below, so that a long name has room.
                if (trainer != null) OutlinedButton(onClick = { onScan(ScanFor.TRAINER) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Change trainer")) }
            }
        }
        if (trainer != null) item {
            val context = LocalContext.current
            FitCard(padding = 16.dp, color = FitColors.CardRaised) {
                Text(tr("Something doesn't work?"), style = MaterialTheme.typography.titleMedium)
                Text(tr("Copy the connection log and send it to whoever helps you. It lists what the phone and the trainer said to each other lately."), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("KinAttic", trainerLog().joinToString("\n").ifEmpty { "-" }))
                }) { Text(tr("Copy connection log")) }
            }
        }

        item { SectionTitle(tr("Sensors"), action = tr("+ Pair device"), onAction = { onScan(ScanFor.SENSOR) }) }
        item {
            Text(
                tr("Pair as many as you like. Every workout (rides, gym, runs) connects to all of them and saves what each one records. ") +
                    tr("Heart rate makes calories follow your real effort."),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (sensors.isEmpty()) item {
            FitCard(padding = 16.dp, onClick = { onScan(ScanFor.SENSOR) }) {
                ListRow(FitIcons.Heart, FitColors.Strength, tr("No sensors yet"), tr("Pair a heart rate strap, power meter or cadence/speed sensor"))
                Button(onClick = { onScan(ScanFor.SENSOR) }) { Text(tr("Pair a device")) }
            }
        }
        items(sensors, key = { it.address }) { d ->
            FitCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(iconFor(d.kinds), if (d.connected) FitColors.Nutrition else FitColors.TextSecondary)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            d.kinds.joinToString { it.label } + " · " + when {
                                d.connected && d.latest.isNotEmpty() -> d.latest.entries.joinToString(" ") { (m, v) -> fmt(m, v) }
                                d.connected -> tr("connected")
                                else -> d.error ?: tr("connecting… wake it up")
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = { onForgetSensor(d.address) }) { Text(tr("Forget")) }
                }
            }
        }
        if (sensors.isNotEmpty()) item {
            OutlinedButton(onClick = { onScan(ScanFor.SENSOR) }, modifier = Modifier.fillMaxWidth()) { Text(tr("+ Pair another device")) }
        }
        item {
            Text(
                tr("A dedicated power meter, cadence sensor or strap takes priority over the trainer's own readings during a ride."),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item { FitCard(padding = 16.dp) { switches() } }
    }
}

private fun iconFor(kinds: Set<SensorKind>) = when {
    SensorKind.HEART_RATE in kinds -> FitIcons.Heart
    SensorKind.POWER in kinds -> FitIcons.Bolt
    else -> FitIcons.Bluetooth
}

private fun fmt(m: Metric, v: Double) = when (m) {
    Metric.HEART_RATE -> "${v.toInt()} bpm"
    Metric.POWER -> "${v.toInt()} W"
    Metric.CADENCE -> "${v.toInt()} rpm"
    Metric.SPEED -> String.format(I18n.locale, "%.1f km/h", v)
    else -> ""
}

/** Kinds a scanned device can serve as a shared sensor. */
fun ScannedDevice.sensorKinds(): Set<SensorKind> = roles.sensorKinds()

@Composable
private fun ScanList(roles: Set<DeviceRole>, exclude: Set<String>, onPick: (ScannedDevice) -> Unit) {
    val context = LocalContext.current
    var devices by remember { mutableStateOf(emptyList<ScannedDevice>()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(roles) {
        BleScanner(context).scan(roles)
            .catch { error = it.message }
            .collect { devices = it }
    }
    val shown = devices.filter { it.address !in exclude && (DeviceRole.TRAINER in roles || it.sensorKinds().isNotEmpty()) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(
                error ?: if (shown.isEmpty()) tr("Scanning… wake the device up (pedal, or wear the strap).") else tr("Tap a device to pair it."),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        items(shown, key = { it.address }) { d ->
            FitCard(padding = 16.dp, onClick = { onPick(d) }) {
                val what = if (DeviceRole.TRAINER in roles) tr("Smart trainer") else d.sensorKinds().joinToString { it.label }
                ListRow(FitIcons.Bluetooth, FitColors.Cycling, d.name, what, trailing = tr("{0} dBm", d.rssi))
            }
        }
    }
}

@Composable
private fun LiveStat(label: String, value: String, unit: String, color: Color, modifier: Modifier) {
    FitCard(modifier, padding = 14.dp) {
        Stat(label, value, unit = unit, valueSize = 24.sp, color = color)
    }
}

/** The devices card every activity tab shows (Ride, Train, ...): all paired devices with live dots. */
@Composable
fun DevicesCard(trainer: PairedDevice?, trainerConnected: Boolean, sensors: List<SensorDevice>, onClick: () -> Unit) {
    FitCard(onClick = onClick, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Bluetooth, FitColors.Cycling)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(tr("Devices"), style = MaterialTheme.typography.titleSmall)
                Text(
                    if (trainer == null && sensors.isEmpty()) tr("Tap to pair a trainer, heart rate strap, power meter or cadence sensor")
                    else (listOfNotNull(trainer?.let { tr("Trainer: {0}", it.name) }) + sensors.map { d ->
                        d.name + (d.latest[Metric.HEART_RATE]?.let { " ${it.toInt()} bpm" } ?: "")
                    }).joinToString(),
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (trainer != null) Dot(trainerConnected)
            sensors.forEach { Dot(it.connected) }
        }
    }
}

@Composable
private fun Dot(on: Boolean) {
    Box(Modifier.padding(start = 4.dp).size(8.dp).clip(CircleShape).background(if (on) FitColors.Nutrition else FitColors.Outline))
}
