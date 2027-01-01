package app.fittrack.shared.android

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import app.fittrack.plugin.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID

/** A link that keeps one device connected, whichever Bluetooth it uses. */
interface KeptLink {
    val status: StateFlow<LinkStatus>
    fun start()
    fun stop()
}

/**
 * The serial port of a device on classic Bluetooth (RFCOMM), as some watches use instead of GATT. Bytes come in
 * pieces of any size, as the device's frames happen to be split.
 */
@SuppressLint("MissingPermission")
class SerialClient(private val context: Context, val address: String, private val service: UUID) {
    @Volatile private var socket: BluetoothSocket? = null
    private val writing = Mutex()

    /** Connects, first as a paired device, then without encryption as some devices want. */
    suspend fun connect(timeoutMs: Long = 20_000) = withContext(Dispatchers.IO) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
            ?: throw GattException(tr("Bluetooth is off or unavailable"), forPerson = true)
        val device = adapter.getRemoteDevice(address)
        // A search going on makes connecting slow or fail.
        runCatching { adapter.cancelDiscovery() }
        var last: IOException? = null
        for (secure in listOf(true, false)) {
            val s = if (secure) device.createRfcommSocketToServiceRecord(service) else device.createInsecureRfcommSocketToServiceRecord(service)
            socket = s
            try {
                withTimeout(timeoutMs) { connectBlocking(s) }
                return@withContext
            } catch (e: IOException) {
                last = e
                runCatching { s.close() }
            } catch (e: Exception) {
                runCatching { s.close() }
                throw e
            }
        }
        socket = null
        // Not for the person: it mostly means the watch is away or asleep.
        throw GattException(last?.message ?: "connect failed")
    }

    private suspend fun connectBlocking(s: BluetoothSocket) = kotlinx.coroutines.runInterruptible { s.connect() }

    /** Reads until the connection ends, handing every piece to [onData]. */
    suspend fun readAll(onData: (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        val input = socket?.inputStream ?: throw IOException("not connected")
        val buffer = ByteArray(4096)
        while (isActive) {
            val n = try { input.read(buffer) } catch (e: IOException) { break }
            if (n < 0) break
            if (n > 0) onData(buffer.copyOf(n))
        }
    }

    suspend fun write(bytes: ByteArray) = writing.withLock {
        withContext(Dispatchers.IO) {
            val out = socket?.outputStream ?: throw IOException("not connected")
            out.write(bytes)
            out.flush()
        }
    }

    fun disconnect() {
        val s = socket
        socket = null
        runCatching { s?.close() }
    }

    companion object {
        /** Devices on classic Bluetooth nearby whose name starts with one of [names], found by the phone's search. */
        fun discover(context: Context, names: List<String>): Flow<List<ScannedDevice>> = callbackFlow {
            val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
            if (adapter == null) { close(GattException(tr("Bluetooth is off or unavailable"))); return@callbackFlow }
            val found = LinkedHashMap<String, ScannedDevice>()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    when (intent.action) {
                        BluetoothDevice.ACTION_FOUND -> {
                            val d = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                                else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                            val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: d?.name
                            if (d == null || name == null || names.none { name.startsWith(it, ignoreCase = true) }) return
                            val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                            found[d.address] = ScannedDevice(d.address, name, rssi, emptySet())
                            trySend(found.values.sortedByDescending { it.rssi })
                        }
                        // A search lasts about 12 seconds: the next one starts right away.
                        BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> runCatching { adapter.startDiscovery() }
                    }
                }
            }
            val filter = IntentFilter().apply { addAction(BluetoothDevice.ACTION_FOUND); addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED) }
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED) else context.registerReceiver(receiver, filter)
            runCatching { adapter.startDiscovery() }
            awaitClose {
                runCatching { adapter.cancelDiscovery() }
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }
}

/**
 * Keeps a device on classic Bluetooth connected, as [DeviceLink] does for GATT: [setUp] runs on each new connection,
 * [onData] gets what arrives, and a dropped connection is tried again with backoff.
 */
class SerialLink(
    private val context: Context,
    val address: String,
    val name: String,
    private val service: UUID,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    private val setUp: suspend (SerialClient) -> Unit,
    private val onData: (ByteArray) -> Unit,
    private val onConnected: () -> Unit = {},
    private val onDisconnected: () -> Unit = {},
    private val retryMs: LongArray = DeviceLink.BACKOFF_MS,
) : KeptLink {
    private val _status = MutableStateFlow(LinkStatus(address, name, emptySet(), LinkStatus.State.CONNECTING))
    override val status: StateFlow<LinkStatus> = _status.asStateFlow()
    private var job: Job? = null
    @Volatile private var client: SerialClient? = null

    override fun start() {
        if (job?.isActive == true) return
        log("$name: connecting over classic Bluetooth")
        job = scope.launch {
            var attempt = 0
            while (isActive) {
                var reached = false
                var wasConnected = false
                val c = SerialClient(context, address, service).also { client = it }
                try {
                    c.connect()
                    reached = true
                    coroutineScope {
                        val reader = launch(Dispatchers.IO) { c.readAll(onData) }
                        setUp(c)
                        wasConnected = true
                        attempt = 0
                        _status.value = _status.value.copy(state = LinkStatus.State.CONNECTED, error = null)
                        log("connected: $name")
                        onConnected()
                        reader.join()
                        log("$name: the connection ended")
                    }
                } catch (e: Exception) {
                    if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) { c.disconnect(); throw e }
                    log("$name: ${e.message}")
                    _status.value = _status.value.copy(error = LinkStatus.reason(e, reached))
                }
                c.disconnect()
                if (wasConnected) onDisconnected()
                _status.value = _status.value.copy(state = LinkStatus.State.RECONNECTING)
                delay(retryMs[minOf(attempt++, retryMs.lastIndex)])
            }
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
        client?.disconnect()
        client = null
    }
}
