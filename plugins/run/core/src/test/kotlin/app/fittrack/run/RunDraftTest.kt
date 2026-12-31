package app.fittrack.run

import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.ShareFile
import app.fittrack.plugin.I18n
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RunDraftTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dir: File

    @Before fun fresh() { I18n.use(I18n.Language.EN); dir = tmp.newFolder(); ContentLibrary.start(dir) }

    private val kilometres = RunDraft(
        "5 x 1 km", "Flat road",
        listOf(
            RunPart.Single(StepKind.WARMUP, Effort.EASY, PartLength(600)),
            RunPart.Intervals(5, PartLength(meters = 1000.0), Effort.INTERVAL, PartLength(120), Effort.RECOVERY),
            RunPart.Single(StepKind.COOLDOWN, Effort.EASY, PartLength(meters = 1500.0)),
        ),
    )

    @Test fun `intervals have no easy part after the last one`() {
        assertEquals(1 + 9 + 1, kilometres.steps.size)
        assertEquals(StepKind.RUN, kilometres.steps[9].kind)
        assertEquals("Intervals", kilometres.toWorkout("x").category)
        assertEquals(kilometres, RunDraft.from(kilometres.toWorkout("x")))
    }

    @Test fun `every run in the app opens as parts that give the same steps`() {
        val all = RunWorkouts.all + Plans.all.flatMap { it.workouts }
        assertTrue(all.size > 40)
        all.forEach { assertEquals(it.name, it.steps, RunDraft.from(it).steps) }
        assertEquals(3, RunDraft.from(RunWorkouts["intervals-6x400"]!!).parts.size)
    }

    @Test fun `only complete runs can be saved`() {
        assertTrue(kilometres.canSave)
        assertFalse(kilometres.copy(name = " ").canSave)
        assertFalse(kilometres.copy(parts = emptyList()).canSave)
        assertFalse(kilometres.copy(parts = listOf(RunPart.Single(StepKind.RUN, Effort.EASY, PartLength(0)))).canSave)
        assertFalse(kilometres.copy(parts = List(6) { RunPart.Intervals(50, PartLength(30), Effort.REPS, PartLength(30), Effort.WALK) }).canSave)
        // A part without a length yet does not break the preview.
        assertEquals(0, RunDraft("a", "", listOf(RunPart.Single(StepKind.RUN, Effort.EASY, PartLength(0)))).toWorkout("x").steps.size)
    }

    @Test fun `estimates time and distance`() {
        val e = RunEstimate.of(listOf(WorkoutStep(StepKind.RUN, Effort.EASY, distanceM = 2000.0), WorkoutStep(StepKind.WALK, Effort.WALK, durationS = 660)), 1500.0)
        assertEquals(2 * 300 * 1.25 + 660, e.seconds, 1e-6)
        assertEquals(3000.0, e.meters, 1e-6)
    }

    @Test fun `a saved run is a pack of its own`() {
        val id = MadeRuns.save(kilometres, nowMs = 1_000)
        assertEquals(kilometres, RunDraft.from(MadeRuns.run(id)!!))
        assertEquals(listOf(id), MadeRuns.runList().map { it.id })
        MadeRuns.save(kilometres.copy(name = "Kilometres"), id)
        assertEquals(2, ContentLibrary.state.value.packs.single { it.id == id }.version)
        ContentLibrary.start(dir)
        assertEquals("Kilometres", RunWorkouts[id]!!.name)
        MadeRuns.runs.delete(id)
        assertNull(RunWorkouts[id])
        // Only what was made in the editor goes this way.
        MadeRuns.runs.delete("runs-standard")
        assertEquals("Easy run", RunWorkouts["easy-30"]!!.name)
    }

    @Test fun `runs keep their id when a plan changes and new ones never reuse one`() {
        val easy = RunWorkouts["easy-30"]!!.copy(id = "")
        val fast = kilometres.toWorkout("")
        val id = MadeRuns.save(PlanDraft("Spring", "", "Beginner", listOf(listOf(easy, fast), emptyList(), listOf(easy))), nowMs = 1_000)
        val first = MadeRuns.plan(id)!!
        assertEquals(listOf(2, 0, 1), first.weeks.map { it.size })
        assertEquals(3, first.workouts.map { it.id }.toSet().size)

        val draft = PlanDraft.from(first)
        MadeRuns.save(draft.copy(weeks = listOf(listOf(draft.weeks[0][1], easy))), id, nowMs = 2_000)
        val second = Plans[id]!!
        assertEquals(first.weeks[0][1].id, second.weeks[0][0].id)
        assertFalse(second.weeks[0][1].id in first.workouts.map { it.id })
        assertEquals(second.weeks[0][1], RunWorkouts[second.weeks[0][1].id])
        assertEquals(2, ContentLibrary.state.value.packs.single { it.id == id }.version)
    }

    @Test fun `plans need a name and a run`() {
        val easy = RunWorkouts["easy-30"]!!
        assertFalse(PlanDraft("Spring").canSave)
        assertFalse(PlanDraft("", weeks = listOf(listOf(easy))).canSave)
        assertTrue(PlanDraft("Spring", weeks = listOf(listOf(easy))).canSave)
        assertFalse(PlanDraft("Spring", weeks = List(105) { listOf(easy) }).canSave)
        assertFalse(PlanDraft("Spring", weeks = listOf(List(15) { easy })).canSave)
    }

    @Test fun `a changed plan is shared as another one`() {
        val easy = RunWorkouts["easy-30"]!!.copy(id = "")
        val id = MadeRuns.save(PlanDraft("Spring", weeks = listOf(listOf(easy))), nowMs = 1_000)
        fun shared(): ContentPack = ShareFile().also { Plans.share(it, MadeRuns.plan(id)!!, own = true) }.build("Spring")
        val before = Plans.section.read(shared()).single()
        MadeRuns.save(PlanDraft.from(MadeRuns.plan(id)!!).copy(name = "Summer"), id, nowMs = 2_000)
        val after = Plans.section.read(shared()).single()
        assertNotEquals(id, before.id)
        assertNotEquals(before.id, after.id)
        assertEquals("Summer", after.name)
    }
}
