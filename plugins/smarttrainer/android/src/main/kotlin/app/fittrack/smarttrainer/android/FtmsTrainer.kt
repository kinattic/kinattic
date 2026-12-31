package app.fittrack.smarttrainer.android

import kotlinx.coroutines.ExperimentalCoroutinesApi
import android.bluetooth.BluetoothGattCharacteristic
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import app.fittrack.shared.android.GattLink
import app.fittrack.plugin.tr

import app.fittrack.smarttrainer.ble.FtmsCommand
import app.fittrack.smarttrainer.ble.FtmsFeatures
import app.fittrack.smarttrainer.ble.FtmsResponse
import app.fittrack.shared.ble.GattUuids
import app.fittrack.smarttrainer.ble.FtmsStatus
import app.fittrack.smarttrainer.ble.PowerRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Why the trainer does not follow the target. */
enum class TargetProblem {
    /** It only reports power; no app can set it. */
    READ_ONLY,
    /** It said no, or could not be reached. */
    REFUSED,
}

/**
 * FTMS control for one connection: subscribe to Indoor Bike Data, take control,
 * start, and send ERG targets. Target changes are conflated so rapid +/- taps
 * only send the latest value, and each write waits for the trainer's response.
 * One connection serves many rides: [stop] ends a ride, the next target starts another.
 *
 * The target is sent again every [REPEAT_MS] while the ride lasts. Some trainers work out
 * their resistance only when a target arrives, from the speed of that moment, and would
 * let the power drift with the rider's speed afterwards.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FtmsTrainer(
    private val gatt: GattLink,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    /** Called after each target: null when the trainer took it. */
    private val onTarget: (TargetProblem?) -> Unit = {},
) {
    var features: FtmsFeatures? = null
        private set
    var powerRange: PowerRange? = null
        private set

    private val commandLock = Mutex()
    /** Keeps the steps of one target, or of a stop, together. */
    private val rideLock = Mutex()
    private class Target(val watts: Int, val ride: Int)
    private val targets = Channel<Target>(Channel.CONFLATED)
    /** Goes up with every [stop], so that a target of the ride before is not sent any more. */
    @Volatile private var ride = 0
    /** What the trainer is to hold, sent again and again. */
    private var holding: Target? = null
    private var lastLogged = ""
    private var targetJob: Job? = null
    private var statusJob: Job? = null

    /** The trainer is ours and started. Targets sent to a stopped trainer have no effect. */
    private var started = false
    /** It takes commands but never answers them, so there is no point in repeating one. */
    private var silent = false

    val canControl: Boolean get() = gatt.has(GattUuids.FITNESS_MACHINE, GattUuids.FTMS_CONTROL_POINT)

    suspend fun setUp() {
        val ftms = GattUuids.FITNESS_MACHINE
        features = runCatching { FtmsFeatures.decode(gatt.read(ftms, GattUuids.FTMS_FEATURE)) }.getOrNull()
        powerRange = runCatching { PowerRange.decode(gatt.read(ftms, GattUuids.SUPPORTED_POWER_RANGE)) }.getOrNull()
        log(tr("FTMS features={0} range={1}", features, powerRange))

        gatt.subscribe(ftms, GattUuids.INDOOR_BIKE_DATA)
        if (gatt.has(ftms, GattUuids.FTMS_STATUS)) {
            statusJob = scope.launch(start = CoroutineStart.UNDISPATCHED) { gatt.notifications.filter { it.characteristic == GattUuids.FTMS_STATUS }.collect { onStatus(it.value) } }
            runCatching { gatt.subscribe(ftms, GattUuids.FTMS_STATUS) }
        }
        if (canControl) {
            // Answers are indications by the standard, but some trainers only offer notifications.
            val indicates = gatt.properties(ftms, GattUuids.FTMS_CONTROL_POINT) and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
            gatt.subscribe(ftms, GattUuids.FTMS_CONTROL_POINT, indicate = indicates)
            takeControl()
        } else {
            log(tr("Trainer has no control point: power will be read but not set"))
        }
        targetJob = scope.launch {
            while (true) {
                val next = select<Target?> {
                    targets.onReceive { it }
                    if (holding != null) onTimeout(REPEAT_MS) { null }
                }
                rideLock.withLock {
                    val target = next ?: holding
                    if (target != null && target.ride == ride) {
                        holding = target
                        sendTarget(target.watts)
                    }
                }
            }
        }
    }

    /** Queue an ERG target. Only the latest pending value is sent. */
    fun setTargetPower(watts: Int) {
        targets.trySend(Target(watts, ride))
    }

    /** Stop sending targets from this connection (it dropped or was replaced). */
    fun close() {
        targetJob?.cancel()
        statusJob?.cancel()
        targets.close()
    }

    /** Ends the ride on the trainer. The connection stays ready for the next one. */
    suspend fun stop() {
        ride++
        rideLock.withLock {
            holding = null
            started = false
            if (canControl) command(FtmsCommand.Stop)
        }
    }

    private fun onStatus(value: ByteArray) {
        when (FtmsStatus.decode(value)) {
            FtmsStatus.Reset, FtmsStatus.StoppedOrPaused, FtmsStatus.ControlLost -> started = false
            else -> Unit
        }
    }

    private suspend fun takeControl() {
        val control = command(FtmsCommand.RequestControl)
        log(tr("FTMS request control: {0}", control.result))
        // Before the command: a status that arrives with its answer has the last word.
        started = true
        val start = command(FtmsCommand.StartOrResume)
        log("FTMS start: ${start.result}")
    }

    private suspend fun sendTarget(watts: Int) {
        if (!canControl) { holding = null; onTarget(TargetProblem.READ_ONLY); return }
        // What the feature list says about targets is wrong on some trainers: their answer to a target counts.
        val w = powerRange?.clamp(watts) ?: watts
        if (!started) takeControl()
        var answer = command(FtmsCommand.SetTargetPower(w))
        if (answer.result != FtmsResponse.Result.SUCCESS && answer.result != FtmsResponse.Result.NOT_SUPPORTED && !(silent && answer.written)) {
            // Another app grabbed control, or the trainer reset after a drop: take it back once.
            takeControl()
            answer = command(FtmsCommand.SetTargetPower(w))
            silent = answer.written && answer.result == null
        }
        if (answer.result == FtmsResponse.Result.NOT_SUPPORTED) holding = null
        // The repeats are not worth a line each.
        val line = tr("ERG {0} W -> {1}", w, answer.result)
        if (line != lastLogged) log(line)
        lastLogged = line
        onTarget(
            when {
                answer.result == FtmsResponse.Result.NOT_SUPPORTED -> TargetProblem.READ_ONLY
                answer.result == FtmsResponse.Result.SUCCESS || silent -> null
                else -> TargetProblem.REFUSED
            },
        )
    }

    /** [result] is null when the trainer did not answer in time, or the command did not reach it ([written] false). */
    private class Answer(val written: Boolean, val result: FtmsResponse.Result?)

    /** Write a control point command and wait for its response. */
    private suspend fun command(cmd: FtmsCommand): Answer = commandLock.withLock {
        val response = scope.async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(RESPONSE_TIMEOUT_MS) {
                gatt.notifications
                    .filter { it.characteristic == GattUuids.FTMS_CONTROL_POINT }
                    .mapNotNull { FtmsResponse.decode(it.value) }
                    .first { it.requestOpCode == cmd.opCode }
                    .result
            }
        }
        try {
            gatt.write(GattUuids.FITNESS_MACHINE, GattUuids.FTMS_CONTROL_POINT, cmd.encode())
        } catch (e: Exception) {
            response.cancel()
            currentCoroutineContext().ensureActive()
            log(tr("FTMS write {0} failed: {1}", cmd, e.message))
            return@withLock Answer(written = false, result = null)
        }
        Answer(written = true, result = response.await())
    }

    companion object {
        const val RESPONSE_TIMEOUT_MS = 3_000L
        const val REPEAT_MS = 2_000L
    }
}
