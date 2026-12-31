package app.fittrack.sensors.android

import kotlinx.coroutines.flow.Flow
import app.fittrack.plugin.latest
import app.fittrack.plugin.I18n
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Record
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.HostState
import app.fittrack.plugin.tr

import android.content.Context
import app.fittrack.plugin.Capability
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.SourcePlugin

/**
 * Bluetooth sensors plugin: owns every paired monitoring device and lends their readings to all
 * activity plugins through [PluginContext.sensors]. The activity plugins store what each device
 * recorded with their sessions and use it for energy estimates.
 *
 * The hub is created before any plugin is attached (the host hands it to the others), so it
 * takes its settings in the constructor.
 */
class SensorsPlugin(appContext: Context, settings: PluginSettings, log: (String) -> Unit) : SourcePlugin {
    override val manifest = PluginManifest(
        id = ID,
        name = tr("Bluetooth sensors"),
        version = VERSION,
        description = tr("Heart rate straps, power meters and cadence/speed sensors, shared by every workout."),
        produces = setOf(Metric.HEART_RATE, Metric.POWER, Metric.CADENCE, Metric.SPEED),
        capabilities = setOf(Capability.BLUETOOTH),
        roles = setOf(PluginRole.SOURCE),
        look = PluginLook("heart", light = "#C8234F", dark = "#FF4D7E"),
        brings = tr("Heart rate straps, power meters and cadence sensors"),
        collects = tr("Heart rate straps, power meters, cadence/speed sensors, shared by every workout"),
        usedByWorkouts = true,
    )

    val hub = BleSensorHub(appContext, settings, log)

    override fun status(records: List<Record>): PluginStatus {
        val sensors = hub.devices.value
        if (sensors.isEmpty()) return PluginStatus(PluginStatus.State.NEEDED, tr("Pair as many devices as you like"), tr("Pair"))
        return PluginStatus(
            if (sensors.any { it.connected }) PluginStatus.State.READY else PluginStatus.State.PARTIAL,
            sensors.joinToString { it.name + if (it.connected) tr(" (on)") else "" } +
                if (records.none { it is ProfileRecord }) tr(" · add your body profile for heart rate calories") else "",
            tr("Manage"),
        )
    }

    override fun homeNumbers(records: List<Record>, nowMs: Long): CardNumbers {
        val sensors = hub.devices.value
        fun n(m: Metric) = sensors.latest(m)?.let { String.format(I18n.locale, "%.0f", it) }
        return CardNumbers(
            listOf(
                CardStat(tr("Connected"), sensors.count { it.connected }.toString()),
                CardStat(tr("Heart rate"), n(Metric.HEART_RATE), "bpm"),
                CardStat(tr("Power"), n(Metric.POWER), "W"),
            ),
        )
    }

    override val changes: Flow<Any?> get() = hub.devices
    override fun attach(context: PluginContext) = Unit

    override fun onHostState(state: HostState) {
        hub.setEnabled(state.enabled)
        hub.setForeground(state.visible)
    }

    override fun detach() {}

    companion object {
        const val ID = "app.fittrack.source.sensors"
        const val VERSION = "0.2.0"
        /** The single-strap plugin this replaced; its pairing is migrated. */
        const val LEGACY_HR_ID = "app.fittrack.source.heartrate"
    }
}
