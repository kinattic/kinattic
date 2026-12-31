package app.fittrack.shared.ble

import app.fittrack.plugin.SensorKind

/** A device the person paired, as the settings and Home show it, whichever plugin talks to it. */
data class PairedDevice(val address: String, val name: String)

/** Readings shown on the devices screen before and during a ride. */
data class LiveReadings(val powerW: Int? = null, val cadenceRpm: Int? = null, val heartRate: Int? = null)

/** What a device with these services can be among the shared sensors. A trainer is paired on its own. */
fun Set<DeviceRole>.sensorKinds(): Set<SensorKind> = mapNotNull {
    when (it) {
        DeviceRole.HEART_RATE -> SensorKind.HEART_RATE
        DeviceRole.POWER_METER -> SensorKind.POWER
        DeviceRole.CADENCE_SENSOR -> SensorKind.CADENCE_SPEED
        DeviceRole.TRAINER -> null
    }
}.toSet()
