package app.fittrack.shared.android

import kotlinx.coroutines.flow.SharedFlow
import java.util.UUID

/** What a plugin does with a connected Bluetooth device. [GattClient] in the app, a pretend device in tests. */
interface GattLink {
    val notifications: SharedFlow<GattClient.Notification>
    fun has(service: UUID, characteristic: UUID): Boolean
    /** The characteristic's property bits, 0 if absent. */
    fun properties(service: UUID, characteristic: UUID): Int
    suspend fun read(service: UUID, characteristic: UUID): ByteArray
    suspend fun write(service: UUID, characteristic: UUID, value: ByteArray, withResponse: Boolean = true)
    suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean = false)
}
