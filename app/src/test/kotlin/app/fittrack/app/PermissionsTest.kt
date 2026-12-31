package app.fittrack.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The permissions of the finished app, after the manifests of all plugins are merged. An Android
 * version limit that one plugin puts on a permission applies to the whole app, so the others lose it.
 */
@RunWith(RobolectricTestRunner::class)
class PermissionsTest {
    private fun missing(vararg needed: String): List<String> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val asked = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        return needed.filter { it !in asked }
    }

    @Test @Config(sdk = [35])
    fun newPhonesCanAllowGpsAndBluetooth() = assertEquals(
        emptyList<String>(),
        missing(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.FOREGROUND_SERVICE_LOCATION, Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
        ),
    )

    @Test @Config(sdk = [30])
    fun olderPhonesCanAllowGpsAndBluetooth() = assertEquals(
        emptyList<String>(),
        missing(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN),
    )
}
