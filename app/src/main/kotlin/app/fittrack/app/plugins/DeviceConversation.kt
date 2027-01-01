package app.fittrack.app.plugins

import android.bluetooth.BluetoothGattCharacteristic
import app.fittrack.plugin.Metric
import app.fittrack.plugin.WorkoutControl
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.pluginkit.CodeException
import app.fittrack.pluginkit.DeviceAction
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.DeviceSession
import app.fittrack.pluginkit.WorkoutShown
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

/** The Bluetooth a plugin's code can use, so a conversation can be tried without a phone. */
internal interface DeviceRadio {
    suspend fun subscribe(service: UUID, characteristic: UUID, indicate: Boolean)
    suspend fun write(service: UUID, characteristic: UUID, bytes: ByteArray, withResponse: Boolean)
    suspend fun read(service: UUID, characteristic: UUID): ByteArray
    suspend fun bond()
    fun properties(service: UUID, characteristic: UUID): Int
}

/** The plugin's code gave up: trying again right away would not help. */
internal class DeviceRefused(message: String) : Exception(message)

/**
 * One connection to a device whose plugin brings code. Events go to the code one at a time and what
 * it asks for is done in order, before the next event.
 */
internal class DeviceConversation(
    private val plugin: DevicePlugin,
    private val radio: DeviceRadio,
    private val session: DeviceSession,
    /** False on the first connection, when the code has to pair first. */
    private var paired: Boolean,
    private val on: Listener,
) {
    interface Listener {
        fun reading(value: Double)
        fun sensor(metric: Metric, value: Double)
        fun press(control: WorkoutControl)
        /** A button went down (true), came up (false), or was pressed (null). */
        fun button(key: String, down: Boolean?) = Unit
        /** Null when there is nothing (more) to ask. */
        fun question(text: String?)
        /** Pairing worked, and what the code remembers has to be kept. */
        fun paired()
        fun remember()
        /** Something only a band or watch says: what it is, what it saved, how far it got. */
        suspend fun watch(action: DeviceAction) = Unit
    }

    // A watch sends files as packets, and one lost packet spoils a file.
    private val events = Channel<() -> List<DeviceAction>>(if (plugin.isWatch) Channel.UNLIMITED else 256)
    private val ready = CompletableDeferred<Unit>()
    private var timer: Job? = null
    private data class Wanted(val metrics: Set<Metric>, val controls: Set<WorkoutControl>)
    @Volatile private var wanted = Wanted(emptySet(), emptySet())
    private var told = wanted

    fun notified(characteristic: UUID, bytes: ByteArray) {
        val name = plugin.characteristics.entries.firstOrNull { it.value.second == characteristic }?.key ?: return
        events.trySend { session.onNotify(name, bytes) }
    }

    /** What workouts want from the device and let its buttons do, both empty when they want nothing. Told once it is ready, and at every change. */
    fun wanted(metrics: Set<Metric>, controls: Set<WorkoutControl> = emptySet()) {
        val now = Wanted(metrics, controls)
        if (now == wanted) return
        wanted = now
        if (ready.isCompleted) tellWanted()
    }

    /** Only what the code has not heard yet: a change while the device gets ready is noticed from two threads. */
    @Synchronized private fun tellWanted() {
        val now = wanted
        if (now == told) return
        told = now
        events.trySend { session.onWanted(now.metrics, now.controls) }
    }

    fun answer(text: String) { on.question(null); events.trySend { session.onAnswer(text) } }

    /** Asks a band or watch for everything it saved since then. */
    fun sync(sinceSeconds: Long) { events.trySend { session.onSync(sinceSeconds) } }

    /** A notification of the phone for a band or watch that shows them; only once it let us in. */
    fun notification(n: PhoneNotification) { events.trySend { session.onNotification(n) } }

    /** That notification is gone from the phone. */
    fun notificationGone(id: Int) { events.trySend { session.onNotificationGone(id) } }

    /** What the phone's workout shows now, or null when none runs, for a watch that follows workouts. */
    fun workout(w: WorkoutShown?) { events.trySend { session.onWorkout(w) } }

    /** The person asks to install the watch's own app again. */
    fun installApp() { events.trySend { session.onInstallApp() } }

    /** True once the device is paired and its code has started its work. */
    val isReady: Boolean get() = ready.isCompleted && !ready.isCancelled

    /** The person changed a setting of the plugin. */
    fun settings(now: Map<String, Double>) { events.trySend { session.onSettings(now) } }

    /** Tells the device that nothing is wanted any more, and waits a moment until it has heard it. */
    suspend fun sayGoodbye() {
        if (!ready.isCompleted || (wanted.metrics.isEmpty() && wanted.controls.isEmpty())) return
        wanted(emptySet())
        val heard = CompletableDeferred<Unit>()
        events.trySend { heard.complete(Unit); emptyList() }
        withTimeoutOrNull(GOODBYE_MS) { heard.await(); delay(GOODBYE_MS / 4) }
    }

    /** Waits until the device is paired and the code has started its work. */
    suspend fun awaitReady() = ready.await()

    /** Runs until cancelled. Throws [DeviceRefused], or whatever the Bluetooth throws. */
    suspend fun run() = try {
        coroutineScope {
            if (!paired && session.pairs) perform(this) { session.onPair() }
            else { if (!paired) nowPaired(); perform(this) { session.onConnect() }; connected() }
            for (e in events) perform(this, e)
        }
    } catch (e: Throwable) {
        ready.completeExceptionally(e)
        throw e
    } finally {
        on.question(null)
    }

    /** A watch says itself when it has let us in. */
    private fun connected() { if (!plugin.isWatch) started() }

    private fun started() {
        tellWanted()
        ready.complete(Unit)
        // Changed in between, from another thread.
        tellWanted()
    }

    private fun nowPaired() { paired = true; on.paired() }

    private suspend fun perform(scope: CoroutineScope, event: () -> List<DeviceAction>) {
        val before = HashMap(session.memory)
        val actions = try { event() } catch (e: CodeException) { throw DeviceRefused(tr("The plugin's code has an error: {0}", e.message)) }
        if (session.memory != before) on.remember()
        for (a in actions) when (a) {
            is DeviceAction.Subscribe -> at(a.at).let { (s, c) -> radio.subscribe(s, c, a.indicate) }
            is DeviceAction.Write -> at(a.at).let { (s, c) ->
                val offers = radio.properties(s, c)
                val receipt = offers and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
                val without = offers and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
                radio.write(s, c, a.bytes, when (a.withResponse) { null -> receipt; false -> receipt && !without; true -> true })
            }
            is DeviceAction.Read -> at(a.at).let { (s, c) -> val b = radio.read(s, c); events.trySend { session.onRead(a.at, b) } }
            is DeviceAction.Timer -> { timer?.cancel(); timer = scope.launch { delay(a.ms.toLong()); events.trySend { session.onTimer() } } }
            is DeviceAction.Reading -> on.reading(a.value)
            is DeviceAction.Sensor -> if (a.value in DeviceSession.sensorLimits.getValue(a.metric)) on.sensor(a.metric, a.value)
            is DeviceAction.Press -> on.press(a.control)
            is DeviceAction.Button -> on.button(a.key, a.down)
            DeviceAction.Bond -> { radio.bond(); events.trySend { session.onBonded() } }
            is DeviceAction.Ask -> on.question(plugin.pack.text(a.question))
            DeviceAction.Paired -> if (!paired) {
                nowPaired()
                timer?.cancel()
                perform(scope) { session.onConnect() }
                connected()
            }
            is DeviceAction.Fail -> throw DeviceRefused(plugin.pack.text(a.reason))
            is DeviceAction.Reconnect -> throw IOException(plugin.pack.text(a.reason))
            is DeviceAction.Ready -> { on.watch(a); if (!ready.isCompleted) started() }
            is DeviceAction.Battery, DeviceAction.News, is DeviceAction.Progress, DeviceAction.Synced, is DeviceAction.SyncFailed,
            is DeviceAction.Save, is DeviceAction.Fit, is DeviceAction.Copied, is DeviceAction.Act, is DeviceAction.App -> on.watch(a)
        }
    }

    private fun at(name: String) = plugin.characteristics.getValue(name)

    private companion object { const val GOODBYE_MS = 2_000L }
}
