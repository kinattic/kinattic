package app.fittrack.shared.android

import app.fittrack.plugin.tr

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import app.fittrack.shared.ble.DeviceRole
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

data class ScannedDevice(
    val address: String,
    val name: String,
    val rssi: Int,
    /** Roles advertised. A trainer often also offers power, and sometimes heart rate. */
    val roles: Set<DeviceRole>,
)

/** Scans for trainers, power meters, cadence sensors and heart rate straps. */
@SuppressLint("MissingPermission")
class BleScanner(private val context: Context) {

    /** Devices this phone already knows, by address: connected ones (whichever app holds them) are true, merely paired ones false. They often don't advertise. */
    fun known(): Map<ScannedDevice, Boolean> {
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return emptyMap()
        val connected = manager.getConnectedDevices(BluetoothProfile.GATT)
        val paired = manager.adapter?.bondedDevices.orEmpty()
        return (connected + paired).distinctBy { it.address }
            .associate { d -> ScannedDevice(d.address, d.name ?: d.address, 0, emptySet()) to connected.any { it.address == d.address } }
    }

    fun scan(roles: Set<DeviceRole> = DeviceRole.entries.toSet()): Flow<List<ScannedDevice>> = scanServices(roles.map { it.service })

    /** Anything that advertises one of [services] or whose name starts with one of [names], for devices described by an installed plugin. With [maker], a company number and the first bytes of its data, only devices that advertise these too. [onSeen] gets every signal received, wanted or not. */
    fun scanServices(services: List<UUID>, names: List<String> = emptyList(), maker: Pair<Int, ByteArray>? = null, onSeen: (ScanResult) -> Unit = {}): Flow<List<ScannedDevice>> = callbackFlow {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) {
            close(GattException(tr("Bluetooth is off or unavailable")))
            return@callbackFlow
        }
        val found = LinkedHashMap<String, ScannedDevice>()
        // Android filters by a whole name only, so with name beginnings everything is received and sorted out below.
        val filters = when {
            names.isNotEmpty() -> emptyList()
            services.isEmpty() && maker != null -> listOf(ScanFilter.Builder().setManufacturerData(maker.first, maker.second).build())
            else -> services.map { ScanFilter.Builder().setServiceUuid(ParcelUuid(it)).build() }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                onSeen(result)
                val uuids = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
                val previous = found[result.device.address]
                if (maker != null && previous == null && result.scanRecord?.getManufacturerSpecificData(maker.first)?.let { it.size >= maker.second.size && it.copyOf(maker.second.size).contentEquals(maker.second) } != true) return
                val name = result.scanRecord?.deviceName ?: result.device.name ?: previous?.name ?: result.device.address
                if (names.isNotEmpty() && previous == null && uuids.none { it in services } && names.none { name.startsWith(it, ignoreCase = true) }) return
                found[result.device.address] = ScannedDevice(
                    address = result.device.address,
                    name = name,
                    rssi = result.rssi,
                    roles = DeviceRole.fromServices(uuids) + previous?.roles.orEmpty(),
                )
                trySend(found.values.sortedByDescending { it.rssi })
            }

            override fun onScanFailed(errorCode: Int) {
                close(GattException(tr("Bluetooth scan failed (code {0})", errorCode)))
            }
        }
        scanner.startScan(filters, settings, callback)
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }
}
