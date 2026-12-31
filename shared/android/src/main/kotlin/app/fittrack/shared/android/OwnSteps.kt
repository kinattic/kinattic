package app.fittrack.shared.android

import android.content.Context
import android.health.connect.DeviceDataSource
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.os.Build
import android.os.OutcomeReceiver
import android.os.ext.SdkExtensions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The steps this phone counts itself and writes into Health Connect, next to those of bands and other apps. Which are
 * the phone's shows in where they came from: "android", or since June 2026 a made-up package name of the phone.
 */
object OwnSteps {
    private const val PLAIN = "android"
    private const val NAMED = "com.android.healthconnect.phone."
    private const val COUNTS = 20
    private const val TELLS_NAME = 22
    private const val ANSWER_MS = 5_000L

    /** Whether this phone can count for Health Connect. It does once an app may read steps there. */
    fun supported(): Boolean = extension() >= COUNTS

    private fun extension() = if (Build.VERSION.SDK_INT >= 34) SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) else 0

    /** Tells the phone's own steps by the package they came from. */
    suspend fun origin(context: Context): (String) -> Boolean {
        val name = withTimeoutOrNull(ANSWER_MS) { name(context) }
        return { it == PLAIN || it == name || it.startsWith(NAMED) }
    }

    private suspend fun name(context: Context): String? {
        if (Build.VERSION.SDK_INT < 34 || extension() < TELLS_NAME) return null
        return suspendCancellableCoroutine { c ->
            runCatching {
                context.getSystemService(HealthConnectManager::class.java)!!.getCurrentDeviceDataSource(
                    Runnable::run,
                    object : OutcomeReceiver<DeviceDataSource, HealthConnectException> {
                        override fun onResult(result: DeviceDataSource) = c.resume(result.deviceDataOrigin.packageName)
                        override fun onError(error: HealthConnectException) = c.resume(null)
                    },
                )
            }.onFailure { if (c.isActive) c.resume(null) }
        }
    }
}
