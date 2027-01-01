package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.InstalledDevice
import app.fittrack.plugin.MarkerRecord
import app.fittrack.plugin.Measurements
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SensorPrecision
import app.fittrack.plugin.SharedMeasurements
import app.fittrack.plugin.WorkoutControl
import java.util.UUID
import kotlin.math.pow

data class MarkerReading(val id: String, val timeEpochMs: Long, val value: Double, val device: String?)

/** What the app knows when it asks a device plugin what a day's readings mean. */
data class MarkerDay(
    /** At least one, oldest first. */
    val readings: List<Double>,
    val weightKg: Double,
    /** Resting burn for the whole day (Mifflin-St Jeor), before any effect. */
    val restingKcalPerDay: Double,
    /** Answers to the plugin's settings; null for the saved ones. */
    val settings: Map<String, String>? = null,
)

/** An installed device. Throws when the file cannot work at all; finer rules are in [PluginConformance]. */
class DevicePlugin(val pack: ContentPack, val spec: DeviceSpec) : InstalledDevice {
    val id: String get() = pack.id
    override val provenanceId: String get() = InstalledPlugins.provenanceId(pack.id)
    override val label: String get() = pack.text(spec.name)
    /** What it measures; empty for a controller. */
    override val markerLabel: String get() = spec.marker?.let { pack.text(it.name) }.orEmpty()

    /** True for a device that only has buttons: no readings, no numbers to show. */
    val isController: Boolean get() = spec.marker == null && !isWatch

    /** True for a band or watch, which fills the app's days, nights and workouts. */
    val isWatch: Boolean get() = spec.watch != null

    /** Whether a reading can be typed in. */
    val manualEntry: Boolean get() = spec.manualEntry && spec.marker != null

    /** True for a bathroom scale: its readings are weigh-ins, and it is on the Weigh in tab. */
    val isScale: Boolean get() = metric == Metric.BODY_WEIGHT

    /** The app metric this device fills, for markers the goals already use (a scale plugin's BODY_WEIGHT). */
    val metric: Metric? = spec.marker?.metric?.let { m ->
        goalMetrics.firstOrNull { it.name == m } ?: throw IllegalArgumentException("metric must be one of ${goalMetrics.joinToString { it.name }}, or left out")
    } ?: goalMetrics.firstOrNull { it.name == spec.marker?.measurement }

    /** What its marker is called in every plugin that measures the same; null for one the app knows, and for older files. */
    override val measurement: String? = spec.marker?.measurement?.takeIf { metric == null }

    /** The names under which formulas of a sport find its readings. */
    val markerNames: Set<String> = setOfNotNull(spec.marker?.key, measurement?.let(SharedMeasurements::variable))

    /** Whether there is a device to pair, by [DeviceSpec.bluetooth] or [DeviceSpec.code]. */
    val connects: Boolean get() = spec.bluetooth != null || spec.code != null

    /** Services and name beginnings of the devices to offer for pairing. */
    val findServices: List<UUID> = spec.code?.find?.services?.map(::uuid) ?: listOfNotNull(spec.bluetooth?.let { uuid(it.service) })
    val findNames: List<String> = spec.code?.find?.names.orEmpty()
    /** The company number and first bytes the device has to advertise as well. */
    val findMaker: Pair<Int, ByteArray>? = spec.code?.find?.manufacturer?.let { it.id to bytes(it.startsWith) }

    /** Where the names used by the code are on the device. */
    val characteristics: Map<String, Pair<UUID, UUID>> = spec.code?.classic?.let { mapOf(SOCKET to (uuid(it) to uuid(it))) }
        ?: spec.code?.characteristics.orEmpty().mapValues { (_, c) -> uuid(c.service) to uuid(c.characteristic) }

    /** Whether it shows the phone's notifications, see [CodeSpec.notifications]. */
    val notifications: Boolean = spec.code?.notifications == true

    /** Whether it follows the phone's workouts, see [CodeSpec.workouts]. */
    val workouts: Boolean = spec.code?.workouts == true

    /** The service of the serial port of a band or watch that talks over classic Bluetooth, see [CodeSpec.classic]. */
    val classic: UUID? = spec.code?.classic?.let(::uuid)

    /** Live values its code gives to every workout. */
    val gives: Set<Metric> = spec.code?.gives.orEmpty().map { g ->
        DeviceSession.sensorLimits.keys.firstOrNull { it.name == g } ?: throw IllegalArgumentException("gives can have ${DeviceSession.sensorLimits.keys.joinToString { it.name }}, not $g")
    }.toSet()

    /** Buttons the person sets to a command each (api 11). */
    val buttons: List<ButtonSpec> = spec.code?.buttons.orEmpty()

    /** What its buttons can do in a workout. A controller with [buttons] can send every command, as each button can be set to any. */
    val controls: Set<WorkoutControl> = spec.code?.controls.orEmpty().map { c ->
        WorkoutControl.entries.firstOrNull { it.name == c } ?: throw IllegalArgumentException("controls can have ${WorkoutControl.entries.joinToString { it.name }}, not $c")
    }.toSet() + (if (buttons.isEmpty()) emptySet() else WorkoutControl.entries.toSet())

    /**
     * The command [button] sends: what the person [chose] for it (by key; "" for nothing), else its default. Null when
     * it sends nothing or is not one of its buttons.
     */
    fun command(button: String, chose: Map<String, String> = InstalledPlugins.savedButtons(provenanceId)): WorkoutControl? {
        val b = buttons.firstOrNull { it.key == button } ?: return null
        val name = chose[button] ?: b.default
        return WorkoutControl.entries.firstOrNull { it.name == name }
    }

    /** Live values from the wrist make way for those of a strap. */
    val precision: SensorPrecision = if (spec.code?.wrist == true) SensorPrecision.WRIST else SensorPrecision.EXACT

    /** Fields and values in the file that came with [PluginSections.API_WORN]. */
    private fun newer(): List<String> = listOfNotNull(
        "wrist".takeIf { spec.code?.wrist == true }, "freshSeconds".takeIf { spec.code?.freshSeconds != null }, "STEPS in gives".takeIf { Metric.STEPS in gives },
        "onWanted".takeIf { spec.code?.script.orEmpty().any { "onWanted" in it } },
    )

    /** Starts the code for one connection. [memory] is what it kept from earlier ones. Throws [CodeException]. */
    fun session(memory: MutableMap<String, String>, offers: (String) -> Boolean = { true }, device: ConnectedDevice? = null, log: (String) -> Unit = {}): DeviceSession =
        DeviceSession(spec.code!!, spec.ui.numbers(InstalledPlugins.savedSettings(provenanceId)), memory, offers, log = log, device = device)

    val service: UUID? = spec.bluetooth?.let { uuid(it.service) }
    val characteristic: UUID? = spec.bluetooth?.let { uuid(it.characteristic) }
    val indicate: Boolean = when (spec.bluetooth?.mode) {
        null, "notify" -> false
        "indicate" -> true
        else -> throw IllegalArgumentException("mode must be notify or indicate")
    }

    internal val value = spec.bluetooth?.let { Formula.parse(it.value) }
    internal val accept = spec.bluetooth?.accept?.let(Formula::parse)
    internal val effect = spec.effect?.let { Formula.parse(it.kcalPerDay) }

    init {
        require(spec.api in 1..PluginSections.API) { "this plugin needs a newer version of KinAttic (api ${spec.api})" }
        require(spec.code == null || spec.api >= PluginSections.API_CODE) { "code needs \"api\": ${PluginSections.API_CODE}" }
    }

    init {
        require(spec.api >= PluginSections.API_WORN || newer().isEmpty()) { "${newer().joinToString()} needs \"api\": ${PluginSections.API_WORN}" }
        require(spec.api >= PluginSections.API_CONTROLS || (controls.isEmpty() && findMaker == null)) { "controls and manufacturer need \"api\": ${PluginSections.API_CONTROLS}" }
        require(spec.api >= PluginSections.API_GUIDE || (spec.guide == null && WorkoutControl.PAUSE !in controls)) { "guide and PAUSE need \"api\": ${PluginSections.API_GUIDE}" }
        spec.marker?.let { m ->
            if (spec.api < PluginSections.API_SHARED) require(m.measurement == null) { "measurement needs \"api\": ${PluginSections.API_SHARED}" }
            else {
                val ids = "one of ${goalMetrics.joinToString { it.name }}, or an id such as \"body.temperature\""
                require(m.metric == null) { "\"measurement\" replaces \"metric\"" }
                requireNotNull(m.measurement) { "the marker needs a \"measurement\": $ids" }
                require(metric != null || SharedMeasurements.isId(m.measurement)) { "measurement must be $ids" }
            }
        }
        spec.watch?.let {
            require(spec.api >= PluginSections.API_WATCH) { "watch needs \"api\": ${PluginSections.API_WATCH}" }
            require(spec.code != null) { "\"watch\" needs \"code\"" }
            require(spec.marker == null && spec.prompt == null && spec.effect == null) { "a \"watch\" fills the app's own days, nights and workouts: leave out \"marker\", \"prompt\" and \"effect\"" }
        }
        spec.code?.classic?.let {
            require(spec.api >= PluginSections.API_CLASSIC) { "classic needs \"api\": ${PluginSections.API_CLASSIC}" }
            require(isWatch) { "classic Bluetooth is for a band or watch (\"watch\")" }
            require(spec.code!!.characteristics.isEmpty() && spec.code!!.mtu == null) { "a device with \"classic\" has no \"characteristics\" or \"mtu\": its code uses \"$SOCKET\"" }
        }
        if (spec.code?.notifications == true) {
            require(spec.api >= PluginSections.API_NOTIFICATIONS) { "notifications need \"api\": ${PluginSections.API_NOTIFICATIONS}" }
            require(isWatch) { "only a band or watch (\"watch\") shows the phone's notifications" }
        }
        if (spec.code?.workouts == true || spec.code?.app != null) {
            require(spec.api >= PluginSections.API_WORKOUTS) { "workouts and app need \"api\": ${PluginSections.API_WORKOUTS}" }
            require(isWatch) { "only a band or watch (\"watch\") follows workouts or has an app" }
        }
        spec.code?.app?.let { app ->
            require(app.name.isNotBlank() && app.name.length <= 60) { "the app needs a name of up to 60 characters" }
            require(app.version >= 1) { "the app's version is 1 or more" }
            val size = runCatching { app.bytes().size }.getOrElse { throw IllegalArgumentException("the app's \"file\" must be base64") }
            require(size in 1..WatchAppSpec.MAX_BYTES) { "the app's file has 1 to ${WatchAppSpec.MAX_BYTES} bytes" }
        }
        if (spec.api >= PluginSections.API_EVENTS) require(spec.code?.controls.isNullOrEmpty()) { "from \"api\": ${PluginSections.API_EVENTS} a controller names its \"buttons\" and the sports choose what they do: leave out \"controls\"" }
        if (buttons.isNotEmpty()) {
            require(spec.api >= PluginSections.API_BUTTONS) { "buttons need \"api\": ${PluginSections.API_BUTTONS}" }
            require(buttons.size <= MAX_BUTTONS) { "up to $MAX_BUTTONS buttons" }
            require(buttons.map { it.key }.toSet().size == buttons.size) { "every button needs a key of its own" }
            buttons.forEach { b ->
                require(b.key.matches(BUTTON_KEY)) { "a button's key is 1 to 12 letters, digits, + or -, not \"${b.key}\"" }
                require(b.label.isNotBlank() && b.label.length <= 40) { "button ${b.key} needs a label of up to 40 characters" }
                require(b.default.isEmpty() || WorkoutControl.entries.any { it.name == b.default }) { "button ${b.key}: \"default\" must be ${WorkoutControl.entries.joinToString { it.name }} or \"\"" }
            }
        }
        require(spec.marker != null || controls.isNotEmpty() || isWatch) { "\"marker\" is missing; only a device with \"controls\" can go without" }
        require(spec.marker == null || spec.prompt != null) { "\"prompt\" is missing" }
    }

    fun accepts(value: Double): Boolean = spec.marker?.let { value.isFinite() && value in it.min..it.max } == true

    /** The reading in a Bluetooth packet, or null when it holds none (too short, not accepted, out of range). */
    fun decode(packet: ByteArray): Double? {
        val b = spec.bluetooth ?: return null
        val fields = b.fields.mapValues { (_, f) -> read(packet, f) ?: return null }
        if (accept != null && (accept.evaluate(fields) ?: 0.0) == 0.0) return null
        return value?.evaluate(fields)?.takeIf(::accepts)
    }

    internal fun rawEffect(day: MarkerDay): Double? {
        if (effect == null || spec.marker == null || day.readings.isEmpty()) return 0.0
        return effect.evaluate(
            mapOf(
                "average" to day.readings.average(), "lowest" to day.readings.min(), "highest" to day.readings.max(),
                "latest" to day.readings.last(), "count" to day.readings.size.toDouble(), "normal" to spec.marker.normal,
                "weightKg" to day.weightKg, "restingKcalPerDay" to day.restingKcalPerDay,
            ) + spec.ui.numbers(day.settings ?: InstalledPlugins.savedSettings(provenanceId))
        )
    }

    /** Extra (or, below 0, less) energy burnt on a day with these readings. Never more than half the resting burn. */
    override val decimals: Int get() = spec.marker?.decimals ?: 1
    override val changesBurn: Boolean get() = spec.effect != null
    override fun markerPoints(records: List<Record>): List<SeriesRecord.Point> = readings(records).map { SeriesRecord.Point(it.timeEpochMs, it.value) }
    override fun effectKcal(readings: List<Double>, weightKg: Double, restingKcalPerDay: Double): Double = effectKcal(MarkerDay(readings, weightKg, restingKcalPerDay))

    fun effectKcal(day: MarkerDay): Double {
        val limit = day.restingKcalPerDay * MAX_SHARE
        return (rawEffect(day) ?: 0.0).coerceIn(-limit, limit)
    }

    /** A reading as the record to store. */
    fun record(id: String, value: Double, timeEpochMs: Long, device: String? = null): Record {
        val m = requireNotNull(spec.marker) { "it measures nothing" }
        require(accepts(value)) { "$value is outside ${m.min} to ${m.max}" }
        val from = Provenance(provenanceId, pack.version.toString(), device, if (device == null) "manual" else "ble_sensor")
        return if (metric != null) SampleRecord(from, metric, timeEpochMs, value, id)
        else MarkerRecord(from, id, m.key, m.unit, timeEpochMs, value, measurement)
    }

    /** This plugin's readings among [records] (already without deleted ones), oldest first. */
    fun readings(records: List<Record>): List<MarkerReading> = records.mapNotNull { r ->
        when {
            r.provenance.pluginId != provenanceId -> null
            r is MarkerRecord && r.marker == spec.marker?.key -> MarkerReading(r.id, r.timeEpochMs, r.value, r.provenance.device)
            r is SampleRecord && r.metric == metric && r.id != null -> MarkerReading(r.id!!, r.timeEpochMs, r.value, r.provenance.device)
            else -> null
        }
    }.sortedBy { it.timeEpochMs }

    companion object {
        /** Values every effect formula can use. */
        val variables = setOf("average", "lowest", "highest", "latest", "count", "normal", "weightKg", "restingKcalPerDay")
        val goalMetrics: List<Metric> get() = Measurements.forGoals
        const val MAX_SHARE = 0.5
        const val MAX_BUTTONS = 16
        private val BUTTON_KEY = Regex("[A-Za-z0-9+-]{1,12}")

        private val short = Regex("[0-9a-fA-F]{4}")
        private val full = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

        fun uuid(text: String): UUID = when {
            short.matches(text) -> UUID.fromString("0000$text-0000-1000-8000-00805f9b34fb")
            full.matches(text) -> UUID.fromString(text)
            else -> throw IllegalArgumentException("\"$text\" is not a Bluetooth id (4 hex digits or a full UUID)")
        }

        fun bytes(hex: String): ByteArray {
            val h = hex.filterNot { it.isWhitespace() }
            require(h.isNotEmpty() && h.length % 2 == 0 && h.all { it.digitToIntOrNull(16) != null }) { "\"$hex\" is not a packet in hex" }
            return h.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }

        /** One field of a packet, or null when it is not there or says "no value". */
        internal fun read(p: ByteArray, f: FieldSpec): Double? {
            if (f.offset < 0 || f.offset.toLong() + f.type.bytes > p.size) return null
            var n = 0L
            for (k in 0 until f.type.bytes) {
                val b = p[f.offset + k].toLong() and 0xFF
                n = n or (b shl 8 * if (f.bigEndian) f.type.bytes - 1 - k else k)
            }
            return when (f.type) {
                FieldType.UINT8, FieldType.UINT16, FieldType.UINT32 -> n.toDouble()
                FieldType.INT8 -> n.toByte().toDouble()
                FieldType.INT16 -> n.toShort().toDouble()
                FieldType.INT32 -> n.toInt().toDouble()
                FieldType.FLOAT32 -> Float.fromBits(n.toInt()).toDouble().takeIf { it.isFinite() }
                FieldType.MEDFLOAT32 -> medical(n, mantissaBits = 24, exponentBits = 8)
                FieldType.MEDFLOAT16 -> medical(n, mantissaBits = 12, exponentBits = 4)
            }
        }

        /** IEEE 11073 numbers: a signed exponent of ten above a signed whole number, with a few codes for "none". */
        private fun medical(n: Long, mantissaBits: Int, exponentBits: Int): Double? {
            fun signed(v: Long, bits: Int) = if (v >= (1L shl bits - 1)) v - (1L shl bits) else v
            val m = n and ((1L shl mantissaBits) - 1)
            val e = signed(n shr mantissaBits, exponentBits).toInt()
            val half = 1L shl mantissaBits - 1
            // +INFINITY, NaN, NRes, reserved, -INFINITY sit around the largest number, with exponent 0.
            if (e == 0 && m in half - 2..half + 2) return null
            val v = signed(m, mantissaBits)
            // Dividing keeps 366 x 10^-1 at exactly 36.6.
            return if (e < 0) v / 10.0.pow(-e) else v * 10.0.pow(e)
        }
    }
}
