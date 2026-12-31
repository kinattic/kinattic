package app.fittrack.app

import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.File
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Writes down every error that escapes from a background coroutine. A test that comes later fails with
 * UncaughtExceptionsBeforeTest and does not say what it was; in the app it would close it. Coroutines finds this
 * class through META-INF/services.
 */
class UncaughtErrors : AbstractCoroutineContextElement(CoroutineExceptionHandler), CoroutineExceptionHandler {
    override fun handleException(context: CoroutineContext, exception: Throwable) {
        val file = File(System.getProperty("uncaughtErrors") ?: return)
        synchronized(UncaughtErrors::class.java) { file.apply { parentFile?.mkdirs() }.appendText("$context\n${exception.stackTraceToString()}\n") }
    }
}
