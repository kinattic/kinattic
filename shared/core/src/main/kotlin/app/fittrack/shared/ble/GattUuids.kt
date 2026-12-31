package app.fittrack.shared.ble

import java.util.UUID

/** Bluetooth SIG assigned numbers used by the smart trainer plugin. */
object GattUuids {
    private fun sig(short: Int): UUID =
        UUID.fromString(String.format("%08x-0000-1000-8000-00805f9b34fb", short))

    // Services
    val FITNESS_MACHINE: UUID = sig(0x1826)
    val CYCLING_POWER: UUID = sig(0x1818)
    val CYCLING_SPEED_CADENCE: UUID = sig(0x1816)
    val HEART_RATE: UUID = sig(0x180D)
    val BATTERY: UUID = sig(0x180F)

    // Fitness Machine (FTMS)
    val FTMS_FEATURE: UUID = sig(0x2ACC)
    val INDOOR_BIKE_DATA: UUID = sig(0x2AD2)
    val TRAINING_STATUS: UUID = sig(0x2AD3)
    val SUPPORTED_RESISTANCE_RANGE: UUID = sig(0x2AD6)
    val SUPPORTED_POWER_RANGE: UUID = sig(0x2AD8)
    val FTMS_CONTROL_POINT: UUID = sig(0x2AD9)
    val FTMS_STATUS: UUID = sig(0x2ADA)

    // Cycling Power
    val CYCLING_POWER_MEASUREMENT: UUID = sig(0x2A63)
    val CYCLING_POWER_FEATURE: UUID = sig(0x2A65)

    // Cycling Speed and Cadence
    val CSC_MEASUREMENT: UUID = sig(0x2A5B)

    // Heart Rate
    val HEART_RATE_MEASUREMENT: UUID = sig(0x2A37)

    // Battery
    val BATTERY_LEVEL: UUID = sig(0x2A19)

    /** Client Characteristic Configuration descriptor, written to enable notify/indicate. */
    val CCCD: UUID = sig(0x2902)
}

/** What a scanned device can do for a ride. One device may fill several roles. */
enum class DeviceRole(val service: UUID) {
    TRAINER(GattUuids.FITNESS_MACHINE),
    POWER_METER(GattUuids.CYCLING_POWER),
    CADENCE_SENSOR(GattUuids.CYCLING_SPEED_CADENCE),
    HEART_RATE(GattUuids.HEART_RATE);

    companion object {
        fun fromServices(services: Collection<UUID>): Set<DeviceRole> =
            entries.filter { it.service in services }.toSet()
    }
}
