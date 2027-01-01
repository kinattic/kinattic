package app.fittrack.shared.android

import app.fittrack.plugin.tr
import android.content.Context
import app.fittrack.shared.ble.DeviceRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

data class LinkStatus(
    val address: String,
    val name: String,
    val roles: Set<DeviceRole>,
    val state: State,
    /** Why it is not connected, in words for the person. Null when it just does not answer, as while it sleeps. */
    val error: String? = null,
) {
    enum class State { CONNECTING, CONNECTED, RECONNECTING }

    companion object {
        /** What to tell the person about a failed attempt. [reached]: the device answered. */
        internal fun reason(e: Exception, reached: Boolean): String? = when {
            e is GattException && e.forPerson || e is IOException -> e.message // the latter comes from a plugin's code
            reached -> tr("It answered, but connecting failed. Trying again.")
            else -> null
        }

        /** What follows the name of a paired device where its connection is shown. */
        fun words(connected: Boolean) = if (connected) tr(" · connected") else tr(" · connects when it wakes up")
    }
}

/**
 * Keeps one paired device connected (one GATT connection even when the device
 * fills several roles, e.g. a trainer that also relays heart rate), reconnecting with backoff when it drops
 * (trainers and straps often do mid-ride). For each connection it runs
 * [onNotification] for incoming packets and [setUp] to subscribe/configure.
 */
class DeviceLink(
    private val context: Context,
    val address: String,
    val name: String,
    val roles: Set<DeviceRole>,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    private val setUp: suspend (GattClient) -> Unit,
    private val onNotification: (GattClient.Notification) -> Unit,
    private val onConnected: () -> Unit = {},
    private val onDisconnected: () -> Unit = {},
    /** How long to wait before the first, second... new attempt; the last one for all that follow. */
    private val retryMs: LongArray = BACKOFF_MS,
) : KeptLink {
    private val _status = MutableStateFlow(LinkStatus(address, name, roles, LinkStatus.State.CONNECTING))
    override val status: StateFlow<LinkStatus> = _status.asStateFlow()

    private var job: Job? = null
    @Volatile private var gatt: GattClient? = null

    override fun start() {
        if (job?.isActive == true) return
        log("$name: connecting")
        job = scope.launch {
            var attempt = 0
            while (isActive) {
                var reached = false
                var wasConnected = false
                try {
                    val client = reach()
                    reached = true
                    coroutineScope {
                        val reader = launch { client.notifications.collect(onNotification) }
                        setUp(client)
                        wasConnected = true
                        attempt = 0
                        _status.value = _status.value.copy(state = LinkStatus.State.CONNECTED, error = null)
                        log("connected: $name $roles")
                        onConnected()
                        client.state.first { it == GattClient.State.DISCONNECTED }
                        reader.cancel()
                    }
                } catch (e: Exception) {
                    // A step that took too long also arrives as a cancellation, but is a reason to try again.
                    if (e is CancellationException && e !is TimeoutCancellationException) {
                        gatt?.disconnect()
                        throw e
                    }
                    log("$name: ${e.message}")
                    _status.value = _status.value.copy(error = LinkStatus.reason(e, reached))
                    gatt?.disconnect()
                }
                if (wasConnected) onDisconnected()
                _status.value = _status.value.copy(state = LinkStatus.State.RECONNECTING)
                delay(retryMs[minOf(attempt++, retryMs.lastIndex)])
            }
        }
    }

    /**
     * Connects by the saved address, which is all it takes while the phone remembers the device. After Bluetooth
     * was off it does not, and only hearing the device again helps: so the phone listens at the same time.
     */
    private suspend fun reach(): GattClient {
        val byAddress = GattClient(context, address).also { gatt = it }
        val heard = coroutineScope {
            // Why it failed, or null once connected.
            val connecting = async { try { byAddress.connect(); null } catch (e: GattException) { e } }
            val hearing = async { DeviceSearch.of(context).hear(address) }
            try {
                val device = select { connecting.onAwait { null }; hearing.onAwait { it } }
                if (device != null) {
                    // It is awake: a connection that can work is there in a moment.
                    withTimeoutOrNull(HEARD_MS) { connecting.join() }
                    connecting.cancelAndJoin()
                    device.takeIf { connecting.isCancelled || connecting.await() != null }
                } else {
                    val failure = connecting.await()
                    when {
                        failure == null -> null
                        failure.forPerson -> throw failure
                        else -> withTimeoutOrNull(HEARD_MS) { hearing.await() } ?: throw failure
                    }
                }
            } finally { hearing.cancel() }
        } ?: return byAddress
        log("$name: awake, but not reached by its address alone; connecting to what the search found")
        return GattClient(context, address).also { gatt = it; it.connect(heard = heard) }
    }

    override fun stop() {
        job?.cancel()
        job = null
        gatt?.disconnect()
        gatt = null
    }

    companion object {
        private const val HEARD_MS = 3_000L
        val BACKOFF_MS = longArrayOf(1_000, 2_000, 4_000, 8_000, 15_000)
        /** For a controller, which sleeps until a button is pressed: that press should count. */
        val QUICK_MS = longArrayOf(300, 1_000)
    }
}
