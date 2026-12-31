package app.fittrack.shared.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.fittrack.plugin.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a workout's notification shows right now, and when to look again. */
data class WorkoutNotice(val title: String, val text: String, val nextInMs: Long = 1000)

/**
 * Keeps a workout going with the screen off or the phone in a pocket, and shows it as a
 * notification. Each kind of workout has its own small subclass, because Android wants a service
 * of its own for each kind of permission.
 */
abstract class WorkoutNotificationService(
    private val channelId: String,
    private val notificationId: Int,
    private val icon: Int,
    /** The tab to open when the notification is tapped; null opens the app where it was. */
    private val tab: String? = null,
) : Service() {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false

    /** Name of the notification kind in Android's settings. */
    protected abstract val channelName: String
    /** Shown until the first [notice]. */
    protected abstract val startTitle: String
    /** One of ServiceInfo.FOREGROUND_SERVICE_TYPE_*, or 0. */
    protected abstract fun foregroundType(): Int
    /** Called about once a second. Null when the workout is over, which stops the service. */
    protected abstract fun notice(): WorkoutNotice?
    protected open fun onStarted() = Unit

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_LOW))
        // Always call startForeground once after startForegroundService, or Android closes the app.
        val ok = runCatching { ServiceCompat.startForeground(this, notificationId, build(startTitle, tr("Starting")), foregroundType()) }
            .onFailure { Log.w(channelId, "Foreground start refused: ${it.message}") }.isSuccess
        if (!ok || notice() == null) { stopSelf(); return START_NOT_STICKY }
        if (started) return START_NOT_STICKY
        started = true
        onStarted()
        scope.launch {
            while (true) {
                val n = notice() ?: break
                manager.notify(notificationId, build(n.title, n.text))
                delay(n.nextInMs)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(title: String, text: String): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.apply { tab?.let { putExtra(EXTRA_TAB, it) } }
            ?.let { PendingIntent.getActivity(this, notificationId, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open)
            .build()
    }

    protected fun locationType(): Int = if (Build.VERSION.SDK_INT >= 29 && GpsSource.allowed(this)) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
    protected fun specialUseType(): Int = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0

    companion object {
        /** The app's main screen reads this extra to pick a tab. */
        const val EXTRA_TAB = "app.fittrack.app.TAB"

        /**
         * Android 12 and later refuse this from the background; the workout's screen asks again
         * when it becomes visible.
         */
        inline fun <reified S : WorkoutNotificationService> start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, S::class.java)) }
                .onFailure { Log.w(S::class.java.simpleName, "Not started: ${it.message}") }
        }

        inline fun <reified S : WorkoutNotificationService> stop(context: Context) {
            context.stopService(Intent(context, S::class.java))
        }
    }
}
