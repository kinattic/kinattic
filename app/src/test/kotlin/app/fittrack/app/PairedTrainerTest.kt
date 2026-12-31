package app.fittrack.app

import android.Manifest
import android.app.Application
import android.app.Instrumentation
import android.bluetooth.BluetoothManager
import androidx.test.core.app.ApplicationProvider
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The trainer was paired on another day, and the app starts anew. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PairedTrainerTest {
    private val phone = ApplicationProvider.getApplicationContext<Application>()
    private val adapter = phone.getSystemService(BluetoothManager::class.java).adapter
    private val attempts get() = shadowOf(adapter.getRemoteDevice(ADDRESS)).bluetoothGatts

    @Test fun `it is connected once the app is opened, without pairing again`() {
        shadowOf(phone).grantPermissions(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(adapter).setEnabled(true)
        prefsSettings(phone, SmartTrainerPlugin.ID).putString("device.TRAINER", "$ADDRESS|VANRYSEL-HT-6472")

        val app = Instrumentation.newApplication(FitTrackApp::class.java, phone.baseContext) as FitTrackApp
        app.onCreate()
        try {
            app.setForeground(true) // as the main screen does when it appears
            val limit = System.currentTimeMillis() + 10_000
            while (attempts.isEmpty() && System.currentTimeMillis() < limit) Thread.sleep(10)
            assertTrue("no attempt to connect", attempts.isNotEmpty())
            assertTrue("empty log", app.smartTrainer.controller.journal.value.isNotEmpty())
        } finally {
            app.smartTrainer.controller.setEnabled(false)
            app.onTerminate()
        }
    }

    private companion object { const val ADDRESS = "C4:11:22:33:44:55" }
}
