package app.fittrack.scale.android

import app.fittrack.shared.android.pluginScope
import app.fittrack.plugin.tr

import android.bluetooth.BluetoothGattCharacteristic
import android.content.Context
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.scale.Advertisement
import app.fittrack.scale.Qn
import app.fittrack.scale.QnSession
import app.fittrack.scale.Reading
import app.fittrack.scale.ScaleEvent
import app.fittrack.scale.ScaleProtocol
import app.fittrack.scale.ScaleRecords
import app.fittrack.scale.WeightUnit
import app.fittrack.scale.X55aa
import app.fittrack.scale.X55aaSession
import app.fittrack.shared.android.BlePermissions
import app.fittrack.shared.android.GattClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.UUID

/** The scale the person paired, remembered in plugin settings. */
data class PairedScale(val address: String, val name: String, val protocol: ScaleProtocol, val extended: Boolean)

data class FoundScale(val address: String, val name: String, val rssi: Int, val protocol: ScaleProtocol, val extended: Boolean)

sealed interface ScaleState {
    /** No scale paired, Bluetooth off, or app in the background. [reason] says which. */
    data class Idle(val reason: String) : ScaleState
    /** Scanning for the paired scale: step on it. */
    data object Waiting : ScaleState
    data object Connecting : ScaleState
    data class Measuring(val weightKg: Double?) : ScaleState
    data class Saved(val reading: Reading, val timeEpochMs: Long, val duplicate: Boolean = false) : ScaleState
    data class Error(val message: String) : ScaleState
}

/**
 * Runs the scale: scans while the app is open, connects when the paired scale wakes up,
 * drives the protocol session and saves the final reading as BODY_WEIGHT (+ BODY_FAT).
 */
class ScaleController(
    private val context: Context,
    private val settings: PluginSettings,
    private val records: StateFlow<List<Record>>,
    private val emit: (Record) -> Unit,
    private val retract: (String) -> Unit,
    private val pluginId: String,
    private val pluginVersion: String,
    private val log: (String) -> Unit,
) {
    private val scope = pluginScope(ScalePlugin.ID, Dispatchers.Main.immediate)
    private val scanner = ScaleScanner(context)

    private val _paired = MutableStateFlow(loadPaired())
    val paired: StateFlow<PairedScale?> = _paired.asStateFlow()
    val pairedName: StateFlow<String?> = _paired.map { it?.name }.stateIn(scope, SharingStarted.Eagerly, _paired.value?.name)

    private val _state = MutableStateFlow<ScaleState>(ScaleState.Idle(tr("Open to weigh in")))
    val state: StateFlow<ScaleState> = _state.asStateFlow()

    private val _weighIns = MutableSharedFlow<Double>(extraBufferCapacity = 8)
    /** The weight in kg of each new weigh-in; not of one that was saved before. */
    val weighIns: SharedFlow<Double> = _weighIns.asSharedFlow()

    private val _found = MutableStateFlow<List<FoundScale>>(emptyList())
    val found: StateFlow<List<FoundScale>> = _found.asStateFlow()

    private val _unit = MutableStateFlow(if (settings.getString(KEY_UNIT) == "lb") WeightUnit.LB else WeightUnit.KG)
    val unit: StateFlow<WeightUnit> = _unit.asStateFlow()

    private var foreground = false
    private var pairing = false
    private var job: Job? = null

    /** The host calls this from the activity's onStart/onStop. */
    fun setForeground(on: Boolean) {
        foreground = on
        restart()
    }

    fun startPairing() {
        pairing = true
        _found.value = emptyList()
        restart()
    }

    fun stopPairing() {
        pairing = false
        restart()
    }

    fun pair(scale: FoundScale) {
        settings.putString(KEY_ADDRESS, scale.address)
        settings.putString(KEY_NAME, scale.name)
        settings.putString(KEY_PROTOCOL, scale.protocol.name)
        settings.putString(KEY_EXTENDED, scale.extended.toString())
        _paired.value = PairedScale(scale.address, scale.name, scale.protocol, scale.extended)
        pairing = false
        restart()
    }

    fun forget() {
        listOf(KEY_ADDRESS, KEY_NAME, KEY_PROTOCOL, KEY_EXTENDED).forEach { settings.putString(it, null) }
        _paired.value = null
        restart()
    }

    fun setUnit(unit: WeightUnit) {
        _unit.value = unit
        settings.putString(KEY_UNIT, if (unit == WeightUnit.LB) "lb" else "kg")
    }

    /**
     * Drop whatever is going on (a stuck connection, an error, the last result) and wait for a
     * fresh weigh-in right away, without the cooldown. The next reading is saved even if it
     * matches the one just taken, since the person asked for it.
     */
    fun measureAgain() {
        forceNextSave = true
        awaitingLiveBroadcast = true
        lastBroadcastSave = 0L
        skipCooldown = true
        _state.value = if (_paired.value != null) ScaleState.Waiting else ScaleState.Idle(tr("Pair your scale to weigh in"))
        restart()
    }

    private var forceNextSave = false
    private var awaitingLiveBroadcast = false
    private var skipCooldown = false

    fun history(): List<ScaleRecords.WeighIn> = ScaleRecords.history(records.value, pluginId)

    fun delete(weighIn: ScaleRecords.WeighIn) {
        // The weight, fat, impedance and every derived body metric of this weigh-in.
        (ScaleRecords.idsOf(records.value, weighIn.id) + weighIn.id).distinct().forEach(retract)
    }

    /** Saves a weight the person typed, from any scale. */
    fun logTyped(kg: Double) = emit(SampleRecord(Provenance(pluginId, pluginVersion, deviceKind = "manual"), Metric.BODY_WEIGHT, System.currentTimeMillis(), kg, ScaleRecords.WEIGHT_PREFIX + UUID.randomUUID()))

    /** Marks a weigh-in as done with clothes of [kg] on; 0 takes the mark back. */
    fun setClothes(weighIn: ScaleRecords.WeighIn, kg: Double) =
        emit(SampleRecord(Provenance(pluginId, pluginVersion, device = weighIn.device, deviceKind = "smart_scale"), Metric.CLOTHES, weighIn.timeEpochMs, kg))

    private fun loadPaired(): PairedScale? {
        val address = settings.getString(KEY_ADDRESS) ?: return null
        val protocol = runCatching { ScaleProtocol.valueOf(settings.getString(KEY_PROTOCOL) ?: "") }.getOrNull() ?: return null
        return PairedScale(address, settings.getString(KEY_NAME) ?: "Renpho scale", protocol, settings.getString(KEY_EXTENDED) == "true")
    }

    private fun restart() {
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            run()
        }
    }

    private suspend fun run() {
        val target = _paired.value
        when {
            !foreground -> { _state.value = ScaleState.Idle(tr("Open the app to weigh in")); return }
            target == null && !pairing -> { _state.value = ScaleState.Idle(tr("Pair your scale to weigh in")); return }
            !BlePermissions.hasBluetooth(context) -> { _state.value = ScaleState.Error(tr("Allow Nearby devices for KinAttic to use the scale")); return }
        }
        while (scope.isActive) {
            skipCooldown = false
            if (target != null && !pairing && _state.value !is ScaleState.Saved) _state.value = ScaleState.Waiting
            try {
                // Collect broadcasts and pairing candidates; stop scanning once a GATT scale wakes up.
                scanner.scan(if (pairing) null else target?.address)
                    .onEach { hit ->
                        if (pairing) noteCandidate(hit)
                        if (target?.protocol == ScaleProtocol.AABB && hit.address == target.address) onBroadcast(target, hit)
                    }
                    .first { !pairing && target != null && target.protocol != ScaleProtocol.AABB && it.address == target.address }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = ScaleState.Error(e.message ?: tr("Bluetooth scan failed"))
                delay(5_000)
                continue
            }
            if (target == null) return
            runSession(target)
            // The scale keeps advertising for a few seconds after it's done; don't reconnect to it.
            // "Measure again" cuts this short.
            val until = System.currentTimeMillis() + COOLDOWN_MS
            while (!skipCooldown && System.currentTimeMillis() < until) delay(250)
        }
    }

    private fun noteCandidate(hit: ScanHit) {
        val detected = Advertisement.detect(hit.name, hit.address, hit.manufacturerData) ?: return
        val name = hit.name?.takeIf { it.isNotBlank() } ?: tr("Renpho scale")
        val entry = FoundScale(hit.address, name, hit.rssi, detected.protocol, detected.extended)
        _found.value = (_found.value.filter { it.address != hit.address } + entry).sortedByDescending { it.rssi }
    }

    private var lastBroadcastSave = 0L

    private fun onBroadcast(target: PairedScale, hit: ScanHit) {
        val payload = hit.manufacturerData[Advertisement.GENERIC_COMPANY_ID] ?: return
        val b = Advertisement.parseBroadcast(payload) ?: return
        if (!b.final) {
            awaitingLiveBroadcast = false
            _state.value = ScaleState.Measuring(b.weightKg)
            return
        }
        // After "Measure again", the scale may still be repeating the old result: wait for a new weigh-in.
        if (awaitingLiveBroadcast) return
        val now = System.currentTimeMillis()
        if (now - lastBroadcastSave < COOLDOWN_MS) return
        lastBroadcastSave = now
        save(Reading(b.weightKg), target)
    }

    private suspend fun runSession(target: PairedScale) {
        _state.value = ScaleState.Connecting
        val gatt = GattClient(context, target.address)
        try {
            withTimeout(SESSION_TIMEOUT_MS) {
                gatt.connect()
                _state.value = ScaleState.Measuring(null)
                val user = ScaleRecords.user(records.value)
                when {
                    gatt.hasService(Qn.SERVICE_FFF0) -> qn(gatt, target, ffe0 = false, session = QnSession(user, _unit.value))
                    gatt.hasService(Qn.SERVICE_FFE0) -> qn(gatt, target, ffe0 = true, session = QnSession(user, _unit.value))
                    gatt.hasService(X55aa.SERVICE) -> x55aa(gatt, target, X55aaSession(target.extended, user, ScaleRecords.lastWeightKg(records.value), _unit.value))
                    else -> throw IllegalStateException(tr("This scale doesn't offer a protocol KinAttic knows"))
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.TimeoutCancellationException || e !is kotlinx.coroutines.CancellationException) {
                log(tr("scale session failed: {0}", e.message))
                if (_state.value !is ScaleState.Saved) _state.value = ScaleState.Error(tr("Lost the scale before it finished. Step on it again."))
            } else throw e
        } finally {
            gatt.disconnect()
        }
    }

    private suspend fun qn(gatt: GattClient, target: PairedScale, ffe0: Boolean, session: QnSession) {
        val service = if (ffe0) Qn.SERVICE_FFE0 else Qn.SERVICE_FFF0
        val subscriptions = if (ffe0) listOf(Qn.NOTIFY_FFE1, Qn.INDICATE_FFE2) else listOf(Qn.NOTIFY_FFF1)
        converse(gatt, target, service, subscriptions, onConnected = emptyList(), onNotification = session::onNotification) { alt ->
            when {
                !ffe0 -> Qn.COMMAND_FFF2
                alt -> Qn.COMMAND_FFE4
                else -> Qn.COMMAND_FFE3
            }
        }
    }

    private suspend fun x55aa(gatt: GattClient, target: PairedScale, session: X55aaSession) =
        converse(gatt, target, X55aa.SERVICE, listOf(X55aa.NOTIFY), session.onConnected(), session::onNotification) { X55aa.COMMAND }

    /** Subscribe, send connect-time writes, then run the protocol session until the final reading or a disconnect. */
    private suspend fun converse(
        gatt: GattClient,
        target: PairedScale,
        service: UUID,
        subscriptions: List<UUID>,
        onConnected: List<ScaleEvent>,
        onNotification: (ByteArray) -> List<ScaleEvent>,
        commandFor: (alt: Boolean) -> UUID,
    ) = coroutineScope {
        val done = CompletableDeferred<Boolean>()

        suspend fun handle(events: List<ScaleEvent>) {
            for (e in events) when (e) {
                is ScaleEvent.Write -> {
                    val c = commandFor(e.alt)
                    val props = gatt.properties(service, c)
                    if (props == 0) { log(tr("scale has no command characteristic {0}", c)); continue }
                    val withResponse = props and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
                    runCatching { gatt.write(service, c, e.bytes, withResponse) }.onFailure { log(tr("scale write failed: {0}", it.message)) }
                }
                is ScaleEvent.Live -> _state.value = ScaleState.Measuring(e.weightKg)
                is ScaleEvent.Final -> { save(e.reading, target); done.complete(true) }
            }
        }

        val reader = launch(start = CoroutineStart.UNDISPATCHED) {
            gatt.notifications.collect { n -> handle(onNotification(n.value)) }
        }
        val watcher = launch { gatt.state.first { it == GattClient.State.DISCONNECTED }; done.complete(false) }
        for (c in subscriptions) {
            val props = gatt.properties(service, c)
            if (props == 0) continue
            val indicate = props and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0 && props and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
            gatt.subscribe(service, c, indicate)
        }
        handle(onConnected)
        val finished = done.await()
        if (finished) delay(1_500) // let the end-of-measurement reply reach the scale
        reader.cancel()
        watcher.cancel()
        if (!finished && _state.value !is ScaleState.Saved) _state.value = ScaleState.Error(tr("The scale disconnected before it finished. Step on it again."))
    }

    private fun save(reading: Reading, target: PairedScale) {
        val now = System.currentTimeMillis()
        val forced = forceNextSave
        forceNextSave = false
        if (!forced && ScaleRecords.isDuplicate(history(), reading.weightKg, now)) {
            _state.value = ScaleState.Saved(reading, now, duplicate = true)
            return
        }
        val provenance = Provenance(pluginId, pluginVersion, device = target.name, deviceKind = "smart_scale")
        ScaleRecords.records(reading, now, provenance, user = ScaleRecords.user(records.value)).forEach(emit)
        log(tr("saved weigh-in {0} kg", reading.weightKg))
        _state.value = ScaleState.Saved(reading, now)
        _weighIns.tryEmit(reading.weightKg)
    }

    companion object {
        private const val KEY_ADDRESS = "scale.address"
        private const val KEY_NAME = "scale.name"
        private const val KEY_PROTOCOL = "scale.protocol"
        private const val KEY_EXTENDED = "scale.extended"
        private const val KEY_UNIT = "scale.unit"
        private const val COOLDOWN_MS = 20_000L
        private const val SESSION_TIMEOUT_MS = 60_000L
    }
}

