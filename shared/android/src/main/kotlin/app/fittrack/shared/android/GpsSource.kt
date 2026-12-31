package app.fittrack.shared.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import app.fittrack.shared.GpsFix

/** The phone's GPS, one fix a second while it is on. Shared by every sport that records a route. */
class GpsSource(
    private val context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onFix: (GpsFix) -> Unit,
) {
    private val manager get() = context.getSystemService(LocationManager::class.java)
    var isOn = false
        private set

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = onFix(
            GpsFix(
                timeEpochMs = clock(), lat = l.latitude, lon = l.longitude,
                altitudeM = if (l.hasAltitude()) l.altitude else null,
                accuracyM = if (l.hasAccuracy()) l.accuracy else UNKNOWN_ACCURACY_M,
                speedMps = if (l.hasSpeed()) l.speed else null,
            ),
        )
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    /** Starts listening, if it is allowed and not on already. [onProblem] gets the reason when the phone refuses. */
    @SuppressLint("MissingPermission")
    fun start(onProblem: (String?) -> Unit = {}) {
        if (isOn || !allowed(context)) return
        runCatching { manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper()) }
            .onSuccess { isOn = true }
            .onFailure { onProblem(it.message) }
    }

    fun stop() {
        isOn = false
        runCatching { manager.removeUpdates(listener) }
    }

    companion object {
        private const val UNKNOWN_ACCURACY_M = 50f

        fun allowed(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Allowed, and location is turned on on the phone. */
        fun available(context: Context) = allowed(context) &&
            runCatching { context.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
    }
}
