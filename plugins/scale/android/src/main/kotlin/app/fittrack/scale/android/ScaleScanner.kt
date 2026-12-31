package app.fittrack.scale.android

import app.fittrack.plugin.tr

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import app.fittrack.shared.android.GattException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** One advertisement, with what Android parsed out of it. */
class ScanHit(
    val address: String,
    val name: String?,
    val rssi: Int,
    /** Company id -> payload, company id stripped. */
    val manufacturerData: Map<Int, ByteArray>,
)

/**
 * Raw BLE scan. Scales advertise only while someone stands on them, so the plugin scans
 * whenever the app is in the foreground and a scale is paired, filtered to its address.
 */
@SuppressLint("MissingPermission")
class ScaleScanner(private val context: Context) {
    fun scan(address: String? = null): Flow<ScanHit> = callbackFlow {
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) {
            close(GattException(tr("Bluetooth is off")))
            return@callbackFlow
        }
        val filters = address?.let { listOf(ScanFilter.Builder().setDeviceAddress(it).build()) }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord
                val data = HashMap<Int, ByteArray>()
                record?.manufacturerSpecificData?.let { sparse ->
                    for (i in 0 until sparse.size()) data[sparse.keyAt(i)] = sparse.valueAt(i)
                }
                trySend(ScanHit(result.device.address, record?.deviceName ?: result.device.name, result.rssi, data))
            }

            override fun onScanFailed(errorCode: Int) {
                close(GattException(tr("Bluetooth scan failed (code {0})", errorCode)))
            }
        }
        scanner.startScan(filters, settings, callback)
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }
}
