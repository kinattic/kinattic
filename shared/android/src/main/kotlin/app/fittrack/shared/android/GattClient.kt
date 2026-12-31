package app.fittrack.shared.android

import app.fittrack.plugin.tr

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import app.fittrack.shared.ble.GattUuids
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** [forPerson] when the words help the person at the phone, such as that Bluetooth is off. The others are for the log. */
class GattException(message: String, val forPerson: Boolean = false) : Exception(message)

/**
 * Coroutine wrapper around [BluetoothGatt]. Android allows one outstanding GATT
 * operation at a time, so every read/write goes through [opLock] and waits for
 * its callback. Handles both the pre- and post-Android 13 callback signatures.
 *
 * Callers must hold BLUETOOTH_CONNECT (Android 12+); the host checks it before
 * the plugin connects anything.
 */
@SuppressLint("MissingPermission")
class GattClient(private val context: Context, val address: String) : GattLink {
    enum class State { DISCONNECTED, CONNECTING, CONNECTED }

    data class Notification(val characteristic: UUID, val value: ByteArray)

    private val _state = MutableStateFlow(State.DISCONNECTED)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _notifications = MutableSharedFlow<Notification>(extraBufferCapacity = 128)
    override val notifications: SharedFlow<Notification> = _notifications.asSharedFlow()

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var pending: CompletableDeferred<ByteArray?>? = null
    @Volatile private var connecting: CompletableDeferred<Unit>? = null
    private val opLock = Mutex()

    /** Most bytes one write can carry; grows with [requestMtu]. */
    @Volatile var maxWrite = 20
        private set

    val deviceName: String? get() = gatt?.device?.name

    val services: List<UUID> get() = gatt?.services?.map { it.uuid }.orEmpty()

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                if (!g.discoverServices()) fail(g, tr("service discovery could not start"))
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                fail(g, tr("disconnected (status {0})", status))
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) connecting?.complete(Unit)
            else fail(g, tr("service discovery failed (status {0})", status))
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            finish(status, value)

        @Deprecated("Android 12 and below")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) finish(status, c.value?.copyOf())
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = finish(status, null)

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) maxWrite = mtu - 3
            finish(status, null)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = finish(status, null)

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            _notifications.tryEmit(Notification(c.uuid, value))
        }

        @Deprecated("Android 12 and below")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) c.value?.let { _notifications.tryEmit(Notification(c.uuid, it.copyOf())) }
        }
    }

    private fun finish(status: Int, value: ByteArray?) {
        val p = pending ?: return
        if (status == BluetoothGatt.GATT_SUCCESS) p.complete(value) else p.completeExceptionally(GattException(tr("GATT status {0}", status)))
    }

    private fun fail(g: BluetoothGatt, reason: String) {
        g.close()
        if (gatt === g) gatt = null
        _state.value = State.DISCONNECTED
        connecting?.completeExceptionally(GattException(reason))
        pending?.completeExceptionally(GattException(reason))
    }

    /** Connects to [heard], the device as a search found it, or else by the address alone. See [DeviceSearch] for the difference. */
    suspend fun connect(timeoutMs: Long = 20_000, heard: BluetoothDevice? = null) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw GattException(tr("Bluetooth not available"), forPerson = true)
        if (!adapter.isEnabled) throw GattException(tr("Bluetooth is off"), forPerson = true)
        val device = heard ?: adapter.getRemoteDevice(address)
        val done = CompletableDeferred<Unit>().also { connecting = it }
        _state.value = State.CONNECTING
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        try {
            withTimeoutOrNull(timeoutMs) { done.await() } ?: throw GattException("no answer in ${timeoutMs / 1000} s")
            _state.value = State.CONNECTED
        } catch (e: Throwable) {
            disconnect()
            throw e
        } finally {
            connecting = null
        }
    }

    /** Asks for longer packets than the usual 20 bytes. A device that cannot keeps the usual length. */
    suspend fun requestMtu(bytes: Int) { runCatching { op { it.requestMtu(bytes) } }.onFailure { if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it } }

    /** Android's own pairing, which may show a system dialog. Returns at once when already paired. */
    suspend fun bond(timeoutMs: Long = 60_000) {
        val device = gatt?.device ?: throw GattException("not connected")
        if (device.bondState == BluetoothDevice.BOND_BONDED) return
        if (device.bondState != BluetoothDevice.BOND_BONDING && !device.createBond()) throw GattException(tr("Bluetooth pairing did not start"), forPerson = true)
        val started = System.currentTimeMillis()
        // Asked repeatedly, as the broadcast for this is not delivered to every kind of context.
        while (device.bondState != BluetoothDevice.BOND_BONDED) {
            val waited = System.currentTimeMillis() - started
            if (waited > timeoutMs || gatt == null || (waited > 3_000 && device.bondState == BluetoothDevice.BOND_NONE)) throw GattException(tr("Bluetooth pairing was not completed"), forPerson = true)
            kotlinx.coroutines.delay(250)
        }
    }

    fun disconnect() {
        gatt?.let { it.disconnect(); it.close() }
        gatt = null
        _state.value = State.DISCONNECTED
        pending?.completeExceptionally(GattException("disconnected"))
    }

    override fun has(service: UUID, characteristic: UUID): Boolean = find(service, characteristic) != null

    fun hasService(service: UUID): Boolean = gatt?.getService(service) != null

    /** [BluetoothGattCharacteristic] property bits (PROPERTY_WRITE, PROPERTY_INDICATE ...), 0 if absent. */
    override fun properties(service: UUID, characteristic: UUID): Int = find(service, characteristic)?.properties ?: 0

    private fun find(service: UUID, characteristic: UUID): BluetoothGattCharacteristic? =
        gatt?.getService(service)?.getCharacteristic(characteristic)

    private fun require(service: UUID, characteristic: UUID) =
        find(service, characteristic) ?: throw GattException("missing characteristic $characteristic")

    private suspend fun op(start: (BluetoothGatt) -> Boolean): ByteArray? = opLock.withLock {
        val g = gatt ?: throw GattException("not connected")
        val d = CompletableDeferred<ByteArray?>()
        pending = d
        try {
            if (!start(g)) throw GattException("operation rejected by the Bluetooth stack")
            withTimeout(OP_TIMEOUT_MS) { d.await() }
        } finally {
            pending = null
        }
    }

    override suspend fun read(service: UUID, characteristic: UUID): ByteArray {
        val c = require(service, characteristic)
        return op { it.readCharacteristic(c) } ?: ByteArray(0)
    }

    override suspend fun write(service: UUID, characteristic: UUID, value: ByteArray, withResponse: Boolean) {
        val c = require(service, characteristic)
        val type = if (withResponse) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        op { g ->
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, value, type) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { c.writeType = type; c.value = value; g.writeCharacteristic(c) }
            }
        }
    }

    /** Turn on notifications (or indications) and write the CCCD. */
    override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) {
        val c = require(service, characteristic)
        val cccd = c.getDescriptor(GattUuids.CCCD) ?: throw GattException("no CCCD on $characteristic")
        val value = if (indicate) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        op { g ->
            if (!g.setCharacteristicNotification(c, true)) return@op false
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { cccd.value = value; g.writeDescriptor(cccd) }
            }
        }
    }

    companion object {
        const val OP_TIMEOUT_MS = 5_000L
    }
}
