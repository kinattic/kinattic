package app.fittrack.shared.android

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.CoroutineContext

/**
 * Where a plugin that is part of the app runs its background work. A job that fails stops that plugin, not the app:
 * see [PluginFailures]. Plugins start no coroutine scope of their own (PluginIsolationTest).
 */
fun pluginScope(pluginId: String, context: CoroutineContext): CoroutineScope =
    CoroutineScope(SupervisorJob() + context + PluginFailures.handler(pluginId))

/** What happens when background work of a plugin fails. */
object PluginFailures {
    /**
     * Set by the app when it starts: it logs the error and takes the plugin out of use until the app starts again,
     * as for a plugin that could not start. Until it is set, an error goes where it always went, to the thread.
     */
    @Volatile var onFailure: ((pluginId: String, error: Throwable) -> Unit)? = null

    fun handler(pluginId: String) = CoroutineExceptionHandler { _, e ->
        val report = onFailure
        if (report != null) report(pluginId, e)
        else Thread.currentThread().let { t -> t.uncaughtExceptionHandler?.uncaughtException(t, e) ?: throw e }
    }
}
