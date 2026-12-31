package app.fittrack.app

import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ends with device work still queued. It must not run on after the app is gone: the error it runs into then fails a later test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LeftoverWorkTest {
    private fun leaveWork() = ApplicationProvider.getApplicationContext<FitTrackApp>().run { repeat(20_000) { sensors.hub.setForeground(true); installedDevices.setForeground(true) } }

    @Test fun first() = leaveWork()
    @Test fun second() = leaveWork()
    @Test fun third() = leaveWork()
}
