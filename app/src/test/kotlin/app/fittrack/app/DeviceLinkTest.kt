package app.fittrack.app

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanResult
import androidx.test.core.app.ApplicationProvider
import app.fittrack.shared.android.DeviceLink
import app.fittrack.shared.android.LinkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowBluetoothDevice
import java.util.concurrent.CopyOnWriteArrayList

/** Lets a test say whether the app is in sight. */
@Implements(ActivityManager::class)
class Importance {
    companion object {
        var now = RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        @JvmStatic @Implementation fun getMyMemoryState(out: RunningAppProcessInfo) { out.importance = now }
    }
}

/** A paired device the phone no longer knows, as after Bluetooth was off: reached only once a search has heard it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [Importance::class])
class DeviceLinkTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private val scope = CoroutineScope(Dispatchers.Default)
    private val log = CopyOnWriteArrayList<String>()
    private val address = "C4:11:22:33:44:55"
    private val link = DeviceLink(context, address, "Trainer", emptySet(), scope, { log += it }, setUp = {}, onNotification = {}, retryMs = longArrayOf(50))
    private val byAddress get() = shadowOf(adapter.getRemoteDevice(address)).bluetoothGatts
    private val scanner get() = shadowOf(adapter.bluetoothLeScanner)

    @Before fun begin() { shadowOf(adapter).setEnabled(true); visible(true) }
    @After fun end() { link.stop(); scope.cancel() }

    private fun visible(on: Boolean) = run { Importance.now = if (on) RunningAppProcessInfo.IMPORTANCE_FOREGROUND else RunningAppProcessInfo.IMPORTANCE_CACHED }

    private fun waitFor(what: String, done: () -> Boolean) {
        val limit = System.currentTimeMillis() + 15_000
        while (!done()) { check(System.currentTimeMillis() < limit) { "no $what: ${link.status.value} $log" }; Thread.sleep(5) }
    }

    /** The device as a search finds it, which is another object than the one made from the address. */
    private fun hear(): BluetoothDevice = ShadowBluetoothDevice.newInstance(address).also { d ->
        scanner.scanCallbacks.forEach { it.onScanResult(1, ScanResult(d, 0, 1, 0, 0, 0, -50, 0, null, 0L)) }
    }

    /** The shadow lists a connection a moment before it holds its callback. */
    private fun callback(gatt: BluetoothGatt) = shadowOf(gatt).let { s -> waitFor("callback") { s.gattCallback != null }; s.gattCallback }
    private fun answer(gatt: BluetoothGatt, status: Int, state: Int) = callback(gatt).onConnectionStateChange(gatt, status, state)
    private fun connect(gatt: BluetoothGatt) = callback(gatt).onServicesDiscovered(gatt, BluetoothGatt.GATT_SUCCESS)

    @Test fun `what a search heard is connected when the address alone leads nowhere`() {
        link.start()
        waitFor("search") { scanner.scanCallbacks.isNotEmpty() }
        val found = hear()
        waitFor("connection to the device found") { shadowOf(found).bluetoothGatts.isNotEmpty() }
        assertEquals("one attempt by address before", 1, byAddress.size)
        connect(shadowOf(found).bluetoothGatts.last())
        waitFor("connection") { link.status.value.state == LinkStatus.State.CONNECTED }
        waitFor("end of the search") { scanner.scanCallbacks.isEmpty() }
    }

    @Test fun `a refused attempt still ends with the device found`() {
        link.start()
        waitFor("search") { scanner.scanCallbacks.isNotEmpty() && byAddress.isNotEmpty() }
        answer(byAddress.last(), BluetoothGatt.GATT_CONNECTION_TIMEOUT, BluetoothProfile.STATE_DISCONNECTED)
        val found = hear()
        waitFor("connection to the device found") { shadowOf(found).bluetoothGatts.isNotEmpty() }
    }

    @Test fun `a device the phone knows connects by its address`() {
        link.start()
        waitFor("attempt") { byAddress.isNotEmpty() }
        connect(byAddress.last())
        waitFor("connection") { link.status.value.state == LinkStatus.State.CONNECTED }
        assertEquals(1, byAddress.size)
    }

    @Test fun `out of sight nothing is searched, and a device that sleeps is no error`() {
        visible(false)
        link.start()
        waitFor("attempt") { byAddress.isNotEmpty() }
        answer(byAddress.last(), BluetoothGatt.GATT_CONNECTION_TIMEOUT, BluetoothProfile.STATE_DISCONNECTED)
        waitFor("next attempt") { byAddress.size > 1 }
        assertTrue(scanner.scanCallbacks.isEmpty())
        assertEquals(null, link.status.value.error)
        assertTrue("$log", log.any { "147" in it })
    }

    @Test fun `Bluetooth that is off is said`() {
        shadowOf(adapter).setEnabled(false)
        link.start()
        waitFor("reason") { link.status.value.error == "Bluetooth is off" }
    }
}
