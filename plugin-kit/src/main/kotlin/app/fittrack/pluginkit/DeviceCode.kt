package app.fittrack.pluginkit

import app.fittrack.plugin.Measurements
import app.fittrack.plugin.Metric
import app.fittrack.plugin.WorkoutControl
import app.fittrack.shared.Crc16
import app.fittrack.shared.health.WatchContent
import app.fittrack.shared.health.WatchDay
import app.fittrack.shared.health.WatchMinute
import app.fittrack.shared.health.WatchSleep
import app.fittrack.shared.health.WatchWorkout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.NativeJSON
import org.mozilla.javascript.NativeObject
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * JavaScript for a device that a list of fields cannot describe: one with its own pairing, a
 * handshake, encryption or commands. The code only reacts to what happens (connected, a packet, an
 * answer from the person) and asks for actions; the app does the Bluetooth. What it learns has to be
 * handed over as readings of the plugin's marker or as [gives], which every other plugin understands.
 */
@Serializable
data class CodeSpec(
    val find: FindSpec,
    /** The characteristics the code uses, by the names it gives them. Empty for a device with [classic]. */
    val characteristics: Map<String, CharacteristicSpec> = emptyMap(),
    /**
     * For a band or watch that talks over classic Bluetooth instead (api 14): the service of its serial port, a UUID or
     * 4 hex digits such as "1101". Its code writes to and hears from the one connection as [SOCKET].
     */
    val classic: String? = null,
    /** Live values it sends to every workout: HEART_RATE, POWER, CADENCE, SPEED or STEPS (the device's total of the day). */
    val gives: List<String> = emptyList(),
    /** What its buttons do in a workout: POWER_UP, POWER_DOWN. */
    val controls: List<String> = emptyList(),
    /** Its buttons, each set by the person to one of the commands (api 11). The code reports them with `device.button(key)`. */
    val buttons: List<ButtonSpec> = emptyList(),
    /** True for a band or watch: its heart rate stands back while a strap has one, and fills the gaps. */
    val wrist: Boolean = false,
    /** How long a live value counts, for a device that reports less often than every 5 seconds. */
    val freshSeconds: Int? = null,
    /** Set when the device sends packets of more than 20 bytes: the longest one plus 3. */
    val mtu: Int? = null,
    /** True for a band or watch that shows the phone's notifications (api 15): its code gets `onNotification` and `onNotificationGone`. */
    val notifications: Boolean = false,
    /**
     * True for a watch that follows the phone's workouts (api 16): its code gets `onWorkout` with what the workout shows
     * and which actions it has, and reports a tap on one of them with `watch.act(id)`.
     */
    val workouts: Boolean = false,
    /** An app for the watch itself, which its code installs on it (api 16), see [WatchAppSpec]. */
    val app: WatchAppSpec? = null,
    /** The JavaScript, one line per entry. */
    val script: List<String>,
    /** Conversations with a pretend device. */
    val tests: List<CodeTest>,
)

/**
 * Which devices are offered for pairing: any that advertises one of the services or whose name starts with one of
 * the names. With [manufacturer] only those of them that also send this maker's data.
 */
@Serializable
data class FindSpec(val services: List<String> = emptyList(), val names: List<String> = emptyList(), val manufacturer: ManufacturerSpec? = null)

/** The maker's Bluetooth company number and how its advertised data begins, in hex. Tells models with the same name apart. */
@Serializable
data class ManufacturerSpec(val id: Int, val startsWith: String)

/**
 * A button of a controller. [key] is its name in the code and in the settings, [label] what the person sees, [default]
 * the command it sends until the person chooses another one: a [WorkoutControl] name, or "" for nothing.
 */
@Serializable
data class ButtonSpec(val key: String, val label: String, val default: String = "")

/**
 * An app that runs on the watch itself, such as a training screen. [file] is what the watch takes to install it, in
 * base64; the code reads it as the file "app" and sends it in its own way. [version] goes up with every change, so
 * that the code knows when the watch needs it again.
 */
@Serializable
data class WatchAppSpec(val name: String, val version: Int, val file: String) {
    /** The file's bytes; throws for a [file] that is not base64. */
    fun bytes(): ByteArray = java.util.Base64.getDecoder().decode(file)

    companion object {
        /** Bigger apps would take minutes to send. */
        const val MAX_BYTES = 1_000_000
    }
}

@Serializable
data class CharacteristicSpec(val service: String, val characteristic: String)

/** The name under which the code of a device with [CodeSpec.classic] writes to and hears from its serial port. */
const val SOCKET = "socket"

/** The names the code can use for where it writes and what it hears. */
val CodeSpec.channels: Set<String> get() = if (classic != null) setOf(SOCKET) else characteristics.keys

@Serializable
data class CodeTest(
    val name: String = "",
    val settings: Map<String, String> = emptyMap(),
    /** What each button sends in this test, by its key, instead of its default. */
    val buttons: Map<String, String> = emptyMap(),
    /** What the code remembered from an earlier pairing. */
    val remembered: Map<String, String> = emptyMap(),
    /** Characteristics this pretend device does not have. */
    val missing: List<String> = emptyList(),
    val steps: List<CodeStep>,
)

/** Either something that happens ([on]) or the next thing the code has to do about it ([expect]). */
@Serializable
data class CodeStep(
    val on: String? = null,
    val expect: String? = null,
    /** Name of the characteristic. */
    val at: String? = null,
    val hex: String? = null,
    val text: String? = null,
    val value: Double? = null,
    val metric: String? = null,
    val ms: Int? = null,
    /** What a band or watch hands over, for "minutes", "sleep", "day" and "workout". */
    val data: JsonElement? = null,
)

/** What the code wants done, in order. */
sealed interface DeviceAction {
    data class Subscribe(val at: String, val indicate: Boolean) : DeviceAction
    /** [withResponse] null means: whatever the characteristic supports. */
    class Write(val at: String, val bytes: ByteArray, val withResponse: Boolean?) : DeviceAction
    data class Read(val at: String) : DeviceAction
    data class Timer(val ms: Int) : DeviceAction
    data class Reading(val value: Double) : DeviceAction
    data class Sensor(val metric: Metric, val value: Double) : DeviceAction
    /** A button that does something in a workout. */
    data class Press(val control: WorkoutControl) : DeviceAction
    /**
     * One of its [CodeSpec.buttons] went down ([down] true) or came up (false), or, null, was pressed on a device
     * that does not say when it comes up. The sports decide what it does.
     */
    data class Button(val key: String, val down: Boolean? = null) : DeviceAction
    /** Android's own Bluetooth pairing. */
    data object Bond : DeviceAction
    /** Ask the person for something, such as the code on the device's screen. */
    data class Ask(val question: String) : DeviceAction
    data object Paired : DeviceAction
    data class Fail(val reason: String) : DeviceAction

    // Of a band or watch.
    /** This connection is of no use; the app makes a new one after a while. */
    data class Reconnect(val reason: String) : DeviceAction
    /** It let us in and takes questions. */
    data class Ready(val model: String?, val software: String?, val battery: Int?) : DeviceAction
    data class Battery(val percent: Int) : DeviceAction
    /** It has something new to copy. */
    data object News : DeviceAction
    /** 0 to 1. */
    data class Progress(val part: Double) : DeviceAction
    /** Everything asked for with onSync is copied. */
    data object Synced : DeviceAction
    data class SyncFailed(val reason: String) : DeviceAction
    /** Something it saved; [json] is what the script gave, for the tests. */
    class Save(val kind: String, val json: JsonElement, val content: WatchContent) : DeviceAction
    /** A FIT file. [key] counts as copied once it could be read. */
    class Fit(val file: ByteArray, val key: String?) : DeviceAction
    /** [key] was copied completely. */
    data class Copied(val key: String) : DeviceAction
    /** The person tapped the action [id] of the workout on the watch. */
    data class Act(val id: String) : DeviceAction
    /** Sending the watch's own app: [part] 0 to 1 while it goes, [installed] once the watch has it, [failed] why it did not work. */
    data class App(val part: Double? = null, val installed: Int? = null, val failed: String? = null) : DeviceAction
}

/**
 * What a workout on the phone shows, for a watch with [CodeSpec.workouts]. Texts are already in the person's language.
 * [values]: label, value, unit and target of each number. [step]: the step of a planned workout. [actions]: what a tap
 * on the watch can do, as id and label.
 */
data class WorkoutShown(
    val sport: String,
    val title: String,
    val paused: Boolean,
    val seconds: Long,
    val values: List<Value> = emptyList(),
    val step: Step? = null,
    val actions: List<Pair<String, String>> = emptyList(),
) {
    data class Value(val label: String, val value: String, val unit: String = "", val target: String? = null)
    data class Step(val label: String, val secondsLeft: Long? = null, val part: Double? = null, val next: String? = null)
}

/** What the code of a band or watch gets to know about the phone and the person. */
interface ConnectedDevice {
    val address: String
    /** Bytes that fit in one write. */
    val packetSize: Int
    val phoneMaker: String
    val phoneModel: String
    val zone: ZoneId
    /** Null as long as the person has not filled in the body profile. */
    val person: Person?
    fun isCopied(key: String): Boolean

    /**
     * The phone's newest position, or null without one (no permission, location off, no fix yet). Keeps the phone's GPS
     * on for [forMs] more, at most [MAX_POSITION_MS]: a band that is starting a workout gets a head start from it.
     */
    fun position(forMs: Long): Position? = null

    class Person(val heightCm: Int, val weightKg: Int, val birthYear: Int, val male: Boolean)

    class Position(val lat: Double, val lon: Double, val altitudeM: Double?, val accuracyM: Double, val timeEpochMs: Long)

    companion object {
        /** The phone's GPS is never kept on longer for a device: two minutes (user, Dec 29). */
        const val MAX_POSITION_MS = 120_000L
    }
}

/**
 * A notification of another app on the phone, for a band or watch that shows them (api 15). [id] stays the same while
 * the app changes the notification, and is what `onNotificationGone` names. [kind] is one of [KINDS]. [timeS] is when the
 * app posted it, in seconds since 1970.
 */
data class PhoneNotification(val id: Int, val app: String, val appName: String, val title: String, val text: String, val kind: String, val timeS: Long) {
    companion object {
        /** What the notification is about, as the app says it: an incoming call, a missed one, a message, an e-mail, an event (reminder, alarm) or anything else. */
        val KINDS = listOf("call", "missedCall", "alarm", "message", "email", "event", "other")
        /** Longer texts are cut: no watch shows more. */
        const val MAX_TEXT = 1000
        const val MAX_TITLE = 200
    }
}

/** The code broke, ran too long or asked for something it may not. */
class CodeException(message: String) : Exception(message)

/**
 * One connection to a device, run by its plugin's code.
 *
 * The code runs in an interpreter that has the language itself and nothing else: no files, no
 * network, no Android, no other plugin's data. Its only way out is the `device` object below, and
 * that only reaches the device the person picked. Every call has a limit on work and time. Not
 * thread safe: use it from one thread at a time.
 */
class DeviceSession(
    private val code: CodeSpec,
    private val settings: Map<String, Double>,
    /** Small texts the code keeps between connections, such as a key from pairing. */
    val memory: MutableMap<String, String>,
    /** Whether the connected device has a characteristic, by the name the code uses. */
    private val offers: (String) -> Boolean = { true },
    private val now: () -> Long = System::currentTimeMillis,
    private val random: (Int) -> ByteArray = { n -> ByteArray(n).also(SecureRandom()::nextBytes) },
    private val log: (String) -> Unit = {},
    /** Set for a band or watch: the script then has the `watch` and `files` objects too. */
    private val device: ConnectedDevice? = null,
) {
    private val out = ArrayList<DeviceAction>()
    private val files = HashMap<String, ByteArrayOutputStream>()
    private lateinit var scope: ScriptableObject

    init {
        if (device != null) code.app?.let { files[APP_FILE] = ByteArrayOutputStream().apply { write(it.bytes()) } }
        run {
            scope = it.initSafeStandardObjects(null, false)
            tame()
            install(it)
            compiled(it, code.script.joinToString("\n")).exec(it, scope)
        }
        if (out.isNotEmpty()) throw CodeException("the script does something before anything happened; put it in onConnect")
        if (!has("onConnect")) throw CodeException("the script needs function onConnect()")
    }

    /** Whether it has pairing steps of its own. If not, a first connection that works is enough. */
    val pairs: Boolean get() = has("onPair")

    fun onPair(): List<DeviceAction> = call("onPair")
    fun onConnect(): List<DeviceAction> = call("onConnect")
    fun onNotify(at: String, bytes: ByteArray): List<DeviceAction> = call("onNotify", at, bytes)
    fun onRead(at: String, bytes: ByteArray): List<DeviceAction> = call("onRead", at, bytes)
    fun onTimer(): List<DeviceAction> = call("onTimer")
    fun onAnswer(text: String): List<DeviceAction> = call("onAnswer", text)
    fun onBonded(): List<DeviceAction> = call("onBonded")

    /** Workouts want [metrics] measured and let the buttons do [controls] from now on; none when no workout runs or needs this device. */
    fun onWanted(metrics: Set<Metric>, controls: Set<WorkoutControl> = emptySet()): List<DeviceAction> = call("onWanted", metrics.map { it.name }.toSet() + controls.map { it.name })

    /** Copy what is new since [sinceSeconds] (1970). */
    fun onSync(sinceSeconds: Long): List<DeviceAction> = call("onSync", sinceSeconds.toDouble())

    /** The phone shows [n], or shows it changed: a band or watch with [CodeSpec.notifications] can show it too. */
    fun onNotification(n: PhoneNotification): List<DeviceAction> {
        out.clear()
        run { cx ->
            val f = ScriptableObject.getProperty(scope, "onNotification") as? Function ?: return@run
            val o = cx.newObject(scope)
            listOf(
                "id" to n.id.toDouble(), "app" to n.app.take(PhoneNotification.MAX_TITLE), "appName" to n.appName.take(PhoneNotification.MAX_TITLE),
                "title" to n.title.take(PhoneNotification.MAX_TITLE), "text" to n.text.take(PhoneNotification.MAX_TEXT), "kind" to n.kind, "time" to n.timeS.toDouble(),
            ).forEach { (k, v) -> ScriptableObject.putProperty(o, k, v) }
            f.call(cx, scope, scope, arrayOf<Any>(o))
        }
        return out.toList()
    }

    /** The notification [id] is gone from the phone: read, dismissed, or for a call answered or over. */
    fun onNotificationGone(id: Int): List<DeviceAction> = call("onNotificationGone", id.toDouble())

    /** A workout on the phone shows [w] now, or none runs (null): a watch with [CodeSpec.workouts] can show it too. */
    fun onWorkout(w: WorkoutShown?): List<DeviceAction> {
        out.clear()
        run { cx ->
            val f = ScriptableObject.getProperty(scope, "onWorkout") as? Function ?: return@run
            fun obj(vararg values: Pair<String, Any?>): Scriptable = cx.newObject(scope).also { o -> values.forEach { (k, v) -> ScriptableObject.putProperty(o, k, v) } }
            fun t(s: String?, n: Int = 60) = s?.take(n)
            val arg: Any? = w?.let {
                obj(
                    "sport" to t(it.sport, 100), "title" to t(it.title), "paused" to it.paused, "seconds" to it.seconds.toDouble(),
                    "values" to cx.newArray(scope, it.values.take(MAX_SHOWN).map { v -> obj("label" to t(v.label, 30), "value" to t(v.value, 20), "unit" to t(v.unit, 12), "target" to t(v.target, 20)) }.toTypedArray<Any>()),
                    "step" to it.step?.let { s -> obj("label" to t(s.label), "secondsLeft" to s.secondsLeft?.toDouble(), "part" to s.part?.coerceIn(0.0, 1.0), "next" to t(s.next)) },
                    "actions" to cx.newArray(scope, it.actions.take(MAX_SHOWN).map { (id, label) -> obj("id" to t(id, 40), "label" to t(label, 30)) }.toTypedArray<Any>()),
                )
            }
            f.call(cx, scope, scope, arrayOf(arg))
        }
        return out.toList()
    }

    /** The person asks to install the watch's own app ([CodeSpec.app]) again. */
    fun onInstallApp(): List<DeviceAction> = call("onInstallApp")

    /** The person changed a setting while the device is connected. */
    fun onSettings(now: Map<String, Double>): List<DeviceAction> {
        val s = ScriptableObject.getProperty(scope, "settings") as ScriptableObject
        now.forEach { (k, v) -> if (s.has(k, s)) s.setAttributes(k, ScriptableObject.EMPTY); s.defineProperty(k, v, FIXED) }
        return call("onSettings")
    }

    private fun has(name: String) = ScriptableObject.getProperty(scope, name) is Function

    /** Calls a function of the script; one it does not have is skipped. */
    private fun call(name: String, vararg args: Any): List<DeviceAction> {
        out.clear()
        run { cx ->
            val f = ScriptableObject.getProperty(scope, name) as? Function ?: return@run
            f.call(cx, scope, scope, args.map { a -> when (a) { is ByteArray -> array(cx, a); is Set<*> -> cx.newArray(scope, a.map { it as String }.sorted().toTypedArray<Any>()); else -> a } }.toTypedArray())
        }
        return out.toList()
    }

    /** Set when a call never came back: nothing the script still does may count. */
    @Volatile private var dead = false

    /**
     * Runs [body] on a thread of its own and gives up on it after a while. The limits inside the interpreter only
     * see steps of the script; one step can also start work that has no end, and then only waiting no longer helps.
     */
    private fun run(body: (Context) -> Unit) {
        if (dead) throw CodeException(TOO_LONG)
        val work = FutureTask { limited(body) }
        threads.execute(work)
        val error = try {
            work.get(GIVE_UP_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            dead = true
            CodeException(TOO_LONG)
        } catch (e: InterruptedException) {
            dead = true
            throw e
        }
        if (error != null) throw error
    }

    /** What went wrong, whatever it was: no fault of a script may reach the app as anything but a [CodeException]. */
    private fun limited(body: (Context) -> Unit): CodeException? {
        val cx = Limits.enterContext() as Limits.Limited
        cx.restart()
        return try {
            body(cx)
            null
        } catch (e: RhinoException) {
            CodeException(if (e.lineNumber() > 0) "line ${e.lineNumber()}: ${e.details()}" else e.details())
        } catch (e: TooMuch) {
            CodeException(e.message!!)
        } catch (_: StackOverflowError) {
            CodeException("the script calls itself too deeply")
        } catch (_: OutOfMemoryError) {
            CodeException("the script uses too much memory")
        } catch (e: Exception) {
            CodeException("the script does something that does not work here (${e.message ?: e.javaClass.simpleName})")
        } finally {
            Context.exit()
        }
    }

    /**
     * Makes the functions of the language that go through a whole list, or make a long text, refuse absurd sizes.
     * They are one step for the interpreter, so its limits would not notice, and the memory is the app's own.
     */
    private fun tame() {
        fun wrap(owner: ScriptableObject, name: String, check: (Context, Scriptable?, Array<Any?>) -> Unit) {
            val f = ScriptableObject.getProperty(owner, name) as? Function ?: return
            val tamed = object : BaseFunction(scope, getFunctionPrototype(scope)) {
                override fun getFunctionName() = name
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable?, a: Array<Any?>): Any? { check(cx, thisObj, a); return f.call(cx, scope, thisObj, a) }
            }
            owner.defineProperty(name, tamed, ScriptableObject.DONTENUM)
        }
        fun size(of: Any?) { if (of is Scriptable && Context.toNumber(ScriptableObject.getProperty(of, "length")).let { it > MAX_LENGTH }) throw oops("a list may have up to $MAX_LENGTH entries") }
        fun longText(n: Double) { if (n > MAX_LENGTH) throw oops("a text may have up to $MAX_LENGTH characters") }
        val array = ScriptableObject.getProperty(scope, "Array") as ScriptableObject
        val lists = ScriptableObject.getClassPrototype(scope, "Array") as ScriptableObject
        lists.allIds.filterIsInstance<String>().filter { it != "constructor" }.forEach { wrap(lists, it) { _, on, _ -> size(on) } }
        wrap(array, "from") { _, _, a -> size(a.getOrNull(0)) }
        val texts = ScriptableObject.getClassPrototype(scope, "String") as ScriptableObject
        wrap(texts, "repeat") { _, on, a -> longText(Context.toString(on).length * Context.toNumber(a.getOrNull(0))) }
        listOf("padStart", "padEnd").forEach { wrap(texts, it) { _, _, a -> longText(Context.toNumber(a.getOrNull(0))) } }
    }

    // What the script can use

    private fun install(cx: Context) {
        val own = group(cx, "device")
        own.fn("has", 1) { a -> offers(at(a, 0)) }
        own.fn("subscribe", 1) { a -> act(DeviceAction.Subscribe(at(a, 0), a.getOrNull(1) == true)) }
        own.fn("write", 2) { a -> act(DeviceAction.Write(at(a, 0), bytes(a.getOrNull(1), MAX_PACKET), a.getOrNull(2) as? Boolean)) }
        own.fn("read", 1) { a -> act(DeviceAction.Read(at(a, 0))) }
        own.fn("timer", 1) { a -> act(DeviceAction.Timer(number(a, 0).toInt().coerceIn(MIN_TIMER_MS, 60_000))) }
        own.fn("reading", 1) { a -> act(DeviceAction.Reading(number(a, 0))) }
        own.fn("sensor", 2) { a ->
            val name = text(a, 0)
            if (name !in code.gives) throw oops("\"$name\" is not in \"gives\"")
            act(DeviceAction.Sensor(sensorLimits.keys.first { it.name == name }, number(a, 1)))
        }
        own.fn("press", 1) { a ->
            val name = text(a, 0)
            if (name !in code.controls) throw oops("\"$name\" is not in \"controls\"")
            act(DeviceAction.Press(WorkoutControl.entries.first { it.name == name }))
        }
        own.fn("button", 1) { a ->
            val key = text(a, 0)
            if (code.buttons.none { it.key == key }) throw oops("\"$key\" is not in \"buttons\"")
            act(DeviceAction.Button(key, a.getOrNull(1) as? Boolean))
        }
        own.fn("bond", 0) { act(DeviceAction.Bond) }
        own.fn("ask", 1) { a -> act(DeviceAction.Ask(text(a, 0).take(120))) }
        own.fn("paired", 0) { act(DeviceAction.Paired) }
        own.fn("fail", 1) { a -> act(DeviceAction.Fail(text(a, 0).take(if (device == null) 120 else 300))) }
        own.fn("remember", 2) { a ->
            val key = text(a, 0)
            val value = text(a, 1)
            if (dead) throw TooMuch(TOO_LONG)
            if (key.length > 40 || value.length > 1000 || (key !in memory && memory.size >= 20)) throw oops("remember keeps up to 20 texts of 1000 characters")
            memory[key] = value
        }
        own.fn("recall", 1) { a -> memory[text(a, 0)] }
        own.fn("now", 0) { now().toDouble() }
        own.fn("log", 1) { a -> log(Context.toString(a.getOrNull(0)).take(300)) }

        val b = group(cx, "bytes")
        b.fn("hex", 1) { a -> bytes(a.getOrNull(0)).joinToString("") { "%02x".format(it) } }
        b.fn("from", 1) { a -> array(Context.getCurrentContext(), runCatching { DevicePlugin.bytes(text(a, 0)) }.getOrElse { throw oops(it.message ?: "not hex") }) }
        b.fn("text", 1) { a -> array(Context.getCurrentContext(), text(a, 0).toByteArray()) }
        b.fn("random", 1) { a -> array(Context.getCurrentContext(), random(number(a, 0).toInt().coerceIn(0, 256))) }
        b.fn("sha256", 1) { a -> array(Context.getCurrentContext(), MessageDigest.getInstance("SHA-256").digest(bytes(a.getOrNull(0)))) }
        b.fn("hmacSha256", 2) { a -> crypto { Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(bytes(a.getOrNull(0)), "HmacSHA256")); doFinal(bytes(a.getOrNull(1))) } } }
        // Single blocks, from which a script can build whichever mode its device uses.
        b.fn("aesEncrypt", 2) { a -> aes(Cipher.ENCRYPT_MODE, a) }
        b.fn("aesDecrypt", 2) { a -> aes(Cipher.DECRYPT_MODE, a) }

        device?.let { installWatch(cx, it, own, b) }

        val s = group(cx, "settings")
        settings.forEach { (k, v) -> s.defineProperty(k, v, FIXED) }
    }

    private fun installWatch(cx: Context, d: ConnectedDevice, own: ScriptableObject, b: ScriptableObject) {
        fun answer(vararg values: Pair<String, Any?>): Any = Context.getCurrentContext().newObject(scope).also { o -> values.forEach { (k, v) -> ScriptableObject.putProperty(o, k, v) } }
        own.fn("reconnect", 1) { a -> act(DeviceAction.Reconnect(text(a, 0).take(200))) }
        own.fn("address", 0) { d.address }
        own.fn("packetSize", 0) { d.packetSize }
        own.fn("phone", 0) { answer("maker" to d.phoneMaker, "model" to d.phoneModel) }
        // The phone's position for a head start, in seconds the phone's GPS stays on for it: see ConnectedDevice.position.
        own.fn("position", 1) { a ->
            d.position((number(a, 0) * 1000).toLong().coerceIn(0, ConnectedDevice.MAX_POSITION_MS))?.let { p ->
                answer("lat" to p.lat, "lon" to p.lon, "altitude" to p.altitudeM, "accuracy" to p.accuracyM, "time" to p.timeEpochMs.toDouble())
            }
        }
        // 8 bytes, most significant first, as the Huawei bands take a number with a fraction.
        b.fn("double", 1) { a -> array(Context.getCurrentContext(), java.nio.ByteBuffer.allocate(8).putDouble(number(a, 0)).array()) }
        own.fn("person", 0) { d.person?.let { p -> answer("heightCm" to p.heightCm, "weightKg" to p.weightKg, "birthYear" to p.birthYear, "male" to p.male) } }
        // Seconds to add to universal time, and when that changes next.
        own.fn("clock", 1) { a ->
            val at = Instant.ofEpochSecond((a.getOrNull(0) as? Number)?.toLong() ?: (now() / 1000))
            val next = d.zone.rules.nextTransition(at)
            answer("offset" to d.zone.rules.getOffset(at).totalSeconds, "changes" to next?.toEpochSecond()?.toDouble())
        }

        b.fn("crc16", 3) { a ->
            val data = bytes(a.getOrNull(1))
            val start = (a.getOrNull(2) as? Number)?.toInt() ?: 0
            when (text(a, 0)) { "arc" -> Crc16.arc(data, start = start); "xmodem" -> Crc16.xmodem(data, start = start); else -> throw oops("crc16 knows \"arc\" and \"xmodem\"") }
        }
        // Messages without a zero inside, so that a zero can mark where each ends (COBS).
        b.fn("cobs", 1) { a -> array(Context.getCurrentContext(), Cobs.encode(bytes(a.getOrNull(0)))) }
        b.fn("uncobs", 1) { a -> array(Context.getCurrentContext(), Cobs.decode(bytes(a.getOrNull(0)))) }
        fun cipher(mode: Int, a: Array<Any?>) = crypto {
            val key = SecretKeySpec(bytes(a.getOrNull(1)), "AES")
            val iv = bytes(a.getOrNull(2))
            val c = when (text(a, 0)) {
                "CBC" -> Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(mode, key, IvParameterSpec(iv)) }
                "GCM" -> Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, iv)) }
                // Counter mode, the counter starting at iv (16 bytes). Any length of data.
                "CTR" -> Cipher.getInstance("AES/CTR/NoPadding").apply { init(mode, key, IvParameterSpec(iv)) }
                else -> throw oops("the modes are \"CBC\", \"GCM\" and \"CTR\"")
            }
            c.doFinal(bytes(a.getOrNull(3)))
        }
        b.fn("encrypt", 4) { a -> cipher(Cipher.ENCRYPT_MODE, a) }
        b.fn("decrypt", 4) { a -> cipher(Cipher.DECRYPT_MODE, a) }
        b.fn("pbkdf2", 3) { a ->
            val rounds = number(a, 2).toInt()
            if (rounds !in 1..10_000) throw oops("1 to 10000 rounds")
            crypto { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(text(a, 0).toCharArray(), bytes(a.getOrNull(1)), rounds, 256)).encoded }
        }

        // Files are kept outside of the script, which would need many times their size.
        val f = group(cx, "files")
        fun file(a: Array<Any?>) = files[text(a, 0)] ?: throw oops("there is no file \"${text(a, 0)}\"")
        f.fn("begin", 1) { a -> if (files.keys.count { it != APP_FILE } >= MAX_FILES && text(a, 0) !in files) throw oops("at most $MAX_FILES files"); files[text(a, 0)] = ByteArrayOutputStream() }
        f.fn("add", 2) { a ->
            val more = bytes(a.getOrNull(1))
            if (files.values.sumOf { it.size() } + more.size > MAX_FILE_BYTES) throw oops("files may have up to $MAX_FILE_BYTES bytes")
            file(a).apply { write(more) }.size()
        }
        f.fn("size", 1) { a -> files[text(a, 0)]?.size() ?: 0 }
        f.fn("part", 3) { a ->
            val all = file(a).toByteArray()
            val from = number(a, 1).toInt().coerceIn(0, all.size)
            array(Context.getCurrentContext(), all.copyOfRange(from, (from + number(a, 2).toInt().coerceIn(0, 65_536)).coerceAtMost(all.size)))
        }
        // Numbers at fixed places in a file made of rows of the same length: [[place in the row, type], ...].
        f.fn("rows", 6) { a ->
            val all = file(a).toByteArray()
            val from = number(a, 1).toInt().coerceAtLeast(0)
            val size = number(a, 2).toInt().coerceAtLeast(1)
            val most = number(a, 3).toInt().coerceIn(0, MAX_ROWS)
            val fields = (a.getOrNull(4) as? List<*>).orEmpty().map { f ->
                val (offset, type) = (f as? List<*>)?.takeIf { it.size == 2 } ?: throw oops("a field is [place, type]")
                FieldSpec((offset as? Number)?.toInt() ?: throw oops("a field is [place, type]"), FieldType.entries.firstOrNull { it.name == type.toString() } ?: throw oops("there is no type $type"), a.getOrNull(5) == true)
            }
            if (fields.size > 20) throw oops("at most 20 fields")
            val cx2 = Context.getCurrentContext()
            val rows = ArrayList<Any?>()
            var at = from
            while (rows.size < most && at + size <= all.size) {
                val row = all.copyOfRange(at, at + size)
                rows += cx2.newArray(scope, Array<Any?>(fields.size) { DevicePlugin.read(row, fields[it]) })
                at += size
            }
            cx2.newArray(scope, rows.toTypedArray())
        }
        // True when the file was compressed (zlib) and now is not.
        f.fn("inflate", 1) { a -> inflate(file(a).toByteArray())?.let { plain -> files[text(a, 0)] = ByteArrayOutputStream().apply { write(plain) } } != null }

        val w = group(cx, "watch")
        w.fn("ready", 1) { a ->
            val about = a.getOrNull(0) as? Scriptable
            fun of(name: String) = about?.let { ScriptableObject.getProperty(it, name) }
            act(DeviceAction.Ready((of("model") as? CharSequence)?.toString()?.take(60), (of("software") as? CharSequence)?.toString()?.take(60), (of("battery") as? Number)?.toInt()?.takeIf { it in 0..100 }))
        }
        w.fn("battery", 1) { a -> act(DeviceAction.Battery(number(a, 0).toInt().coerceIn(0, 100))) }
        w.fn("news", 0) { act(DeviceAction.News) }
        w.fn("progress", 1) { a -> act(DeviceAction.Progress(number(a, 0).coerceIn(0.0, 1.0))) }
        w.fn("synced", 0) { act(DeviceAction.Synced) }
        w.fn("syncFailed", 1) { a -> act(DeviceAction.SyncFailed(text(a, 0).take(300))) }
        w.fn("isCopied", 1) { a -> d.isCopied(key(a, 0)) }
        w.fn("copied", 1) { a -> act(DeviceAction.Copied(key(a, 0))) }
        w.fn("fit", 2) { a -> act(DeviceAction.Fit(file(a).toByteArray(), if (a.getOrNull(1) is CharSequence) key(a, 1) else null)); files -= text(a, 0) }
        fun <T> save(kind: String, of: KSerializer<T>, content: (T) -> WatchContent) = w.fn(kind, 1) { a ->
            val text = NativeJSON.stringify(Context.getCurrentContext(), scope, a.getOrNull(0), null, null) as? String ?: throw oops("$kind needs data")
            val json = Json.parseToJsonElement(text)
            val data = try { Json.decodeFromJsonElement(of, json) } catch (e: IllegalArgumentException) { throw oops("$kind: ${e.message.orEmpty().lineSequence().first()}") }
            act(DeviceAction.Save(kind, json, content(data)))
        }
        // The watch's own app and the phone's workouts (api 16).
        w.fn("app", 0) { code.app?.let { answer("name" to it.name.take(60), "version" to it.version, "size" to (files[APP_FILE]?.size() ?: 0)) } }
        w.fn("appProgress", 1) { a -> act(DeviceAction.App(part = number(a, 0).coerceIn(0.0, 1.0))) }
        w.fn("appInstalled", 1) { a -> act(DeviceAction.App(installed = number(a, 0).toInt())) }
        w.fn("appFailed", 1) { a -> act(DeviceAction.App(failed = text(a, 0).take(300))) }
        w.fn("act", 1) { a ->
            if (!code.workouts) throw oops("watch.act needs \"workouts\": true")
            act(DeviceAction.Act(text(a, 0).take(40)))
        }
        save("minutes", ListSerializer(WatchMinute.serializer())) { WatchContent(minutes = it) }
        save("sleep", ListSerializer(WatchSleep.serializer())) { WatchContent(sleep = it) }
        save("day", WatchDay.serializer()) { WatchContent(days = listOf(it)) }
        save("workout", WatchWorkout.serializer()) { WatchContent(workouts = listOf(it)) }
    }

    private fun key(a: Array<Any?>, i: Int) = text(a, i).also { if (it.isEmpty() || it.length > 100) throw oops("a name of something copied has 1 to 100 characters") }

    private fun inflate(data: ByteArray): ByteArray? {
        val inflater = Inflater()
        try {
            inflater.setInput(data)
            val out = ByteArrayOutputStream()
            val some = ByteArray(16_384)
            while (!inflater.finished()) {
                val n = inflater.inflate(some)
                if (n == 0 || out.size() + n > MAX_FILE_BYTES) return null
                out.write(some, 0, n)
            }
            return out.toByteArray()
        } catch (_: java.util.zip.DataFormatException) {
            return null
        } finally { inflater.end() }
    }

    /** Everything the script can call besides the language itself, as "object.function". Guarded by a test: what is added here reaches the script. */
    internal fun reach(): Set<String> = listOf("device", "bytes", "watch", "files", "settings").flatMap { name ->
        (ScriptableObject.getProperty(scope, name) as? ScriptableObject)?.allIds?.map { "$name.$it" } ?: emptyList()
    }.toSet()

    private fun group(cx: Context, name: String): ScriptableObject = (cx.newObject(scope) as NativeObject).also { scope.defineProperty(name, it, FIXED) }

    private fun ScriptableObject.fn(name: String, args: Int, body: (Array<Any?>) -> Any?) {
        val f = object : BaseFunction(this@DeviceSession.scope, getFunctionPrototype(this@DeviceSession.scope)) {
            override fun getFunctionName() = name
            override fun getArity() = args
            override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable?, a: Array<Any?>): Any? =
                body(a).let { if (it == Unit) Undefined.instance else it }
        }
        defineProperty(name, f, FIXED)
    }

    private fun act(a: DeviceAction) {
        if (dead) throw TooMuch(TOO_LONG)
        val most = if (device == null) MAX_ACTIONS else MAX_WATCH_ACTIONS
        if (out.size >= most) throw oops("more than $most actions at once")
        out += a
    }

    private fun aes(mode: Int, a: Array<Any?>) = crypto { Cipher.getInstance("AES/ECB/NoPadding").run { init(mode, SecretKeySpec(bytes(a.getOrNull(0)), "AES")); doFinal(bytes(a.getOrNull(1))) } }
    private fun crypto(body: () -> ByteArray): Any = try {
        array(Context.getCurrentContext(), body())
    } catch (e: java.security.GeneralSecurityException) {
        throw oops("AES needs a key of 16, 24 or 32 bytes and data in blocks of 16")
    } catch (e: IllegalArgumentException) {
        throw oops("the key is empty")
    }

    private fun oops(message: String) = Context.reportRuntimeError(message)
    private fun at(a: Array<Any?>, i: Int) = text(a, i).also { if (it !in code.channels) throw oops("there is no characteristic \"$it\"") }
    private fun text(a: Array<Any?>, i: Int): String = (a.getOrNull(i) as? CharSequence)?.toString() ?: throw oops("argument ${i + 1} must be a text")
    private fun number(a: Array<Any?>, i: Int): Double = (a.getOrNull(i) as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: throw oops("argument ${i + 1} must be a number")

    private fun bytes(v: Any?, max: Int = 65_536): ByteArray {
        val list = v as? List<*> ?: throw oops("bytes must be a list of numbers from 0 to 255")
        if (list.size > max) throw oops("more than $max bytes")
        return ByteArray(list.size) { i -> ((list[i] as? Number)?.toDouble()?.takeIf { it in 0.0..255.0 } ?: throw oops("byte ${i + 1} is not a number from 0 to 255")).toInt().toByte() }
    }

    private fun array(cx: Context, b: ByteArray): Any = cx.newArray(scope, Array<Any>(b.size) { b[it].toInt() and 0xFF })

    /** Too long or too much. An Error, so the script's own try/catch cannot swallow it. */
    private class TooMuch(message: String) : Error(message)

    private object Limits : ContextFactory() {
        class Limited(f: ContextFactory) : Context(f) {
            private var steps = 0L
            private var started = 0L
            fun restart() { steps = 0; started = System.nanoTime() }
            fun spend(n: Int) {
                steps += n
                if (steps > MAX_STEPS || System.nanoTime() - started > MAX_NANOS) throw TooMuch(TOO_LONG)
            }
        }

        override fun makeContext(): Context = Limited(this).apply {
            // Interpreted, as Android cannot load the classes the compiler would make.
            optimizationLevel = -1
            languageVersion = Context.VERSION_ES6
            instructionObserverThreshold = 5_000
            maximumInterpreterStackDepth = 500
            // No Java class is ever visible to a script.
            setClassShutter { false }
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) = (cx as Limited).spend(instructionCount)
    }

    companion object {
        const val MAX_ACTIONS = 50
        /** A message to a watch can take many packets. */
        const val MAX_WATCH_ACTIONS = 200
        const val MAX_PACKET = 512
        const val MIN_TIMER_MS = 100
        private const val MAX_STEPS = 3_000_000L
        private const val MAX_NANOS = 2_000_000_000L
        /** Longer than [MAX_NANOS], so that the clearer limits speak first. */
        private const val GIVE_UP_MS = 3_000L
        /** Entries of a list or characters of a text that one call may go through. A packet has 512 bytes at most. */
        private const val MAX_LENGTH = 100_000
        private const val MAX_FILES = 4
        private const val MAX_ROWS = 20_000
        private const val MAX_FILE_BYTES = 16 * 1024 * 1024
        private const val TOO_LONG = "the script takes too long"
        /** Values and actions of a workout that a watch is told at most. */
        const val MAX_SHOWN = 12
        /** The name under which the code reads the watch's own app. */
        const val APP_FILE = "app"

        /**
         * Scripts already turned into the interpreter's own code, by their text. Every connection starts a new session, and
         * checking a plugin starts many: compiling a long script each time would take most of the time.
         */
        private val scripts = object : LinkedHashMap<String, org.mozilla.javascript.Script>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, org.mozilla.javascript.Script>) = size > 8
        }

        private fun compiled(cx: Context, source: String): org.mozilla.javascript.Script =
            synchronized(scripts) { scripts[source] } ?: cx.compileString(source, "script", 1, null).also { synchronized(scripts) { scripts[source] = it } }

        /** Threads for the scripts, reused, and gone when none ran for a minute. One that never comes back holds up nobody else. */
        private val threads = Executors.newCachedThreadPool { r -> Thread(null, r, "plugin-code", 1L shl 20).apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }

        private const val FIXED = ScriptableObject.READONLY or ScriptableObject.PERMANENT

        /** Live values code can give to workouts, and the limits outside which one is dropped. */
        val sensorLimits: Map<Metric, ClosedFloatingPointRange<Double>> = Measurements.live.associateWith { Measurements[it].limits!! }

        /** Functions the script can define, and what they are for. */
        val events = listOf("onPair", "onConnect", "onNotify", "onRead", "onTimer", "onAnswer", "onBonded", "onWanted", "onSync", "onSettings", "onNotification", "onNotificationGone", "onWorkout", "onInstallApp")
    }
}
