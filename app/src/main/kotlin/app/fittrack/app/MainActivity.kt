package app.fittrack.app

import app.fittrack.ui.LocalPageOrders
import app.fittrack.app.map.MapLibreRoute
import androidx.compose.runtime.remember
import app.fittrack.ui.LocalRouteMap
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.content.IntentCompat
import app.fittrack.app.shell.AppShell
import app.fittrack.app.shell.Requests
import app.fittrack.plugin.I18n
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.ui.FitTheme
import app.fittrack.ui.LocalOnlineVoice
import app.fittrack.ui.LocalShareContent
import java.util.Locale

/** The app's window: what the system asks of it goes to [AppShell], which draws everything. */
class MainActivity : ComponentActivity() {
    private val app get() = application as FitTrackApp
    private val requests = Requests()

    /** True once the activity has been in the background, so the next start counts as reopening the app. */
    private var wasStopped = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android resets the JVM default locale to the phone's when the activity starts; put the app language back.
        Locale.setDefault(I18n.locale)
        requests.tab.value = tabFrom(intent)
        if (requests.tab.value == null) requests.plugin.value = app.ongoingSport()
        // Not again after a rotation or when reopened from the recent apps list.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) requests.file.value = fileFrom(intent)

        val files = FileSharing(this)
        setContent {
            FitTheme {
                val maps by app.streetMaps.on.collectAsStateWithLifecycle()
                val mapView = remember { MapLibreRoute(app.streetMaps.satellite, app.streetMaps::setSatellite) }
                val routeMap = if (maps) mapView else null
                CompositionLocalProvider(
                    LocalShareContent provides files::content,
                    LocalPageOrders provides app.pageOrders,
                    LocalOnlineVoice provides app.planner.onlineVoice,
                    LocalRouteMap provides routeMap,
                ) { AppShell(app, requests) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        fileFrom(intent)?.let { requests.file.value = it; return }
        // Opened again from the launcher (or the cover screen): go back to a workout in progress.
        requests.tab.value = tabFrom(intent) ?: app.ongoingTab()
        if (requests.tab.value == null) requests.plugin.value = app.ongoingSport()
    }

    override fun onStart() {
        super.onStart()
        if (wasStopped && requests.tab.value == null) requests.tab.value = app.ongoingTab()
        wasStopped = false
        app.setForeground(true)
    }

    override fun onStop() {
        wasStopped = true
        app.setForeground(false)
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Locale.setDefault(I18n.locale)
    }

    /** The tab a widget or a workout's notification asks for. */
    private fun tabFrom(intent: Intent?): Tab? =
        intent?.getStringExtra(WorkoutNotificationService.EXTRA_TAB)?.let { name -> Tab.entries.firstOrNull { it.name == name } }

    private fun fileFrom(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }?.takeIf { it.scheme == "content" }
}
