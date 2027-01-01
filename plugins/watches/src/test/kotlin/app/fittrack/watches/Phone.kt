package app.fittrack.watches

import app.fittrack.content.ContentPack
import app.fittrack.plugin.Metric
import app.fittrack.pluginkit.CodeStep
import app.fittrack.pluginkit.ConnectedDevice
import app.fittrack.pluginkit.PhoneNotification
import app.fittrack.pluginkit.DeviceAction
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.DeviceSession
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.numbers
import app.fittrack.pluginkit.WorkoutShown
import app.fittrack.shared.fit.FitReadings
import app.fittrack.shared.health.WatchStore
import java.io.File
import java.time.ZoneId
import java.time.ZoneOffset

/** The other end of a plugin's conversation. */
interface PretendDevice {
    /** Packets for the phone. */
    val outbox: ArrayDeque<ByteArray>
    /** Packets for the phone with the characteristic each comes from, for a device that uses more than one. */
    val sent: ArrayDeque<Pair<String, ByteArray>>? get() = null
    fun receive(p: ByteArray)
    /** A packet written to the characteristic [at]. */
    fun receive(at: String, p: ByteArray) = receive(p)
    /** The value of a characteristic the code reads, or null when it has none. */
    fun read(at: String): ByteArray? = null
    fun connect() = Unit
}

/** The plugin files as they are handed out. */
object Files {
    val root = File(System.getProperty("rootDir"))
    fun plugin(name: String): DevicePlugin = InstalledPlugins.devices.read(ContentPack.parse(File(root, "plugins/examples/$name.fittrack").readText())).single()
}

/**
 * What the app does for a watch, without Bluetooth and with a clock of its own: it runs the plugin's code as it is
 * in the file, does what the code asks for, and keeps what the watch saved.
 */
class Phone(
    private val plugin: DevicePlugin,
    private val device: PretendDevice,
    private val store: WatchStore,
    private var now: Long = T0,
    val memory: MutableMap<String, String> = HashMap(),
    settings: Map<String, String> = emptyMap(),
    private val packet: Int = 100,
    private val has: (String) -> Boolean = { true },
    private val timeZone: ZoneId = ZoneOffset.UTC,
    /** The clock only moves with timers, as when a file is checked. */
    private val recording: Boolean = false,
    /** Where the phone is, for a device that asks; null as without permission. */
    var position: ConnectedDevice.Position? = null,
    /** What the person types when the code asks, in turn. */
    private val answers: ArrayDeque<String> = ArrayDeque(),
) {
    /** What the code asked the person. */
    val asked = ArrayList<String>()
    /** How long the code asked to keep the phone's GPS on, each time. */
    val gpsAsked = ArrayList<Long>()
    var ready: DeviceAction.Ready? = null
    var failed: String? = null
    var lost: String? = null
    var battery: Int? = null
    var news = 0
    var bonds = 0
    var synced = 0
    var syncFailed: String? = null
    var progress = 0.0
    val fits = ArrayList<String?>()
    val saved = ArrayList<DeviceAction.Save>()
    val sensors = ArrayList<Pair<Metric, Double>>()
    val log = ArrayList<String>()
    /** What the person tapped on the watch, and how sending its own app went. */
    val acts = ArrayList<String>()
    val appActions = ArrayList<DeviceAction.App>()
    /** What happened and what the code did about it, as a test for the file. */
    val steps = ArrayList<CodeStep>()
    private var port = ""
    private var rings: Long? = null
    private var ms = 0
    private val copied = HashSet(store.copied())
    private val queue = ArrayDeque<CodeStep>()

    private val session = DeviceSession(
        plugin.spec.code!!, plugin.spec.ui.numbers(settings), memory, has, now = { now }, random = { n -> ByteArray(n) { (it + 1).toByte() } }, log = log::add,
        device = object : ConnectedDevice {
            override val address = "AA:BB:CC:DD:EE:FF"
            override val packetSize = packet
            override val phoneMaker = "Maker"
            override val phoneModel = "Model"
            override val zone = timeZone
            override val person = ConnectedDevice.Person(175, 70, 1986, true)
            override fun isCopied(key: String) = key in copied
            override fun position(forMs: Long): ConnectedDevice.Position? { gpsAsked += forMs; return position }
        },
    )

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    private fun happen(step: CodeStep, actions: () -> List<DeviceAction>) {
        steps += step
        for (a in actions()) steps += perform(a)
    }

    private fun perform(a: DeviceAction): CodeStep = when (a) {
        is DeviceAction.Subscribe -> { port = a.at; CodeStep(expect = "subscribe", at = a.at) }
        is DeviceAction.Write -> { check(a.bytes.size <= packet) { "packet of ${a.bytes.size} bytes" }; device.receive(a.at, a.bytes); CodeStep(expect = "write", at = a.at, hex = hex(a.bytes)) }
        is DeviceAction.Read -> { device.read(a.at)?.let { queue += CodeStep(on = "read", at = a.at, hex = hex(it)) }; CodeStep(expect = "read", at = a.at) }
        is DeviceAction.Ask -> { asked += a.question; answers.removeFirstOrNull()?.let { queue += CodeStep(on = "answer", text = it) }; CodeStep(expect = "ask") }
        is DeviceAction.Timer -> { rings = now + a.ms; ms = a.ms; CodeStep(expect = "timer", ms = a.ms) }
        is DeviceAction.Sensor -> { sensors += a.metric to a.value; CodeStep(expect = "sensor", metric = a.metric.name, value = a.value) }
        DeviceAction.Bond -> { bonds++; queue += CodeStep(on = "bonded"); CodeStep(expect = "bond") }
        DeviceAction.Paired -> { queue += CodeStep(on = "connect"); CodeStep(expect = "paired") }
        is DeviceAction.Fail -> { failed = a.reason; CodeStep(expect = "fail") }
        is DeviceAction.Reconnect -> { lost = a.reason; CodeStep(expect = "reconnect") }
        is DeviceAction.Ready -> { ready = a; CodeStep(expect = "ready", text = a.model) }
        is DeviceAction.Battery -> { battery = a.percent; CodeStep(expect = "battery", value = a.percent.toDouble()) }
        DeviceAction.News -> { news++; CodeStep(expect = "news") }
        is DeviceAction.Progress -> { progress = a.part; CodeStep(expect = "progress") }
        DeviceAction.Synced -> { synced++; CodeStep(expect = "synced") }
        is DeviceAction.SyncFailed -> { syncFailed = a.reason; CodeStep(expect = "syncFailed") }
        is DeviceAction.Copied -> { copied += a.key; store.saveCopied(copied); CodeStep(expect = "copied", text = a.key) }
        is DeviceAction.Fit -> {
            fits += a.key
            store.add(FitReadings.of(a.file))
            a.key?.let { copied += it; store.saveCopied(copied) }
            CodeStep(expect = "fit", hex = hex(a.file), text = a.key)
        }
        is DeviceAction.Save -> { saved += a; store.add(a.content); CodeStep(expect = a.kind, data = a.json) }
        is DeviceAction.Act -> { acts += a.id; CodeStep(expect = "act", text = a.id) }
        is DeviceAction.App -> { appActions += a; CodeStep(expect = "app", value = a.part ?: a.installed?.toDouble(), text = a.failed) }
        else -> error("not for a watch: $a")
    }

    /** As the app does on the first connection, and on later ones. */
    fun connect(paired: Boolean = false) {
        if (!paired && session.pairs) happen(CodeStep(on = "pair")) { session.onPair() } else happen(CodeStep(on = "connect")) { session.onConnect() }
        while (queue.isNotEmpty()) nextStep()
        device.connect()
        run(1_000)
    }

    /** What the phone does next by itself: pairing on, the person's answer, a value that was read. */
    private fun nextStep() = queue.removeFirst().let { s ->
        happen(s) {
            when (s.on) {
                "bonded" -> session.onBonded()
                "answer" -> session.onAnswer(s.text!!)
                "read" -> session.onRead(s.at!!, s.hex!!.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
                else -> session.onConnect()
            }
        }
    }

    /** Lets [forMs] go by. Packets arrive as soon as they are sent. */
    fun run(forMs: Long) {
        val until = now + forMs
        val most = steps.size + 100_000
        while (true) {
            check(steps.size < most) { "the two never stop talking: ${steps.takeLast(6)}" }
            if (queue.isNotEmpty()) { nextStep(); continue }
            val sent = device.sent?.removeFirstOrNull()
            if (sent != null) { happen(CodeStep(on = "notify", at = sent.first, hex = hex(sent.second))) { session.onNotify(sent.first, sent.second) }; continue }
            val p = device.outbox.removeFirstOrNull()
            if (p != null) { happen(CodeStep(on = "notify", at = port, hex = hex(p))) { session.onNotify(port, p) }; continue }
            val next = rings?.takeIf { it <= until } ?: break
            now = next
            rings = null
            happen(CodeStep(on = "timer")) { session.onTimer() }
        }
        if (!recording) now = until
    }

    fun sync(sinceS: Long = 0, forMs: Long = 20_000): Phone { happen(CodeStep(on = "sync", value = sinceS.toDouble())) { session.onSync(sinceS) }; run(forMs); return this }
    fun wanted(vararg metrics: Metric) { happen(CodeStep(on = "wanted", text = metrics.joinToString { it.name })) { session.onWanted(metrics.toSet()) }; run(100) }
    fun notification(n: PhoneNotification) {
        val data = kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive(n.id)); put("app", kotlinx.serialization.json.JsonPrimitive(n.app))
            put("appName", kotlinx.serialization.json.JsonPrimitive(n.appName)); put("title", kotlinx.serialization.json.JsonPrimitive(n.title))
            put("text", kotlinx.serialization.json.JsonPrimitive(n.text)); put("kind", kotlinx.serialization.json.JsonPrimitive(n.kind))
            put("time", kotlinx.serialization.json.JsonPrimitive(n.timeS))
        }
        happen(CodeStep(on = "notification", data = data)) { session.onNotification(n) }
        run(100)
    }
    fun notificationGone(id: Int) { happen(CodeStep(on = "notificationGone", value = id.toDouble())) { session.onNotificationGone(id) }; run(100) }
    /** A workout on the phone shows [w], or is over (null). */
    fun workout(w: WorkoutShown?) {
        val data = w?.let {
            kotlinx.serialization.json.buildJsonObject {
                put("sport", kotlinx.serialization.json.JsonPrimitive(it.sport)); put("title", kotlinx.serialization.json.JsonPrimitive(it.title))
                put("paused", kotlinx.serialization.json.JsonPrimitive(it.paused)); put("seconds", kotlinx.serialization.json.JsonPrimitive(it.seconds))
                put("values", kotlinx.serialization.json.JsonArray(it.values.map { v ->
                    kotlinx.serialization.json.buildJsonObject {
                        put("label", kotlinx.serialization.json.JsonPrimitive(v.label)); put("value", kotlinx.serialization.json.JsonPrimitive(v.value))
                        put("unit", kotlinx.serialization.json.JsonPrimitive(v.unit)); v.target?.let { t -> put("target", kotlinx.serialization.json.JsonPrimitive(t)) }
                    }
                }))
                it.step?.let { s ->
                    put("step", kotlinx.serialization.json.buildJsonObject {
                        put("label", kotlinx.serialization.json.JsonPrimitive(s.label)); s.secondsLeft?.let { x -> put("secondsLeft", kotlinx.serialization.json.JsonPrimitive(x)) }
                        s.part?.let { x -> put("part", kotlinx.serialization.json.JsonPrimitive(x)) }; s.next?.let { x -> put("next", kotlinx.serialization.json.JsonPrimitive(x)) }
                    })
                }
                put("actions", kotlinx.serialization.json.JsonArray(it.actions.map { (id, label) ->
                    kotlinx.serialization.json.buildJsonObject { put("id", kotlinx.serialization.json.JsonPrimitive(id)); put("label", kotlinx.serialization.json.JsonPrimitive(label)) }
                }))
            }
        }
        happen(CodeStep(on = "workout", data = data)) { session.onWorkout(w) }
        run(100)
    }
    fun installApp(forMs: Long = 60_000) { happen(CodeStep(on = "installApp")) { session.onInstallApp() }; run(forMs) }
    fun settings(changed: Map<String, String>) { happen(CodeStep(on = "settings")) { session.onSettings(plugin.spec.ui.numbers(changed)) }; run(100) }

    companion object {
        /** What device.now() starts with when a file is checked. */
        const val T0 = 1_767_225_600_000L
    }
}
