package app.fittrack.shared.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { TrackStore(tmp.root) }

    @Test fun `routes of other workouts go, but not new ones`() {
        listOf("kept", "gone").forEach { store.save(WorkoutTrack(it, listOf(WorkoutTrack.Point(1, 48.0, 11.0)))) }
        // Just saved: the workout may not be in the log yet.
        store.keepOnly(setOf("kept"))
        assertNotNull(store.load("gone"))
        store.keepOnly(setOf("kept"), System.currentTimeMillis() + 2 * 86_400_000L)
        assertNull(store.load("gone"))
        assertEquals(1, store.load("kept")!!.points.size)
    }
}
