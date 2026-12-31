package app.fittrack.app

import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.SessionRecord
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The activity log gets smaller again when workouts are deleted, and loses nothing else. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RecordStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file by lazy { File(tmp.root, "records.jsonl") }
    private val p = Provenance("gym", "1")
    private val t0 = 1_800_000_000_000L

    private fun workout(n: Int): List<Record> {
        val start = t0 + n * 7_200_000L
        return listOf(
            SessionRecord(p, "w$n", ActivityType.STRENGTH, "Workout", start, start + 3_600_000, 3600, emptyMap()),
            SeriesRecord(p, Metric.HEART_RATE, (0..3600).map { SeriesRecord.Point(start + it * 1000L, 120.0) }),
        )
    }
    private fun steps(n: Int) = SampleRecord(p, Metric.STEPS, t0 + n, n.toDouble(), "steps$n")
    private fun gone(id: String) = RetractionRecord(p, id, t0)
    private fun open() = RecordStore(file).also { runBlocking { it.awaitLoaded() } }

    @Test fun `a deleted workout leaves the file, everything else stays`() = runBlocking {
        val store = open()
        (0..4).forEach { store.appendAll(workout(it)) }
        store.append(steps(1))
        (1..4).forEach { store.append(gone("w$it")) }
        store.awaitWritten()
        val before = file.length()
        assertEquals(12, store.dropUnused())
        assertTrue("${file.length()} of $before", file.length() < before / 4)
        assertEquals(workout(0) + steps(1), store.live.value)
        assertEquals(store.live.value, open().live.value)
        // Written after it as before.
        store.append(steps(2)); store.awaitWritten()
        assertEquals(workout(0) + steps(1) + steps(2), open().live.value)
        assertEquals(0, store.dropUnused(always = true))
    }

    @Test fun `a few old values are not worth writing the file again`() = runBlocking {
        val store = open()
        store.appendAll(listOf(steps(1), gone("steps1"), steps(2)))
        assertEquals(0, store.dropUnused())
        assertEquals(2, store.dropUnused(always = true))
        assertEquals(listOf(steps(2)), open().live.value)
    }

    @Test fun `nothing added meanwhile is lost`() = runBlocking {
        val store = open()
        (0..9).forEach { store.appendAll(workout(it)) }
        val adding = async(kotlinx.coroutines.Dispatchers.Default) { (1..300).forEach { store.append(steps(it)) } }
        (1..9).forEach { store.append(gone("w$it")); store.dropUnused() }
        adding.await(); store.awaitWritten()
        assertEquals((1..300).map { "steps$it" }, store.live.value.filterIsInstance<SampleRecord>().map { it.id })
        assertEquals(store.live.value, open().live.value)
        assertEquals(1, open().live.value.filterIsInstance<SessionRecord>().size)
    }

    @Test fun `lines of a newer version stay`() = runBlocking {
        val strange = """{"type":"app.fittrack.plugin.SomethingNew","a":1}"""
        file.writeText("$strange\n")
        val store = open()
        store.appendAll(workout(0) + gone("w0"))
        assertEquals(3, store.dropUnused())
        assertEquals(listOf(strange), file.readLines())
        // A workout it can't read: what looks unused may belong to that one.
        file.writeText("""{"type":"app.fittrack.plugin.SessionRecord","activity":"NEW"}""" + "\n")
        val careful = open()
        careful.appendAll(workout(0) + gone("w0"))
        assertFalse(careful.knowsEveryWorkout)
        assertEquals(0, careful.dropUnused(always = true))
    }
}
