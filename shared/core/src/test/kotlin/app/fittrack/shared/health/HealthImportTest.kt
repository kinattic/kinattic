package app.fittrack.shared.health

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HealthImportTest {
    private val id = "app.fittrack.source.healthconnect"
    private val import = HealthImport(id, "1")
    private val day = 86_400_000L
    private val d0 = LocalDate.of(2026, 12, 18)
    private val t0 = 1_766_016_000_000L // 2026-12-18T00:00Z
    private val t1 = t0 + day

    /** Applies a plan the way the app's store does: append, then drop retracted ids. */
    private fun apply(store: List<Record>, plan: ImportPlan): List<Record> {
        val all = store + plan.emit + plan.retract.map { RetractionRecord(Provenance(id, "1"), it, 0) }
        val gone = all.filterIsInstance<RetractionRecord>().map { it.recordId }.toSet()
        return all.filter { it !is RetractionRecord && (HealthImport.idOf(it) ?: "") !in gone }
    }

    private fun snap(vararg days: HealthDay, exercises: List<HealthExercise> = emptyList(), sleeps: List<HealthSleep> = emptyList(),
                     weights: List<HealthSample> = emptyList(), kinds: Set<HealthKind> = HealthKind.entries.toSet()) =
        HealthSnapshot(t0, t1 + day, days.toList(), exercises, sleeps, weights, kinds = kinds)

    @Test fun dailyTotalsBecomeSamplesAndRepeatSyncIsIdempotent() {
        val s = snap(HealthDay(d0, t0, steps = 8432, heartRateAvg = 71.4, restingHeartRate = 54.0))
        val first = import.plan(s, emptyList(), 1000)
        assertEquals(3, first.emit.size)
        val steps = first.emit.filterIsInstance<SampleRecord>().single { it.metric == Metric.STEPS }
        assertEquals(8432.0, steps.value, 0.0)
        assertEquals(Provenance.KIND_AGGREGATOR, steps.provenance.deviceKind)
        assertEquals(71.0, first.emit.filterIsInstance<SampleRecord>().single { it.metric == Metric.HEART_RATE_AVG }.value, 0.0)

        val store = apply(emptyList(), first)
        assertTrue(import.plan(s, store, 2000).isEmpty)
    }

    @Test fun changedValueReplacesOldRecordWithNewId() {
        val store = apply(emptyList(), import.plan(snap(HealthDay(d0, t0, steps = 3000)), emptyList(), 1000))
        val plan = import.plan(snap(HealthDay(d0, t0, steps = 9000)), store, 2000)
        assertEquals(1, plan.retract.size)
        assertEquals(1, plan.emit.size)
        val after = apply(store, plan)
        assertEquals(listOf(9000.0), after.filterIsInstance<SampleRecord>().map { it.value })
        // Back to an earlier value: still visible, because ids never repeat.
        val again = apply(after, import.plan(snap(HealthDay(d0, t0, steps = 3000)), after, 3000))
        assertEquals(listOf(3000.0), again.filterIsInstance<SampleRecord>().map { it.value })
    }

    @Test fun deletedInHealthConnectIsRetractedOnlyInsideReadSpanAndKinds() {
        val sleep = HealthSleep("s1", t0 + 3_600_000, t0 + 8 * 3_600_000)
        val store = apply(emptyList(), import.plan(snap(sleeps = listOf(sleep)), emptyList(), 1000))
        assertEquals(1, store.size)
        // Sleep permission revoked: keep what we have.
        assertTrue(import.plan(snap(kinds = setOf(HealthKind.STEPS)), store, 2000).isEmpty)
        // Read span no longer covers it: keep.
        assertTrue(import.plan(HealthSnapshot(t1 + day, t1 + 2 * day), store, 2000).isEmpty)
        // Read and gone: retract.
        assertEquals(1, import.plan(snap(), store, 2000).retract.size)
    }

    @Test fun deletedWorkoutStaysOutOnLaterSyncs() {
        val h = 3_600_000L
        val soccer = HealthExercise("e1", ActivityType.RUNNING, "Run", t0 + 10 * h, t0 + 11 * h)
        val store = apply(emptyList(), import.plan(snap(exercises = listOf(soccer)), emptyList(), 1000))
        // A trainer ride that ran a few minutes longer than the band's copy was deleted.
        val deleted = DeletedSpan(t0 + 10 * h - 60_000, t0 + 11 * h + 120_000)
        assertEquals(store.map { HealthImport.idOf(it) }, import.copiesOf(deleted, store))
        assertTrue(import.plan(snap(exercises = listOf(soccer)), emptyList(), 2000, listOf(deleted)).isEmpty)
        // A one-minute false start inside the hour does not take the band's workout with it.
        val blip = DeletedSpan(t0 + 10 * h, t0 + 10 * h + 60_000)
        assertTrue(import.copiesOf(blip, store).isEmpty())
        assertEquals(1, import.plan(snap(exercises = listOf(soccer)), emptyList(), 2000, listOf(blip)).emit.size)
        assertEquals(listOf(deleted, blip), DeletedSpan.decode(DeletedSpan.encode(listOf(deleted, blip))))
        assertTrue(DeletedSpan.decode(null).isEmpty())
    }

    @Test fun aWorkoutLinkedByHandOnlyGoesWhenItIsMeant() {
        val h = 3_600_000L
        val run = HealthExercise("e1", ActivityType.RUNNING, "Run", t0 + 10 * h, t0 + 11 * h)
        val stored = import.plan(snap(exercises = listOf(run)), emptyList(), 1000).emit.single() as SessionRecord
        val apart = import.relink(listOf(stored), stored.id, HealthImport.LINK_NONE, 2000)!!.emit
        // Another workout from about the same time was deleted.
        val other = DeletedSpan(t0 + 10 * h - 60_000, t0 + 11 * h)
        assertTrue(import.copiesOf(other, apart).isEmpty())
        assertTrue(import.plan(snap(exercises = listOf(run)), apart, 3000, listOf(other)).isEmpty)
        val itself = DeletedSpan(run.startEpochMs, run.endEpochMs)
        assertEquals(1, import.copiesOf(itself, apart).size)
    }

    @Test fun whatIsSavedBesideTheLogGoesWithTheWorkout() {
        val h = 3_600_000L
        val now = System.currentTimeMillis()
        val runs = listOf(5, 3).map { HealthExercise("e$it", ActivityType.RUNNING, "Run", now - it * h, now - it * h + h) }
        val live = kotlinx.coroutines.flow.MutableStateFlow<List<Record>>(emptyList())
        val saved = HashMap<String, String?>()
        val settings = object : app.fittrack.plugin.PluginSettings {
            override fun getString(key: String) = saved[key]
            override fun putString(key: String, value: String?) { saved[key] = value }
        }
        val forgotten = ArrayList<String>()
        val log = ImportedRecords(import, settings, live, { live.value += it }, { id -> live.value = live.value.filter { HealthImport.idOf(it) != id } }, forget = { forgotten += it })
        fun read(e: List<HealthExercise>) = HealthSnapshot(now - day, now + h, emptyList(), e, emptyList(), emptyList(), kinds = HealthKind.entries.toSet())
        log.update(read(runs), now)
        // Longer at the source now: stored again, not gone.
        log.update(read(listOf(runs[0].copy(endEpochMs = runs[0].endEpochMs + 60_000), runs[1])), now + 1)
        assertEquals(emptyList<String>(), forgotten)
        assertEquals(setOf("e5", "e3"), log.workoutIds(live.value))
        log.workoutDeleted(runs[0].startEpochMs, runs[0].endEpochMs + 60_000)
        assertEquals(listOf("e5"), forgotten)
        assertTrue(log.isDeleted(runs[0].startEpochMs, runs[0].endEpochMs))
        // Deleted at the source.
        log.update(read(emptyList()), now + 2)
        assertEquals(listOf("e5", "e3"), forgotten)
        assertTrue(live.value.isEmpty())
    }

    @Test fun sleepStagesAndAsleepTime() {
        val s = HealthSleep("s", t0, t0 + 480 * 60_000L, mapOf(SleepStage.DEEP to 90.0, SleepStage.LIGHT to 280.0, SleepStage.REM to 80.0, SleepStage.AWAKE to 30.0))
        val r = import.sleep(s, "x")
        assertEquals(ActivityType.SLEEP, r.activity)
        assertEquals(450.0, r.summary[Metric.SLEEP_DURATION]!!, 0.0)
        assertEquals(30.0, r.summary[Metric.SLEEP_AWAKE]!!, 0.0)
        assertEquals(450L * 60, r.activeSeconds)
        // No stages: the whole span counts as sleep.
        assertEquals(480.0, import.sleep(s.copy(stageMinutes = emptyMap()), "y").summary[Metric.SLEEP_DURATION]!!, 0.0)
    }

    @Test fun exerciseKeepsEnergyAndSource() {
        val e = HealthExercise("e1", ActivityType.RUNNING, "Run", t0, t0 + 1_800_000, activeKcal = 312.4, distanceM = 5012.0, heartRateAvg = 151.0, source = "nodomain.freeyourgadget.gadgetbridge")
        val plan = import.plan(snap(exercises = listOf(e)), emptyList(), 1000)
        val s = plan.emit.single() as SessionRecord
        assertEquals(312.0, s.summary[Metric.ACTIVE_ENERGY_BURNED]!!, 0.0)
        assertEquals(1800L, s.activeSeconds)
        assertEquals("nodomain.freeyourgadget.gadgetbridge", s.tags[HealthImport.TAG_SOURCE])
        assertTrue(s.id.startsWith("hc-ex-e1~"))
    }

    @Test fun aLinkSetByHandSurvivesLaterSyncs() {
        val e = HealthExercise("e1", ActivityType.OTHER, "Workout 61", t0, t0 + 1_800_000, activeKcal = 122.0)
        val stored = import.plan(snap(exercises = listOf(e)), emptyList(), 1000).emit.single() as SessionRecord
        val relinked = import.relink(listOf(stored), stored.id, "ride-1", 2000)!!
        assertEquals(listOf(stored.id), relinked.retract)
        val now = relinked.emit.single() as SessionRecord
        assertEquals("ride-1", now.tags[HealthImport.TAG_LINK])
        assertTrue(now.id.startsWith("hc-ex-e1~"))
        // The next sync reads the same workout again and keeps the link.
        assertTrue(import.plan(snap(exercises = listOf(e)), listOf(now), 3000).isEmpty)
        // Back to matching by time takes the tag off.
        val auto = import.relink(listOf(now), now.id, null, 4000)!!.emit.single() as SessionRecord
        assertEquals(null, auto.tags[HealthImport.TAG_LINK])
        assertEquals(null, import.relink(listOf(now), "hc-ex-nope~1", null, 5000))
    }

    @Test fun runsKeepIndoorOrOutdoor() {
        val run = HealthExercise("e1", ActivityType.RUNNING, "Indoor Running", t0, t0 + 1_800_000, treadmill = true)
        val ride = HealthExercise("e2", ActivityType.CYCLING_INDOOR, "Indoor Cycling", t0 + 3_600_000, t0 + 5_400_000)
        val out = import.plan(snap(exercises = listOf(run, run.copy(id = "e3", treadmill = false, startEpochMs = t0 + 7_200_000, endEpochMs = t0 + 9_000_000), ride)), emptyList(), 1000)
            .emit.filterIsInstance<SessionRecord>().associateBy { it.id.substringBefore('~') }
        assertEquals("treadmill", out.getValue("hc-ex-e1").tags[HealthImport.TAG_RUN_KIND])
        assertEquals("outdoor", out.getValue("hc-ex-e3").tags[HealthImport.TAG_RUN_KIND])
        assertEquals(ActivityType.CYCLING_INDOOR, out.getValue("hc-ex-e2").activity)
        assertEquals(null, out.getValue("hc-ex-e2").tags[HealthImport.TAG_RUN_KIND])
    }

    @Test fun weighInTheScaleAlreadySavedIsSkipped() {
        val scale = SampleRecord(Provenance("app.fittrack.source.scale", "1"), Metric.BODY_WEIGHT, t0 + 1000, 80.1, "scale-weight-1")
        val hc = listOf(HealthSample("w1", t0 + 60_000, 80.0), HealthSample("w2", t0 + 5 * 3_600_000, 79.8))
        val plan = import.plan(snap(weights = hc), listOf(scale), 1000)
        assertEquals(listOf(79.8), plan.emit.filterIsInstance<SampleRecord>().map { it.value })
    }

    @Test fun aWeighInWithTheClothesTakenOffIsStillTheSame() {
        val scale = SampleRecord(Provenance("app.fittrack.source.scale", "1"), Metric.BODY_WEIGHT, t0 + 1000, 80.1 - 1.2, "scale-weight-1", clothesKg = 1.2)
        assertTrue(import.plan(snap(weights = listOf(HealthSample("w1", t0 + 60_000, 80.0))), listOf(scale), 1000).isEmpty)
        val s = snap(weights = listOf(HealthSample("w2", t0 + 1000, 79.8)))
        val store = apply(emptyList(), import.plan(s, emptyList(), 1000)).map { (it as SampleRecord).copy(value = it.value - 1.2, clothesKg = 1.2) }
        assertTrue(import.plan(s, store, 2000).isEmpty)
    }

    @Test fun otherPluginsRecordsAreNeverTouched() {
        val other = SampleRecord(Provenance("app.fittrack.source.scale", "1"), Metric.STEPS, t0, 5.0, "hc-steps-2026-12-18~zz")
        assertTrue(import.plan(snap(), listOf(other), 1000).isEmpty)
    }
}
