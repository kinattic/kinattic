package app.fittrack.pluginkit

import app.fittrack.plugin.WorkoutControl
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.random.Random

/** Runs the conversations a plugin's author wrote down, and throws rubbish at the code to see if it copes. */
internal object CodeTests {
    /** 1 January 2026, 00:00 UTC: what device.now() says in tests. */
    private const val NOW = 1_767_225_600_000L

    private val eventNames = setOf("pair", "connect", "notify", "read", "timer", "answer", "bonded", "wanted", "sync", "settings", "notification", "notificationGone", "workout", "installApp")
    private val actionNames = setOf("subscribe", "write", "read", "timer", "reading", "sensor", "press", "button", "bond", "ask", "paired", "fail", "reconnect", "ready", "battery", "news", "progress", "synced", "syncFailed", "copied", "fit", "minutes", "sleep", "day", "workout", "act", "app")

    /** For a watch the time moves on by what a timer was set to when it rings. Any other plugin's stands still. */
    private class Clock(private val moves: Boolean) {
        var ms = NOW
            private set
        private var timer = 0
        fun ring() { if (moves) ms += timer; timer = 0 }
        fun heed(actions: List<DeviceAction>) { actions.filterIsInstance<DeviceAction.Timer>().lastOrNull()?.let { timer = it.ms } }
    }

    private fun session(p: DevicePlugin, settings: Map<String, String>, memory: Map<String, String>, missing: List<String> = emptyList(), clock: Clock) =
        DeviceSession(p.spec.code!!, p.spec.ui.numbers(settings), HashMap(memory), { it !in missing }, now = { clock.ms }, random = { n -> ByteArray(n) { (it + 1).toByte() } }, device = if (p.isWatch) TestDevice() else null)

    /** The device, phone and person of every test. */
    class TestDevice : ConnectedDevice {
        override val address = "AA:BB:CC:DD:EE:FF"
        override val packetSize = 100
        override val phoneMaker = "Maker"
        override val phoneModel = "Model"
        override val zone: ZoneId = ZoneOffset.UTC
        override val person = ConnectedDevice.Person(175, 70, 1986, true)
        override fun isCopied(key: String) = false
    }

    /** Null when the conversation goes as written, else what went wrong. */
    fun problem(p: DevicePlugin, test: CodeTest): String? {
        val clock = Clock(p.isWatch)
        val s = session(p, test.settings, test.remembered, test.missing, clock)
        val waiting = ArrayDeque<DeviceAction>()
        test.buttons.forEach { (k, v) ->
            if (p.buttons.none { it.key == k }) return "\"buttons\": \"$k\" is not one of its buttons"
            if (v.isNotEmpty() && WorkoutControl.entries.none { it.name == v }) return "\"buttons\": \"$v\" must be ${WorkoutControl.entries.joinToString { it.name }} or \"\""
        }
        test.steps.forEachIndexed { i, step ->
            val at = "step ${i + 1}"
            if ((step.on == null) == (step.expect == null)) return "$at: give either \"on\" or \"expect\""
            if (step.on != null) {
                if (step.on !in eventNames) return "$at: \"on\" must be ${eventNames.joinToString()}"
                if (waiting.isNotEmpty()) return "$at: before this, the code also did: ${waiting.joinToString { say(it) }}"
                val bytes = step.hex?.let(DevicePlugin::bytes) ?: ByteArray(0)
                if (step.on in setOf("notify", "read") && step.at !in p.spec.code!!.channels) return "$at: \"at\" must name a characteristic"
                if (step.on == "wanted" && wanted(step).any { it !in p.gives.map { g -> g.name } + p.controls.map { c -> c.name } }) return "$at: \"text\" can only have what is in \"gives\" or \"controls\", or nothing"
                // A button sends what the person chose for it, as in the app, or nothing.
                waiting += happen(s, step, bytes, clock).mapNotNull { a -> if (a is DeviceAction.Button && p.spec.api < PluginSections.API_EVENTS) p.command(a.key, test.buttons)?.let(DeviceAction::Press) else a }
            } else {
                if (step.expect !in actionNames) return "$at: \"expect\" must be ${actionNames.joinToString()}"
                val got = waiting.removeFirstOrNull() ?: return "$at: expected ${step.expect}, but the code did nothing more"
                if (!matches(step, got)) return "$at: expected ${say(step)}, got ${say(got)}"
            }
        }
        return if (waiting.isEmpty()) null else "after the last step the code also did: ${waiting.joinToString { say(it) }}"
    }

    private fun happen(s: DeviceSession, step: CodeStep, bytes: ByteArray, clock: Clock): List<DeviceAction> = when (step.on) {
        "pair" -> s.onPair()
        "connect" -> s.onConnect()
        "notify" -> s.onNotify(step.at!!, bytes)
        "read" -> s.onRead(step.at!!, bytes)
        "timer" -> { clock.ring(); s.onTimer() }
        "answer" -> s.onAnswer(step.text.orEmpty())
        "settings" -> s.onSettings(emptyMap())
        "sync" -> s.onSync(step.value?.toLong() ?: 0)
        "notification" -> s.onNotification(notification(step))
        "notificationGone" -> s.onNotificationGone(step.value?.toInt() ?: 1)
        "workout" -> s.onWorkout(shown(step))
        "installApp" -> s.onInstallApp()
        "wanted" -> wanted(step).let { w -> s.onWanted(DeviceSession.sensorLimits.keys.filter { it.name in w }.toSet(), WorkoutControl.entries.filter { it.name in w }.toSet()) }
        else -> s.onBonded()
    }.also(clock::heed)

    /** A notification of the phone, from "data": { "id", "app", "appName", "title", "text", "kind", "time" }, each of which can be left out. */
    private fun notification(step: CodeStep): PhoneNotification {
        val o = step.data as? JsonObject ?: JsonObject(emptyMap())
        fun text(k: String, or: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: or
        fun number(k: String) = (o[k] as? JsonPrimitive)?.doubleOrNull
        return PhoneNotification(
            number("id")?.toInt() ?: 1, text("app", "com.example.chat"), text("appName", "Chat"), text("title", ""), text("text", ""),
            text("kind", "message"), number("time")?.toLong() ?: (NOW / 1000),
        )
    }

    /**
     * What a workout shows, from "data": { "sport", "title", "paused", "seconds", "values": [{ "label", "value", "unit",
     * "target" }], "step": { "label", "secondsLeft", "part", "next" }, "actions": [{ "id", "label" }] }; no "data" when none runs.
     */
    private fun shown(step: CodeStep): WorkoutShown? {
        val o = step.data as? JsonObject ?: return null
        fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun JsonObject.number(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
        fun list(k: String) = (o[k] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        return WorkoutShown(
            o.text("sport") ?: "sport", o.text("title") ?: "", (o["paused"] as? JsonPrimitive)?.content == "true", o.number("seconds")?.toLong() ?: 0,
            list("values").map { WorkoutShown.Value(it.text("label").orEmpty(), it.text("value").orEmpty(), it.text("unit").orEmpty(), it.text("target")) },
            (o["step"] as? JsonObject)?.let { WorkoutShown.Step(it.text("label").orEmpty(), it.number("secondsLeft")?.toLong(), it.number("part"), it.text("next")) },
            list("actions").map { it.text("id").orEmpty() to it.text("label").orEmpty() },
        )
    }

    /** "HEART_RATE, STEPS", or nothing when the workout is over. */
    private fun wanted(step: CodeStep) = step.text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun matches(want: CodeStep, got: DeviceAction): Boolean = when (got) {
        is DeviceAction.Subscribe -> want.expect == "subscribe" && want.at == got.at
        is DeviceAction.Write -> want.expect == "write" && want.at == got.at && want.hex != null && DevicePlugin.bytes(want.hex).contentEquals(got.bytes)
        is DeviceAction.Read -> want.expect == "read" && want.at == got.at
        is DeviceAction.Timer -> want.expect == "timer" && (want.ms == null || want.ms == got.ms)
        is DeviceAction.Reading -> want.expect == "reading" && want.value != null && abs(want.value - got.value) <= 0.001
        is DeviceAction.Sensor -> want.expect == "sensor" && want.metric == got.metric.name && want.value != null && abs(want.value - got.value) <= 0.001
        is DeviceAction.Press -> want.expect == "press" && want.text == got.control.name
        is DeviceAction.Button -> want.expect == "button" && want.text == got.key && (want.value == null || want.value == when (got.down) { true -> 1.0; false -> 0.0; null -> null })
        DeviceAction.Bond -> want.expect == "bond"
        is DeviceAction.Ask -> want.expect == "ask"
        DeviceAction.Paired -> want.expect == "paired"
        is DeviceAction.Fail -> want.expect == "fail"
        is DeviceAction.Reconnect -> want.expect == "reconnect"
        is DeviceAction.Ready -> want.expect == "ready" && (want.text == null || want.text == got.model)
        is DeviceAction.Battery -> want.expect == "battery" && want.value == got.percent.toDouble()
        DeviceAction.News -> want.expect == "news"
        is DeviceAction.Progress -> want.expect == "progress"
        DeviceAction.Synced -> want.expect == "synced"
        is DeviceAction.SyncFailed -> want.expect == "syncFailed"
        is DeviceAction.Copied -> want.expect == "copied" && want.text == got.key
        is DeviceAction.Act -> want.expect == "act" && want.text == got.id
        // "value" is the part sent or the version installed; "text" the reason it failed.
        is DeviceAction.App -> want.expect == "app" && (want.value == null || want.value == (got.part ?: got.installed?.toDouble())) && (want.text == null || want.text == got.failed)
        is DeviceAction.Fit -> want.expect == "fit" && want.hex != null && DevicePlugin.bytes(want.hex).contentEquals(got.file) && want.text == got.key
        // Compared as data, so that it does not matter how a number or the order of names is written.
        is DeviceAction.Save -> want.expect == got.kind && want.data != null && plain(want.data) == plain(got.json)
    }

    private fun plain(e: JsonElement): Any? = when (e) {
        is JsonObject -> e.mapValues { plain(it.value) }
        is JsonArray -> e.map(::plain)
        is JsonPrimitive -> if (e.isString) e.content else e.doubleOrNull ?: e.content
    }

    private fun say(s: CodeStep) = listOfNotNull(s.expect, s.at, s.metric, s.text, s.hex, s.value?.toString(), s.ms?.let { "$it ms" }, s.data?.toString()?.take(200)).joinToString(" ")
    private fun say(a: DeviceAction): String = when (a) {
        is DeviceAction.Subscribe -> "subscribe ${a.at}"
        is DeviceAction.Write -> "write ${a.at} ${a.bytes.joinToString(" ") { "%02X".format(it) }}"
        is DeviceAction.Read -> "read ${a.at}"
        is DeviceAction.Timer -> "timer ${a.ms} ms"
        is DeviceAction.Reading -> "reading ${a.value}"
        is DeviceAction.Sensor -> "sensor ${a.metric.name} ${a.value}"
        is DeviceAction.Press -> "press ${a.control.name}"
        is DeviceAction.Button -> "button ${a.key}" + when (a.down) { true -> " down"; false -> " up"; null -> "" }
        DeviceAction.Bond -> "bond"
        is DeviceAction.Ask -> "ask \"${a.question}\""
        DeviceAction.Paired -> "paired"
        is DeviceAction.Fail -> "fail \"${a.reason}\""
        is DeviceAction.Reconnect -> "reconnect \"${a.reason}\""
        is DeviceAction.Ready -> "ready ${a.model}"
        is DeviceAction.Battery -> "battery ${a.percent}"
        DeviceAction.News -> "news"
        is DeviceAction.Progress -> "progress ${a.part}"
        DeviceAction.Synced -> "synced"
        is DeviceAction.SyncFailed -> "syncFailed \"${a.reason}\""
        is DeviceAction.Copied -> "copied ${a.key}"
        is DeviceAction.Act -> "act ${a.id}"
        is DeviceAction.App -> "app " + (a.part?.let { "sent $it" } ?: a.installed?.let { "installed $it" } ?: "failed \"${a.failed}\"")
        is DeviceAction.Fit -> "fit ${a.key} ${a.file.joinToString(" ") { "%02X".format(it) }}"
        is DeviceAction.Save -> "${a.kind} ${a.json.toString().take(200)}"
    }

    /** Plays each test's events with damaged packets, and random ones after a connection. Same rubbish every time. */
    fun rubbish(p: DevicePlugin): String? {
        val random = Random(1)
        val names = p.spec.code!!.channels.toList()
        fun attempt(what: String, body: () -> Unit): String? = try { body(); null } catch (e: CodeException) { "$what: ${e.message}" }
        for (test in p.spec.code!!.tests) for (round in 0 until 20) {
            val clock = Clock(p.isWatch)
            val s = session(p, test.settings, test.remembered, test.missing, clock)
            for (step in test.steps) {
                val what = step.on ?: continue
                val sent = step.hex?.let(DevicePlugin::bytes)
                if (sent == null || (what != "notify" && what != "read")) {
                    attempt("$what after damaged packets") { happen(s, step, ByteArray(0), clock) }?.let { return it }
                    continue
                }
                val cut = when (round) { 0 -> ByteArray(0); 1 -> sent.copyOf(1.coerceAtMost(sent.size)); else -> sent.copyOf(random.nextInt(sent.size + 1)).also { b -> if (b.isNotEmpty()) b[random.nextInt(b.size)] = random.nextInt().toByte() } }
                val hex = cut.joinToString(" ") { "%02X".format(it) }
                attempt("a damaged packet ($hex)") { happen(s, step, cut, clock) }?.let { return it }
            }
        }
        val s = session(p, emptyMap(), emptyMap(), clock = Clock(false))
        attempt("onConnect without an earlier pairing") { s.onConnect() }?.let { return it }
        repeat(200) {
            val b = random.nextBytes(random.nextInt(0, 24))
            attempt("a random packet (${b.joinToString(" ") { "%02X".format(it) }})") { s.onNotify(names.random(random), b) }?.let { return it }
        }
        attempt("onWanted before the device said anything") { s.onWanted(p.gives, p.controls); s.onWanted(emptySet()) }?.let { return it }
        if (p.isWatch) attempt("onSync before the watch said anything") { s.onSync(0); s.onTimer() }?.let { return it }
        if (p.notifications) attempt("a notification before the watch said anything") {
            PhoneNotification.KINDS.forEachIndexed { i, k -> s.onNotification(PhoneNotification(i + 1, "", "", "\u0000\uD83D\uDE00", "x".repeat(PhoneNotification.MAX_TEXT + 5), k, 0)) }
            s.onNotificationGone(1); s.onNotificationGone(-5)
        }?.let { return it }
        if (p.workouts) attempt("a workout before the watch said anything") {
            s.onWorkout(WorkoutShown("x", "\u0000".repeat(100), false, -5, List(20) { WorkoutShown.Value("", "", "", null) }, WorkoutShown.Step("", -1, 7.0, null), List(20) { "a" to "" }))
            s.onWorkout(null)
        }?.let { return it }
        if (p.spec.code!!.app != null) attempt("installing the app before the watch said anything") { s.onInstallApp() }?.let { return it }
        return attempt("a wrong answer from the person") { s.onAnswer(""); s.onAnswer("not a number") }
    }
}
