package app.fittrack.app

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fresh install smoke test: the app and its main screen start without crashing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LaunchTest {
    @Test
    fun freshInstallLaunches() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            check(!controller.get().isFinishing)
        }
    }
}
