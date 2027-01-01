package app.fittrack.pluginkit

import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SharedMeasurements
import app.fittrack.plugin.tr
import kotlin.math.abs
import kotlin.random.Random

/** One rule and what broke it. [title] is for everyone, [problems] are details for the plugin's author. */
data class Check(val id: String, val title: String, val problems: List<String>) {
    val passed: Boolean get() = problems.isEmpty()
}

data class ConformanceReport(val checks: List<Check>, /** Worth fixing, but no reason to refuse the plugin. */ val advice: List<String>) {
    val passed: Boolean get() = checks.all { it.passed }
    val failed: List<Check> get() = checks.filter { !it.passed }
}

/** How far a check is: [done] of [of] rules, and what [title] is looked at now. */
data class CheckProgress(val title: String, val done: Int, val of: Int)

/**
 * The rules every plugin has to keep, checked by trying the plugin out. The same checks run in
 * three places: in the app before a plugin is installed, from the command line
 * (`./gradlew :plugin-kit:checkPlugin -Pplugin=<file>`), and in CI for plugins/examples.
 * docs/plugin-api.md lists them.
 */
object PluginConformance {
    private const val MAX_TEXT = 60
    private const val MAX_MIXES = 600
    private const val MORE_MIXES = 6
    private const val MAX_SCRIPT = 40_000
    private const val MAX_WATCH_SCRIPT = 100_000
    private const val TOLERANCE_KCAL = 1.0
    private val keyPattern = Regex("[a-zA-Z][a-zA-Z0-9_]{0,39}")

    /** Collects the problems of one rule; anything thrown is a problem too, never a crash. */
    private class Rules(private val onProgress: (CheckProgress) -> Unit) {
        val checks = ArrayList<Check>()
        /** How many there will be when none fails; known once the file is read. */
        var expected = 3
        fun rule(id: String, title: String, body: MutableList<String>.() -> Unit): Boolean {
            onProgress(CheckProgress(title, checks.size, maxOf(expected, checks.size + 1)))
            val problems = ArrayList<String>()
            try { problems.body() } catch (e: Exception) { problems += explain(e) }
            checks += Check(id, title, problems.distinct().take(5))
            return problems.isEmpty()
        }
    }

    private fun explain(e: Exception): String =
        e.message.orEmpty().lineSequence().first().removePrefix("Unexpected JSON token at offset -1: ").ifBlank { e.javaClass.simpleName }

    /**
     * Refuses a plugin or language pack that breaks a rule. Other files pass. A plugin that comes back
     * from a backup was [installedBefore], maybe when plugins only named a color: that one may stay.
     */
    fun require(pack: ContentPack, installedBefore: Boolean = false) {
        LanguageConformance.require(pack)
        if (!pack.isPlugin || pack === passed) return
        val failed = broken(pack, installedBefore)
        if (failed.isNotEmpty()) throw ContentException(tr("This plugin did not pass the checks, so it was not installed.") + "\n" + failed.joinToString("\n") { "• ${it.title}" })
    }

    /** The rules a plugin breaks, see [require]; none when it works with this version. May take some seconds. */
    fun broken(pack: ContentPack, installedBefore: Boolean = false, onProgress: (CheckProgress) -> Unit = {}): List<Check> =
        check(pack, onProgress).failed.filter { !(installedBefore && it.id == COLOR_SCHEME && namesColor(pack)) }

    /** The last file that kept every rule, so that installing it right after the preview does not try it out again. */
    @Volatile private var passed: ContentPack? = null

    private const val COLOR_SCHEME = "color-scheme"

    private fun namesColor(pack: ContentPack): Boolean {
        val ui = InstalledPlugins.sports.read(pack).firstOrNull()?.spec?.ui ?: InstalledPlugins.devices.read(pack).firstOrNull()?.spec?.ui
        return ui != null && ui.colors == null && ui.color in UiSpec.names
    }

    /** May take some seconds: not for the main thread. */
    fun check(pack: ContentPack, onProgress: (CheckProgress) -> Unit = {}): ConformanceReport {
        val r = Rules(onProgress)
        var sport: SportPlugin? = null
        var device: DevicePlugin? = null

        r.rule("one-plugin", tr("The file holds exactly one plugin")) {
            if (pack.content.keys.any { it !in PluginSections.all }) add("a plugin file cannot also hold ${pack.content.keys.filter { it !in PluginSections.all }.joinToString()}")
            val n = PluginSections.all.sumOf { pack.content[it].orEmpty().size }
            if (n != 1) add("found $n plugins; put one sport in \"sports\" or one device in \"devices\"")
        }
        r.rule("identity", tr("It has its own id and says who made it")) {
            if (ContentLibrary.catalog.packs.any { it.id == pack.id }) add("the id \"${pack.id}\" belongs to a pack inside the app")
            if (pack.author.isBlank()) add("\"author\" is missing")
            if (pack.description.isBlank()) add("\"description\" is missing")
        }
        r.rule("readable", tr("Everything in it can be read")) {
            pack.content[PluginSections.SPORTS]?.firstOrNull()?.let { sport = InstalledPlugins.sport(pack, it) }
            pack.content[PluginSections.DEVICES]?.firstOrNull()?.let { device = InstalledPlugins.device(pack, it) }
        }
        r.expected += (sport?.let(::ruleCount) ?: 0) + (device?.let(::ruleCount) ?: 0)
        (sport?.spec?.let { it.api to it.guide } ?: device?.spec?.let { it.api to it.guide })?.let { (api, guide) ->
            if (hasGuideRule(api, guide)) r.rule("guide", tr("It brings its own user guide")) { addAll(PluginGuide.problems(guide)) }
        }
        sport?.let { sportRules(r, it) }
        device?.let { deviceRules(r, it) }
        return ConformanceReport(r.checks, advice(pack, sport, device)).also { if (it.passed) passed = pack }
    }

    /** Rules about the icon, colors, settings, screens and AI information. */
    private const val SCREEN_RULES = 5

    /** Plugins from before guides may go without. */
    private fun hasGuideRule(api: Int, guide: Map<String, List<String>>?) = guide != null || api >= PluginSections.API_GUIDE

    private fun ruleCount(p: SportPlugin) = SCREEN_RULES + 5 + (if (hasGuideRule(p.spec.api, p.spec.guide)) 1 else 0) + (if (p.spec.plan != null) 1 else 0) + if (p.spec.live != null) 3 else 0

    private fun ruleCount(p: DevicePlugin) = SCREEN_RULES + 3 + (if (hasGuideRule(p.spec.api, p.spec.guide)) 1 else 0) - (if (p.spec.marker == null) 2 else 0) + (if (p.spec.code != null) 2 else 0) + (if (p.spec.bluetooth != null) 1 else 0) + if (p.spec.effect != null) 3 else 0

    private fun MutableList<String>.text(name: String, value: String, max: Int = MAX_TEXT) {
        if (value.isBlank()) add("$name is empty")
        if (value.length > max) add("$name is longer than $max characters")
    }

    private fun MutableList<String>.names(formula: Formula, known: Set<String>, where: String) {
        (formula.names - known).forEach { add("$where uses \"$it\", which does not exist; it can use ${known.sorted().joinToString()}") }
    }

    // Sports

    private fun sportRules(r: Rules, p: SportPlugin) {
        val s = p.spec
        val described = r.rule("sport-description", tr("The sport and its questions are described")) {
            text("name", s.name)
            inputs("input", s.inputs, SportPlugin.variables)
        }
        s.plan?.let { plan ->
            r.rule("plan", tr("The AI assistant can plan it")) {
                if (plan.about.trim().length < 20) add("about must explain the sport to the AI in at least 20 characters")
                text("about", plan.about, 300)
                if (plan.about.any { it.isISOControl() }) add("about must be a single line")
                if (plan.minutes !in 5..600) add("minutes must be 5 to 600")
            }
        }
        val settings = screens(r, s.api, p.pack, s.ui, s.prompt, ScreenValues.sport, taken = SportPlugin.variables + s.inputs.map { it.key })
        val named = r.rule("formula-values", tr("Its formulas only use values the app provides")) {
            names(p.formula, SportPlugin.variables + s.inputs.map { it.key } + s.ui.settings.map { it.key }, "activeKcal")
        }
        s.live?.let { liveRules(r, p, it) }
        if (!described || !named || !settings) return

        // Settings change the result just like the questions do, so they are tried together.
        val answers = answers(s.inputs + s.ui.settings)
        val hearts = listOf(null to null, 150.0 to 1.0)
        // Standing around and a fast walk; only tried when the distance matters.
        val speeds = if ("distanceKm" in p.formula.names) listOf(0.0, 7.0) else listOf(0.0)
        r.rule("energy-range", tr("Calories are always possible for a person")) {
            for (kg in listOf(35.0, 70.0, 180.0)) for (min in listOf(1, 15, 60, 240, 1440)) for (e in Effort.entries) for (a in answers) for ((bpm, on) in hearts) for (kmh in speeds) {
                val session = SportSession(min, kg, e, a, bpm, on?.let { 0.12 * kg * min }, a, distanceKm = kmh * min / 60)
                val v = p.raw(session)
                val at = "$min min, $kg kg, ${e.name}${if (a.isEmpty()) "" else ", $a"}${if (bpm != null) ", with heart rate" else ""}${if (kmh > 0) ", at $kmh km/h" else ""}"
                when {
                    v == null -> add("no number for $at")
                    v < 0 -> add("${v.toInt()} kcal for $at: use max(0, ...)")
                    v > SportPlugin.maxKcal(kg, min.toDouble()) + 1e-6 -> add("${v.toInt()} kcal for $at is over ${SportPlugin.maxKcal(kg, min.toDouble()).toInt()} kcal (25 MET)")
                }
                if (size >= 5) return@rule
            }
        }
        r.rule("energy-grows", tr("Playing longer or harder never burns less")) {
            if ((p.raw(SportSession(60, 70.0, settings = emptyMap(), distanceKm = speeds.last())) ?: 0.0) <= 0.0) add("an hour at the default answers must burn something")
            for (a in answers) {
                val byTime = listOf(10, 30, 60, 90, 120, 240).map { p.raw(SportSession(it, 70.0, inputs = a, settings = a)) ?: 0.0 }
                if (byTime.zipWithNext().any { (x, y) -> y < x - 1e-6 }) add("more minutes give fewer kcal with $a")
                val byEffort = Effort.entries.map { p.raw(SportSession(60, 70.0, it, a, settings = a)) ?: 0.0 }
                if (byEffort.zipWithNext().any { (x, y) -> y < x - 1e-6 }) add("more effort gives fewer kcal with $a")
                if (size >= 5) return@rule
            }
        }
        r.rule("sport-tests", tr("It gives the results its author promises")) {
            if (s.tests.isEmpty()) add("at least one test is needed")
            s.tests.forEachIndexed { n, t ->
                val effort = Effort.entries.firstOrNull { it.name == t.effort }
                val unknown = t.inputs.keys - s.inputs.map { it.key }.toSet() + (t.settings.keys - s.ui.settings.map { it.key }.toSet())
                when {
                    effort == null -> add("test ${n + 1}: effort must be ${Effort.entries.joinToString { it.name }}")
                    unknown.isNotEmpty() -> add("test ${n + 1}: there is no input or setting ${unknown.joinToString()}")
                    t.minutes !in 1..1440 || t.weightKg !in 20.0..400.0 -> add("test ${n + 1}: 1 to 1440 minutes and 20 to 400 kg")
                    else -> compare(n, t.expectKcal, p.raw(SportSession(t.minutes, t.weightKg, effort, t.inputs, t.heartRateAvg, t.heartRateKcal, t.settings, distanceKm = t.distanceKm)), "kcal", TOLERANCE_KCAL)
                }
            }
        }
    }

    private fun liveRules(r: Rules, p: SportPlugin, l: LiveSpec) {
        val s = p.spec
        val own = defaults(s.inputs) + s.ui.numbers(emptyMap())
        val given = LiveSpec.always + l.dataNames + own.keys
        val everySecond = given + l.values.map { it.key }
        val inResults = if (s.api >= PluginSections.API_EFFORTS) everySecond + LiveSport.RATE else everySecond
        val fine = r.rule("live", tr("It says which data it accepts and what it works out")) {
            if (l.accepts.distinct().size != l.accepts.size) add("\"accepts\" names something twice")
            l.accepts.filter { '.' in it && !SharedMeasurements.isId(it) }.forEach { add("\"$it\" is not an id such as body.temperature") }
            if (l.markers.distinct().size != l.markers.size) add("\"accepts\" names a measurement twice")
            l.markers.forEach {
                if (!keyPattern.matches(it) || it.uppercase() == it) add("\"accepts\" can have ${LiveSpec.inputs.keys.joinToString()} or the marker key of a device plugin, not \"$it\"")
                else if (it in LiveSpec.always + LiveSpec.soFar + LiveSpec.inputs.values.flatten() + own.keys + Formula.functions) add("the marker \"$it\" has a name that is taken")
            }
            if (LiveSpec.ACCELERATION in l.accepts && LiveSpec.GPS !in l.accepts && "SPEED" !in l.accepts) add("ACCELERATION is worked out from the speed, so it has to accept GPS or SPEED")
            l.phone?.let { phone ->
                listOf(Triple("gps", phone.gps, LiveSpec.GPS), Triple("steps", phone.steps, LiveSpec.STEPS)).forEach { (name, formula, kind) ->
                    if (formula == null) return@forEach
                    names(Formula.parse(formula), own.keys, "phone.$name")
                    if (kind !in l.accepts) add("phone.$name needs $kind in \"accepts\"")
                }
            }
            if (l.values.size > LiveSpec.MAX_VALUES) add("at most ${LiveSpec.MAX_VALUES} values")
            l.values.forEachIndexed { i, v ->
                val before = given + l.values.take(i).map { it.key }
                if (!keyPattern.matches(v.key) || v.key in before + LiveSpec.soFar + LiveSport.RATE + LiveSpec.inputs.values.flatten() + Formula.functions) add("value \"${v.key}\" has a name that cannot be used or is taken")
                names(Formula.parse(v.value), before, v.key)
            }
            l.speedKmh?.let {
                names(Formula.parse(it), everySecond, "speedKmh")
                if ("speedKmh" !in l.dataNames) add("speedKmh needs GPS or SPEED in \"accepts\"")
            }
            l.kcalPerMinute?.let { names(Formula.parse(it), everySecond, "kcalPerMinute") }
            if (l.results.size > LiveSpec.MAX_RESULTS) add("at most ${LiveSpec.MAX_RESULTS} results")
            l.results.groupBy { it.key }.filterValues { it.size > 1 }.keys.forEach { add("result $it appears twice") }
            l.results.forEach { x ->
                if (!keyPattern.matches(x.key) || x.key in inResults + LiveSpec.soFar + Formula.functions) add("result key \"${x.key}\" cannot be used")
                if (x.total !in LiveSpec.totals) add("${x.key}: total must be ${LiveSpec.totals.joinToString()}")
                if (x.minSeconds !in 1..60) add("${x.key}: minSeconds must be 1 to 60")
                if (x.group.length > 30) add("${x.key}: the group is longer than 30 characters")
                names(Formula.parse(x.value), inResults, x.key)
                x.on?.let { names(Formula.parse(it), inResults, "on of ${x.key}") }
            }
            stats("result", l.results.map { StatSpec(it.label, it.key, it.unit, it.decimals) }, 0..LiveSpec.MAX_RESULTS, l.results.map { it.key }.toSet(), l.results.associate { it.key to 1.0 })
            val shown = everySecond + LiveSpec.soFar + l.results.map { it.key }
            stats("live", l.stats, 0..4, shown, shown.associateWith { 1.0 } + own)
            if ("distanceKm" in p.formula.names && "distanceKm" !in l.dataNames) add("the calories use distanceKm, so it has to accept GPS or SPEED")
            if (l.tests.isEmpty() && (l.kcalPerMinute != null || l.results.isNotEmpty())) add("at least one test is needed")
        }
        if (!fine) return
        r.rule("live-range", tr("What it works out is always possible")) {
            // No data, everyday data and the extremes sensors can report, in every mix.
            val levels = l.accepts.associateWith {
                when (it) { LiveSpec.HEART_RATE -> listOf(0.0, 60.0, 150.0, 240.0); "POWER" -> listOf(0.0, 200.0, 2500.0); "CADENCE" -> listOf(0.0, 90.0); LiveSpec.ACCELERATION -> listOf(0.0, -8.0, 8.0); LiveSpec.STEPS -> listOf(0.0, 180.0); in LiveSpec.inputs -> listOf(0.0, 10.0, 90.0); else -> listOf(0.0, 1.0, 100.0) }
            }.entries.take(5)
            val mixes = levels.fold(listOf(emptyMap<String, Double>())) { all, (k, v) -> all.flatMap { m -> v.map { m + (k to it) } } }
            // GPS at 0 km/h is a person standing, so nothing at all is one more case.
            val data = mixes + emptyMap()
            val answers = answers(s.inputs + s.ui.settings, limit = 30)
            // Everything with everything when that is little. Otherwise all data with the default answers, and
            // every answer with nothing, everything at its highest and a few more, a fixed random pick.
            val random = Random(1)
            val some = listOf(emptyMap(), mixes.last())
            val tries = if (data.size * answers.size <= MAX_MIXES) answers.flatMap { a -> data.map { a to it } }
                else data.map { emptyMap<String, String>() to it } + answers.flatMap { a -> (some + List(MORE_MIXES) { data.random(random) }).distinct().map { a to it } }
            for (kg in listOf(35.0, 180.0)) for (e in Effort.entries) for ((a, d) in tries) {
                val out = stretch(p, kg, e, a, a, listOf(PatternSpec(2, d)), seconds = 2)
                val at = "$kg kg, ${e.name}, ${d.filterValues { it > 0 }.ifEmpty { "no data" }}${if (a.isEmpty()) "" else ", $a"}"
                out.missing.forEach { add("$it: no number for $at") }
                if (out.perMinute != null && out.perMinute < 0) add("kcalPerMinute is ${out.perMinute} for $at: use max(0, ...)")
                if (size >= 5) return@rule
            }
        }
        r.rule("live-tests", tr("It works out what its author promises")) {
            l.tests.forEachIndexed { n, t ->
                val effort = Effort.entries.firstOrNull { it.name == t.effort }
                val unknown = (t.data.keys + t.pattern.flatMap { it.data.keys } - l.accepts.toSet()) + (t.expect.keys - l.results.map { it.key }.toSet()) + (t.inputs.keys - s.inputs.map { it.key }.toSet()) + (t.settings.keys - s.ui.settings.map { it.key }.toSet())
                when {
                    effort == null -> add("test ${n + 1}: effort must be ${Effort.entries.joinToString { it.name }}")
                    unknown.isNotEmpty() -> add("test ${n + 1}: there is no ${unknown.joinToString()}")
                    t.minutes !in 1..240 || t.weightKg !in 20.0..400.0 -> add("test ${n + 1}: 1 to 240 minutes and 20 to 400 kg")
                    t.data.isNotEmpty() && t.pattern.isNotEmpty() -> add("test ${n + 1}: give either data or pattern")
                    t.pattern.any { it.seconds !in 1..3600 } -> add("test ${n + 1}: each part of the pattern takes 1 to 3600 seconds")
                    else -> {
                        val out = stretch(p, t.weightKg, effort, t.inputs, t.settings, t.pattern.ifEmpty { listOf(PatternSpec(3600, t.data)) }, t.minutes * 60)
                        compare(n, t.expectKcal, out.kcal, "kcal", maxOf(TOLERANCE_KCAL, t.expectKcal * 0.005))
                        t.expect.forEach { (k, v) -> compare(n, v, out.results[k], k, maxOf(0.05, abs(v) * 0.005)) }
                    }
                }
            }
        }
    }

    private class Stretch(val kcal: Double, val results: Map<String, Double>, val perMinute: Double?, val missing: List<String>)

    /** Some seconds with the data of [pattern], over and over, for the person the tests are written for: a man of 40, 1.75 m tall. */
    private fun stretch(p: SportPlugin, kg: Double, effort: Effort, inputs: Map<String, String>, settings: Map<String, String>, pattern: List<PatternSpec>, seconds: Int): Stretch {
        val body = HeartRateEnergy.Body(ProfileRecord.Sex.MALE, 40, kg, 175.0)
        val start = 1_000_000_000L
        val live = LiveSport(p, LiveState(p.id, start, effort, inputs), LiveBody(kg, body), settings)
        val perSecond = pattern.flatMap { p -> List(p.seconds) { p.data } }
        var lat = 0.0
        var steps = 0.0
        for (s in 0..seconds) {
            val now = start + s * 1000L
            // The first moment only starts the clock; each second after it belongs to one part.
            val data = perSecond[(s - 1).coerceAtLeast(0) % perSecond.size]
            live.markers = data.mapKeys { LiveSpec.nameOf(it.key) }.filterKeys { it in live.live.markers }
            live.forcedAcceleration = data[LiveSpec.ACCELERATION]
            data.forEach { (k, v) ->
                val metric = LiveSpec.metrics[k]
                if (metric != null && v > 0) live.onReading(SensorReading("test-$k", k, metric, v, now))
                // Without the phone the same data comes from a band.
                else if (k == LiveSpec.GPS && !live.usesPhoneGps) live.onSavedSpeed(now, v / 3.6, v / 3.6)
                else if (k == LiveSpec.GPS) { live.onFix(now, lat, 0.0, 3f, (v / 3.6).toFloat()); lat += v / 3.6 / 111_195 }
                else if (k == LiveSpec.STEPS && !live.usesPhoneSteps) { if (s % 60 == 0) live.onSavedSteps(v.toInt(), now, now + 60_000) }
                else if (k == LiveSpec.STEPS) { steps += v / 60; live.onStepCount(steps.toLong(), now) }
            }
            live.tick(now)
        }
        val (perMinute, missing) = live.probe(start + seconds * 1000L)
        return Stretch(live.kcal(), live.results(), perMinute, missing)
    }

    private fun MutableList<String>.compare(n: Int, want: Double, got: Double?, unit: String, tolerance: Double) {
        if (got == null || abs(got - want) > tolerance) add("test ${n + 1}: expected $want $unit, got ${got?.let { Math.round(it * 100) / 100.0 } ?: "nothing"}")
    }

    /** Combinations of answers to try: all of them, or a fixed random pick when there are too many. */
    private fun answers(inputs: List<InputSpec>, limit: Int = 200): List<Map<String, String>> {
        val each = inputs.map { i -> i.key to (if (i.options.isNotEmpty()) i.options.map { it.id } else listOf(i.min!!, i.max!!).map { it.toString() } + i.default).distinct() }
        val total = each.fold(1L) { n, (_, v) -> n * v.size }
        val random = Random(1)
        val defaults = inputs.associate { it.key to it.default }
        // Each answer is tried at least once, also when only some of the combinations are.
        val single = each.flatMap { (k, v) -> v.map { defaults + (k to it) } }
        if (total > limit) return (single + List(limit) { each.associate { (k, v) -> k to v.random(random) } }).distinct()
        return each.fold(listOf(emptyMap())) { all, (k, v) -> all.flatMap { a -> v.map { a + (k to it) } } }
    }

    private fun MutableList<String>.inputs(what: String, list: List<InputSpec>, taken: Set<String>) {
        if (list.size > 8) add("at most 8 ${what}s")
        list.groupBy { it.key }.filterValues { it.size > 1 }.keys.forEach { add("$what $it appears twice") }
        list.forEach { i ->
            if (!keyPattern.matches(i.key)) add("$what key \"${i.key}\" must be letters, digits or _")
            if (i.key in taken || i.key in Formula.functions) add("$what key \"${i.key}\" is taken")
            text("label of ${i.key}", i.label)
            if (i.options.isNotEmpty()) {
                if (i.options.size !in 2..20) add("${i.key}: 2 to 20 options")
                if (i.options.distinctBy { it.id }.size != i.options.size) add("${i.key}: two options have the same id")
                if (i.min != null || i.max != null) add("${i.key}: min and max do not go with options")
                i.options.forEach { text("label of ${i.key}.${it.id}", it.label) }
            } else {
                val min = i.min; val max = i.max
                if (min == null || max == null || min >= max) add("${i.key}: a number needs min and max, or give options")
            }
            if (i.number(i.default) == null) add("${i.key}: the default \"${i.default}\" is not allowed")
        }
    }

    private fun defaults(inputs: List<InputSpec>) = inputs.mapNotNull { i -> i.number(i.default)?.let { i.key to it } }.toMap()

    // What it adds to the screens

    private fun MutableList<String>.stats(where: String, list: List<StatSpec>, count: IntRange, known: Set<String>, sample: Map<String, Double>) {
        if (list.size !in count) add("$where: ${count.first} to ${count.last} stats")
        list.forEach { s ->
            text("$where label", s.label, 24)
            if (s.unit.length > 12) add("$where: the unit of ${s.label} is longer than 12 characters")
            if (s.decimals !in 0..3) add("$where: decimals must be 0 to 3")
            val f = Formula.parse(s.value)
            names(f, known, "$where, ${s.label}")
            if (known.containsAll(f.names) && f.evaluate(sample) == null) add("$where, ${s.label}: no number when every value is 1")
        }
    }

    private fun screens(r: Rules, api: Int, pack: ContentPack, ui: UiSpec, prompt: PromptSpec?, values: Set<String>, taken: Set<String>): Boolean {
        r.rule("look", tr("It has an icon")) {
            if ((ui.icon == null) == (ui.iconPath == null)) add("give either \"icon\" or \"iconPath\"")
            ui.icon?.let { if (it !in UiSpec.icons) add("there is no icon \"$it\"; use ${UiSpec.icons.joinToString()}, or iconPath") }
            ui.iconPath?.let { IconPath.problem(it)?.let(::add) }
        }
        r.rule(COLOR_SCHEME, tr("It brings its colors for the light and the dark theme")) {
            val scheme = ui.colors
            if (scheme == null) add("\"colors\" is missing; give \"light\" and \"dark\", each like \"#1A2B3C\"" + if (ui.color != null) ". They replace \"color\"" else "")
            else {
                if (ui.color != null) add("\"colors\" replaces \"color\"; take \"color\" out")
                if (api < PluginSections.API_COLORS) add("\"colors\" needs \"api\": ${PluginSections.API_COLORS}")
                PluginColors.pairs(scheme).forEach { (look, color, card) ->
                    if (PluginColors.rgb(color) == null) add("$look: \"$color\" is not a color like \"#1A2B3C\"")
                    else PluginColors.contrast(color, card).let { c ->
                        if (c < PluginColors.MIN_CONTRAST) add("$look: $color is too ${if (look == "light") "pale" else "dim"} on the ${look} theme's cards ($card): contrast ${oneDecimal(c)}, needs ${PluginColors.MIN_CONTRAST}")
                    }
                }
            }
        }
        val settings = r.rule("settings", tr("Its settings are complete")) { inputs("setting", ui.settings, values + taken) }
        val known = values + ui.settings.map { it.key }
        // As after the first session or reading; before that, missing numbers show as a dash.
        val sample = values.associateWith { 1.0 } + ui.numbers(emptyMap())
        fun MutableList<String>.stats(where: String, list: List<StatSpec>, count: IntRange) = stats(where, list, count, known, sample)
        r.rule("screens", tr("Its Home card and tab can be shown")) {
            ui.homeCard?.let { c ->
                stats("homeCard", c.stats, 1..3)
                c.progress?.let { names(Formula.parse(it), known, "progress") }
            }
            ui.tab?.let { t ->
                // Translations have to fit under the icon as well.
                (listOf(t.label) + pack.translations.values.mapNotNull { it[t.label] }).forEach { text("tab label \"$it\"", it, 12) }
                stats("tab", t.stats, 0..6)
            }
        }
        if (prompt != null) r.rule("prompt", tr("Its information can go with an AI request")) {
            (listOf(prompt.label) + pack.translations.values.mapNotNull { it[prompt.label] }).forEach { text("prompt label \"$it\"", it, 40) }
            if (prompt.about.trim().length < 20) add("about must explain the data to the AI in at least 20 characters")
            text("about", prompt.about, 300)
            if (prompt.about.any { it.isISOControl() }) add("about must be a single line")
            stats("prompt", prompt.stats, 0..6)
        }
        return settings
    }

    // Devices

    private fun deviceRules(r: Rules, p: DevicePlugin) {
        val s = p.spec
        val m = s.marker
        val described = r.rule("device-description", tr("The device and what it measures are described")) {
            text("name", s.name)
            s.watch?.let { w ->
                if (w.pairing.size !in 1..8) add("\"pairing\" needs 1 to 8 steps")
                w.pairing.forEach { text("a step of \"pairing\"", it, 300) }
                if (w.note.length > 400) add("\"note\" is longer than 400 characters")
                if (s.ui.homeCard != null || s.ui.tab != null) add("the app draws the card and the page of a watch: leave out \"homeCard\" and \"tab\"")
                return@rule
            }
            if (m == null) {
                if (s.effect != null) add("\"effect\" needs a \"marker\"")
                if (s.ui.homeCard != null || s.ui.tab != null) add("without a \"marker\" there are no numbers for \"homeCard\" or \"tab\"")
                if (s.prompt != null) add("without a \"marker\" there is nothing to tell in \"prompt\"")
                return@rule
            }
            text("marker name", m.name)
            text("marker unit", m.unit, 12)
            if (!keyPattern.matches(m.key)) add("marker key \"${m.key}\" must be letters, digits or _")
            if (!(m.min < m.max)) add("marker min must be below max")
            if (m.normal !in m.min..m.max) add("normal must be between min and max")
            if (m.decimals !in 0..3) add("decimals must be 0 to 3")
            p.measurement?.let { id -> SharedMeasurements.units[id]?.let { if (it != m.unit) add("$id is measured in $it, not ${m.unit}") } }
            p.metric?.let { if (it.unit != m.unit) add("${it.name} is measured in ${it.unit}, not ${m.unit}") }
        }
        val settings = screens(r, s.api, p.pack, s.ui, s.prompt, ScreenValues.device, taken = DevicePlugin.variables)
        r.rule("device-input", tr("Its readings can reach the app")) {
            if (!p.connects && !p.manualEntry) add("needs \"bluetooth\", \"code\", or \"manualEntry\": true")
            if (s.bluetooth != null && s.code != null) add("\"bluetooth\" and \"code\" do not go together")
        }
        s.code?.let { codeRules(r, p, it) }
        s.bluetooth?.let { b ->
            r.rule("packets", tr("Bluetooth data is read the way its author promises")) {
                if (b.fields.isEmpty()) add("at least one field is needed")
                b.fields.forEach { (k, f) ->
                    if (!keyPattern.matches(k) || k in Formula.functions) add("field name \"$k\" cannot be used")
                    if (f.offset !in 0..511) add("$k: offset must be 0 to 511")
                }
                names(p.value!!, b.fields.keys, "value")
                p.accept?.let { names(it, b.fields.keys, "accept") }
                if (b.tests.none { it.expect != null }) add("at least one test packet with a reading is needed")
                if (isNotEmpty()) return@rule
                b.tests.forEachIndexed { n, t ->
                    val got = p.decode(DevicePlugin.bytes(t.hex))
                    if (t.expect == null) { if (got != null) add("test ${n + 1}: expected no reading, got $got") }
                    else compare(n, t.expect, got, m?.unit.orEmpty(), 0.001)
                }
            }
        }
        if (m == null) return
        val e = s.effect
        val works = r.rule("goal-link", tr("Its readings count towards your goals")) {
            // A live heart rate or power counts through the calories of every workout.
            if (e == null && p.metric == null && p.gives.none { it == Metric.HEART_RATE || it == Metric.POWER })
                add("needs \"effect\", a marker \"${if (s.api >= PluginSections.API_SHARED) "measurement" else "metric"}\" the goals already use (${DevicePlugin.goalMetrics.joinToString { it.name }}), or code that gives HEART_RATE or POWER")
            if (e != null) {
                text("explanation", e.explanation, 300)
                names(p.effect!!, DevicePlugin.variables + s.ui.settings.map { it.key }, "kcalPerDay")
            }
        }
        if (e == null || !works || !described || !settings) return
        val answers = answers(s.ui.settings)
        r.rule("effect-range", tr("Its effect on calories is always possible")) {
            val steps = (0..20).map { m.min + (m.max - m.min) * it / 20 }
            val days = steps.map(::listOf) + listOf(listOf(m.min, m.max), listOf(m.max, m.min), List(200) { m.max })
            for (kg in listOf(35.0, 70.0, 180.0)) for (rest in listOf(900.0, 1700.0, 3200.0)) for (d in days) for (a in answers) {
                val v = p.rawEffect(MarkerDay(d, kg, rest, a))
                val at = "${d.take(2)} ${m.unit}${if (a.isEmpty()) "" else ", $a"}"
                when {
                    v == null -> add("no number for $at")
                    abs(v) > rest * DevicePlugin.MAX_SHARE + 1e-6 -> add("${v.toInt()} kcal for $at is more than half the resting burn of ${rest.toInt()} kcal")
                }
                if (size >= 5) return@rule
            }
        }
        r.rule("normal-is-neutral", tr("A normal reading changes nothing")) {
            for (a in answers) {
                val v = p.rawEffect(MarkerDay(listOf(m.normal), 70.0, 1700.0, a))
                if (v == null || abs(v) > 0.5) add("a reading of ${m.normal} ${m.unit} gives ${v ?: "nothing"} kcal instead of 0${if (a.isEmpty()) "" else " with $a"}")
            }
        }
        r.rule("effect-tests", tr("It gives the results its author promises")) {
            if (e.tests.isEmpty()) add("at least one test is needed")
            e.tests.forEachIndexed { n, t ->
                if (t.readings.isEmpty() || !t.readings.all(p::accepts)) add("test ${n + 1}: readings must be from ${m.min} to ${m.max}")
                else if (!s.ui.settings.map { it.key }.containsAll(t.settings.keys)) add("test ${n + 1}: there is no setting ${(t.settings.keys - s.ui.settings.map { it.key }.toSet()).joinToString()}")
                else compare(n, t.expectKcal, p.rawEffect(MarkerDay(t.readings, t.weightKg, t.restingKcalPerDay, t.settings)), "kcal", TOLERANCE_KCAL)
            }
        }
    }

    private fun codeRules(r: Rules, p: DevicePlugin, c: CodeSpec) {
        val loads = r.rule("code", tr("Its code follows the conversations its author wrote")) {
            if (c.find.services.isEmpty() && c.find.names.isEmpty() && c.find.manufacturer == null) add("\"find\" needs services, names or a manufacturer, to know the device when pairing")
            c.find.names.forEach { if (it.trim().length < 3) add("a name in \"find\" needs at least 3 characters") }
            if (c.characteristics.isEmpty() && c.classic == null) add("at least one characteristic is needed")
            c.mtu?.let { if (it !in 23..517) add("mtu must be 23 to 517") }
            c.freshSeconds?.let { if (it !in 1..600) add("freshSeconds must be 1 to 600") }
            val longest = if (p.isWatch) MAX_WATCH_SCRIPT else MAX_SCRIPT
            if (c.script.sumOf { it.length + 1 } > longest) add("the script is longer than $longest characters")
            if (isNotEmpty()) return@rule
            val given = if (p.isWatch) setOf("minutes", "sleep", "day", "workout", "fit") else setOf("reading", "sensor", "press", "button")
            if (c.tests.none { t -> t.steps.any { it.expect in given } }) add("at least one test must end in ${if (p.isWatch) "something the watch saved" else "a reading, a sensor value, a press or a button"}")
            c.tests.forEachIndexed { n, t ->
                val name = "test ${n + 1}" + if (t.name.isBlank()) "" else " (${t.name})"
                t.steps.forEach { s ->
                    if (s.expect == "reading" && s.value != null && !p.accepts(s.value)) add("$name: ${s.value} is outside the marker's min and max")
                }
                CodeTests.problem(p, t)?.let { add("$name, $it") }
            }
            if (c.script.any { "onPair" in it } && c.tests.none { t -> t.steps.any { it.expect == "paired" } }) add("a script with onPair needs a test that ends in paired")
        }
        if (loads) r.rule("code-safe", tr("Its code copes with damaged and unexpected data")) { CodeTests.rubbish(p)?.let(::add) }
    }

    /** Rounded down, so a color that fails never looks like it passes. */
    private fun oneDecimal(v: Double) = (v * 10).toInt() / 10.0

    private fun advice(pack: ContentPack, sport: SportPlugin?, device: DevicePlugin?): List<String> = buildList {
        val shown = listOf(pack.name, pack.description) +
            sport?.spec?.let { s -> listOf(s.name) + s.live?.let { l -> l.stats.map { it.label } + l.results.flatMap { listOf(it.group, it.label) } }.orEmpty() + s.inputs.flatMap { i -> listOf(i.label) + i.options.map { it.label } } }.orEmpty() +
            device?.spec?.let { d -> listOfNotNull(d.name, d.marker?.name, d.effect?.explanation, d.watch?.note) + d.watch?.pairing.orEmpty() }.orEmpty() +
            (sport?.spec?.ui ?: device?.spec?.ui)?.let { u ->
                listOfNotNull(u.tab?.label) + (u.homeCard?.stats.orEmpty() + u.tab?.stats.orEmpty()).map { it.label } +
                    u.settings.flatMap { i -> listOf(i.label) + i.options.map { it.label } }
            }.orEmpty() + listOfNotNull((sport?.spec?.prompt ?: device?.spec?.prompt)?.label)
        listOf("es-419", "de").forEach { lang ->
            val missing = shown.filter { it.isNotBlank() && pack.translations[lang]?.get(it).isNullOrBlank() }.distinct()
            if (missing.isNotEmpty()) add("no $lang translation for: ${missing.joinToString { "\"$it\"" }}")
        }
        (sport?.spec?.guide ?: device?.spec?.guide)?.let { g -> listOf("es-419", "de").filter { it !in g }.forEach { add("no $it version of the guide") } }
        sport?.let { p ->
            if ("weightKg" !in p.formula.names) add("the calories do not depend on body weight")
            if ("effort" !in p.formula.names) add("the calories do not depend on the effort picked")
            if ("heartRateKcal" !in p.formula.names) add("a heart rate is ignored; heartRateKcal would make the calories follow it")
        }
        (sport?.spec?.ui ?: device?.spec?.ui)?.colors?.let(PluginColors::pairs)?.forEach { (look, color, card) ->
            val c = if (PluginColors.rgb(color) == null) return@forEach else PluginColors.contrast(color, card)
            if (c < PluginColors.GOOD_CONTRAST) add("$look: small text in $color is hard to read on $card: contrast ${oneDecimal(c)}, better ${PluginColors.GOOD_CONTRAST}")
        }
        if ((device == null || device.spec.marker != null) && (sport?.spec?.ui ?: device?.spec?.ui)?.let { it.homeCard == null } == true) add("no \"homeCard\": people who want it on Home get a plain card with the app's own numbers")
        if (pack.attribution.isBlank()) add("\"attribution\" could say where the numbers come from")
    }
}
