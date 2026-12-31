package app.fittrack.shared.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat

/** The phone's step counter while it is on: [onTotal] gets the steps since the phone was started. */
class StepSource(private val context: Context, private val onTotal: (Long) -> Unit) {
    private val manager get() = context.getSystemService(SensorManager::class.java)

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) = onTotal(e.values[0].toLong())
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        if (!allowed(context)) return
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_FASTEST)
    }

    fun stop() { manager?.unregisterListener(listener) }

    companion object {
        /** Null on phones that do not ask for it. */
        val permission: String? = if (Build.VERSION.SDK_INT >= 29) Manifest.permission.ACTIVITY_RECOGNITION else null

        fun allowed(context: Context) = permission == null || ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
