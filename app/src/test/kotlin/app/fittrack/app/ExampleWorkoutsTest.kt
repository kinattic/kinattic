package app.fittrack.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.fittrack.bikeride.BikeEnergy
import app.fittrack.bikeride.BikeJson
import app.fittrack.bikeride.BikeRides
import app.fittrack.bikeride.BikeTracker
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.export.GymRecords
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.homegym.workout.CompletedWorkout
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WorkoutEngine
import app.fittrack.insights.ManualActivity
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SensorReading
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.LiveBody
import app.fittrack.pluginkit.LiveSport
import app.fittrack.pluginkit.LiveState
import app.fittrack.run.RunEnergy
import app.fittrack.run.RunGoal
import app.fittrack.run.RunJson
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.run.RunTracker
import app.fittrack.run.android.RunPlugin
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Geo
import app.fittrack.shared.GpsFix
import app.fittrack.plugin.RecordingSource
import app.fittrack.shared.health.TrackStore
import app.fittrack.shared.health.WorkoutTrack
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.export.ActivityRecords
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.TrackPoint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.sin

/**
 * One workout of every kind, each with something a band hands over after the sync, through the whole app. The
 * figures are kept in example-workouts.txt: a change to how data travels between plugins must not change one of
 * them. After a change that is meant to, delete the file, run the test once and look at what differs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleWorkoutsTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val golden = File(root, "app/src/test/resources/example-workouts.txt")
    private val first = System.currentTimeMillis() / HOUR * HOUR - 5 * 24 * HOUR
    private val records = ArrayList<Record>()
    private val beats = ArrayList<Triple<Long, Double, String>>()
    private val steps = ArrayList<Pair<Long, Int>>()
    private val tracks = TrackStore(File(app.filesDir, "huaweiband/tracks"))

    /** A band whose values another app passes on. */
    private inner class Passed : RecordingSource {
        override val connected = true
        override suspend fun recorded(metric: Metric, fromMs: Long, toMs: Long) = when (metric) {
            Metric.HEART_RATE -> beats.filter { it.first in fromMs..toMs }.groupBy({ it.third }, { SeriesRecord.Point(it.first, it.second) })
            Metric.STEPS -> mapOf("nodomain.freeyourgadget.gadgetbridge" to steps.filter { it.first in fromMs..toMs }.map { SeriesRecord.Point(it.first, it.second.toDouble()) })
            else -> emptyMap()
        }
        override fun requestSync() = true
    }

    /** Beats that rise and fall a little around [bpm]. */
    private fun bpm(second: Int, bpm: Int) = bpm + (12 * sin(second / 97.0)).toInt()

    /** Metres after each second at about [speed] m/s, never quite the same. */
    private fun way(seconds: Int, speed: Double): List<Double> {
        var m = 0.0
        return listOf(0.0) + (1..seconds).map { m += speed * (1 + 0.25 * sin(it / 41.0)); m }
    }

    private fun lat(metres: Double) = 48.0 + metres / M_PER_DEGREE

    /** What the band's own workout says: its beats, and with [metres] its route. */
    private fun copy(key: String, start: Long, seconds: Int, everyS: Int, bpm: Int, metres: List<Double>? = null, speeds: Boolean = false) {
        passedOn(start, seconds, everyS, bpm, BAND)
        tracks.save(WorkoutTrack(
            key,
            points = if (metres == null || speeds) emptyList() else metres.mapIndexed { i, m -> WorkoutTrack.Point(start + i * 1000L, lat(m), 11.0, 500.0) },
            heartRate = (0..seconds step everyS).map { WorkoutTrack.Beat(start + it * 1000L, bpm(it, bpm)) },
            speeds = if (metres == null || !speeds) emptyList() else metres.zipWithNext().mapIndexed { i, (a, b) -> WorkoutTrack.Speed(start + (i + 1) * 1000L, b - a) },
        ))
        records += SessionRecord(
            Provenance("app.fittrack.source.huaweiband", "1", BAND, Provenance.KIND_AGGREGATOR), "hb-ex-$key~1", ActivityType.OTHER, "Workout", start, start + seconds * 1000L, seconds.toLong(),
            mapOf(Metric.ACTIVE_ENERGY_BURNED to 300.0), tags = mapOf("source" to BAND, "track" to if (metres == null) "hr" else "route"),
        )
    }

    private fun passedOn(start: Long, seconds: Int, everyS: Int, bpm: Int, by: String = "nodomain.freeyourgadget.gadgetbridge") =
        (0..seconds step everyS).forEach { beats += Triple(start + it * 1000L, bpm(it, bpm).toDouble(), by) }

    private fun run(id: String, kind: RunKind, start: Long, seconds: Int, speed: Double, strap: Int? = null) {
        val t = RunTracker.start(id, id, kind, RunGoal.Free, DistanceUnit.KM, start, autoPause = false, strideM = 1.0)
        way(seconds, speed).forEachIndexed { i, m ->
            val now = start + i * 1000L
            if (kind.usesGps) t.onFix(GpsFix(now, lat(m), 10.0, 100.0 + i * 0.02, 6f, speed.toFloat())) else t.onStepCount((m / 1.1).toLong(), now)
            strap?.let { t.onSensorReading(SensorReading("strap", "Strap", Metric.HEART_RATE, bpm(i, it).toDouble(), now)) }
            t.tick(now)
        }
        val done = t.finish(start + seconds * 1000L, { samples, hr, moving -> RunEnergy.estimate(samples, hr, moving, KG, null, t.state.elevGainM) }, KG)!!
        write("run/runs/$id.json", RunJson.encodeRun(done))
        records += RunRecords.toRecords(done, Provenance(RunPlugin.ID, "1"))
    }

    private fun ride(id: String, start: Long, seconds: Int, power: Int? = null) {
        val t = BikeTracker.start(id, id, DistanceUnit.KM, start, false)
        way(seconds, 7.0).forEachIndexed { i, m ->
            val now = start + i * 1000L
            t.onFix(GpsFix(now, lat(m), 10.0, 100.0 + i * 0.05, 6f, 7f))
            power?.let { t.onSensorReading(SensorReading("p", "Pedals", Metric.POWER, it + 20 * sin(i / 30.0), now)) }
            t.tick(now)
        }
        val done = t.finish(start + seconds * 1000L, { moving, samples, hr, sensors -> BikeEnergy.estimate(moving, samples, hr, sensors, KG, null, 0.0) }, KG)!!
        write("bikeride/rides/$id.json", BikeJson.encodeRide(done))
        records += BikeRides.toRecords(done, Provenance(BikeRidePlugin.ID, "1"))
    }

    private fun trainer(id: String, start: Long, seconds: Int, watts: Int) {
        val ride = Activity(
            id, id, "Trainer", startEpochMs = start, endEpochMs = start + seconds * 1000L, activeSeconds = seconds.toLong(), distanceM = seconds * 8.0, ftpW = 200,
            points = (0 until seconds).map { TrackPoint(start + it * 1000L, watts, if (watts > 0) 85 else 0, 28.8, it * 8.0) },
        )
        write("smarttrainer/activities/$id.json", Activity.toJson(ride))
        records += ActivityRecords.toRecords(ride, Provenance(SmartTrainerPlugin.ID, "1"))
    }

    private fun gym(id: String, start: Long, minutes: Int) {
        val catalog = ExerciseCatalog()
        var w = WorkoutEngine.empty(id, start, KG, id)
        w = WorkoutEngine.addExercise(w, "back_squat_bb", 90, emptyList())
        w = w.copy(exercises = listOf(w.exercises[0].copy(sets = List(5) { SetEntry(weightKg = 100.0, reps = 5, done = true) })))
        val done = WorkoutEngine.finish(w, catalog, start + minutes * 60_000L)!!
        write("homegym/history/$id.json", CompletedWorkout.toJson(done))
        records += GymRecords.toRecords(done, Provenance(HomeGymPlugin.ID, "1"))
    }

    /** A match of 40 minutes with a break, as the phone tracked it. */
    private fun soccer(id: String, start: Long, phone: String) {
        val sport = InstalledPlugins.sports.items.first { it.id == "soccer" }
        val live = LiveSport(sport, LiveState(sport.id, start, inputs = mapOf("phone" to phone)), LiveBody(KG, null))
        way(2400, 2.2).forEachIndexed { i, m ->
            val now = start + i * 1000L
            if (i == 1200) live.pause(now)
            if (i == 1380) live.resume(now)
            if (phone == "outdoors") { live.onFix(now, lat(m), 10.0, 5f, 2.2f); live.onStepCount((m / 0.9).toLong(), now) }
            live.tick(now)
        }
        records += live.finish(id, start + 2_400_000)!!
    }

    private fun write(path: String, text: String) = File(app.filesDir, path).apply { parentFile!!.mkdirs() }.writeText(text)

    private fun examples() {
        var at = first
        fun next() = at.also { at += 3 * HOUR }
        next().let { run("run with the band's route", RunKind.OUTDOOR, it, 1800, 3.0); copy("1", it - 30_000, 1900, 5, 145, way(1900, 3.1)) }
        next().let { run("run with a strap", RunKind.OUTDOOR, it, 1500, 3.0, strap = 150); copy("2", it, 1500, 5, 120) }
        next().let { run("walk, beats once a minute", RunKind.WALK, it, 2400, 1.4); passedOn(it - 120_000, 2700, 60, 105) }
        next().let { run("treadmill", RunKind.TREADMILL, it, 1200, 2.8); passedOn(it, 1200, 5, 150) }
        next().let { ride("ride", it, 2400); copy("3", it, 2400, 10, 135, way(2400, 7.1)) }
        next().let { ride("ride with power", it, 1800, power = 180); copy("4", it, 1800, 10, 140) }
        next().let { trainer("trainer", it, 1800, 170); copy("5", it, 1800, 5, 142) }
        next().let { trainer("trainer without power", it, 1800, 0); passedOn(it, 1800, 5, 128) }
        next().let { gym("gym", it, 45); passedOn(it, 2700, 60, 118) }
        next().let { s ->
            val sport = ManualActivity.presets.first { it.name == "Basketball" }
            records += ManualActivity.record("manual-${s.toString(36)}", sport.name, ActivityType.OTHER, s, 60, ManualActivity.estimateKcal(sport.met, ManualActivity.Intensity.MODERATE, KG, 60), intensity = ManualActivity.Intensity.MODERATE)
            copy("6", s, 3600, 5, 140)
        }
        next().let { soccer("match, band's route", it, "away"); copy("7", it - 60_000, 2500, 5, 150, way(2500, 2.4)) }
        next().let { soccer("match, band's speed", it, "away"); copy("8", it, 2400, 5, 150, way(2400, 2.4), speeds = true) }
        next().let { s -> soccer("match, band's steps", s, "away"); passedOn(s, 2400, 60, 148); (0..40).forEach { steps += (s + it * 60_000L) to (110 + it) } }
        next().let { soccer("match with the phone", it, "outdoors"); copy("9", it, 2400, 5, 152) }
    }

    private fun written(): String {
        val live = app.records.live.value
        fun n(v: Double) = "%.3f".format(java.util.Locale.ROOT, v)
        return live.filterIsInstance<SessionRecord>().filter { it.provenance.deviceKind != Provenance.KIND_AGGREGATOR }.sortedBy { it.startEpochMs }.joinToString("\n\n") { s ->
            val series = live.filterIsInstance<SeriesRecord>().filter { r -> r.provenance.pluginId == s.provenance.pluginId && r.points.isNotEmpty() && r.points.all { it.timeEpochMs in s.startEpochMs..s.endEpochMs } }
            (listOf("== ${s.title} (${s.id.substringBefore('~').takeIf { it.none(Char::isDigit) } ?: "by hand"})") +
                s.summary.toSortedMap().map { (m, v) -> "$m ${n(v)}" } +
                s.tags.toSortedMap().map { (k, v) -> "tag $k = ${if (k.startsWith("result.")) v.toDouble().let(::n) else v}" } +
                series.map { r -> "series ${r.metric} ${r.provenance.device} ${r.provenance.deviceKind}: ${r.points.size}, sum ${n(r.points.sumOf { it.value })}" }.distinct().sorted()).joinToString("\n")
        } + "\n"
    }

    @Test fun `every kind of workout keeps its figures`() {
        ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/soccer.fittrack").readText()))
        try {
            examples()
            app.bandSource = Passed()
            app.onCreate() // opened again, now with the workouts in the plugins' files
            runBlocking { app.records.awaitLoaded() }
            val by = Provenance("test", "1")
            app.records.append(ProfileRecord(by, first - 2, ProfileRecord.Sex.MALE, Instant.ofEpochMilli(first).atZone(ZoneId.systemDefault()).year - 40, 180.0))
            app.records.append(SampleRecord(by, Metric.BODY_WEIGHT, first - 1, KG))
            app.records.appendAll(records)
            val expected = golden.takeIf { it.exists() }?.readText()
            val limit = System.currentTimeMillis() + 40_000
            while (System.currentTimeMillis() < limit && written() != expected) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
                Thread.sleep(100)
            }
            if (expected == null) golden.apply { parentFile!!.mkdirs() }.writeText(written())
            assertEquals(expected, written())
        } finally { ContentLibrary.delete("soccer") }
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val KG = 78.0
        const val BAND = "Huawei Band 4 Pro"
        val M_PER_DEGREE = Geo.distanceM(0.0, 0.0, 1.0, 0.0)
    }
}
