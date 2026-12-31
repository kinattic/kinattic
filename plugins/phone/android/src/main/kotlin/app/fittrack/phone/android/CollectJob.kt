package app.fittrack.phone.android

import app.fittrack.shared.android.pluginScope
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The app that has the plugin, as Android's calls from outside see it. */
interface PhoneHost {
    val phone: PhonePlugin
}

private val Context.phone get() = (applicationContext as? PhoneHost)?.phone?.controllerOrNull

/** On phones that don't write their steps down, Android starts the app for a moment now and then, unseen, to look at the counter. */
class CollectJob : JobService() {
    private val scope = pluginScope(PhonePlugin.ID, Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        val phone = phone ?: return false
        scope.launch {
            withTimeoutOrNull(LONGEST_MS) { phone.collect() }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.cancel()
        return false
    }

    companion object {
        private const val JOB = 1951
        private const val LONGEST_MS = 60_000L

        fun schedule(context: Context, everyMs: Long) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            if (jobs.getPendingJob(JOB)?.intervalMillis == everyMs) return
            jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, CollectJob::class.java)).setPeriodic(everyMs).setPersisted(true).build())
        }

        fun cancel(context: Context) { context.getSystemService(JobScheduler::class.java)?.cancel(JOB) }
    }
}

/** After an update nobody has opened the app yet: counting goes on all the same. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val phone = context.phone ?: return
        val pending = goAsync()
        pluginScope(PhonePlugin.ID, Dispatchers.Default).launch {
            try { withTimeoutOrNull(8_000) { phone.collect() } } finally { pending?.finish() }
        }
    }
}
