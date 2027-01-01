package app.fittrack.app.plugins

import android.bluetooth.BluetoothGattCharacteristic
import app.fittrack.shared.android.GattClient
import app.fittrack.shared.android.SerialClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/** The phone's Bluetooth, for the code of a plugin. */
internal class GattRadio(private val gatt: GattClient) : DeviceRadio {
    override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) = gatt.subscribe(service, characteristic, indicate)
    override suspend fun write(service: UUID, characteristic: UUID, bytes: ByteArray, withResponse: Boolean) { gatt.write(service, characteristic, bytes, withResponse) }
    override suspend fun read(service: UUID, characteristic: UUID): ByteArray = gatt.read(service, characteristic)
    override suspend fun bond() = gatt.bond()
    override fun properties(service: UUID, characteristic: UUID) = gatt.properties(service, characteristic)
}

/** The serial port of a watch on classic Bluetooth: one channel, "socket", that is always listened to. */
internal class SerialRadio(private val port: SerialClient) : DeviceRadio {
    override suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean) = Unit
    override suspend fun write(service: UUID, characteristic: UUID, bytes: ByteArray, withResponse: Boolean) = port.write(bytes)
    override suspend fun read(service: UUID, characteristic: UUID): ByteArray = throw java.io.IOException("a serial port can't be read on demand")
    // The phone pairs by itself when the port is opened.
    override suspend fun bond() = Unit
    override fun properties(service: UUID, characteristic: UUID) = BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
}

/** What the code of a plugin remembers about its device, as the settings keep it. */
internal object DeviceMemory {
    fun decode(saved: String?): MutableMap<String, String> =
        runCatching { Json.parseToJsonElement(saved!!).jsonObject.mapValues { it.value.jsonPrimitive.content }.toMutableMap() }.getOrDefault(HashMap())

    fun encode(memory: Map<String, String>): String = JsonObject(memory.mapValues { JsonPrimitive(it.value) }).toString()
}
