package app.fittrack.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.StateFlow

/** Writes out speech over the internet, for people who chose that over the phone's own recognition. */
interface OnlineVoice {
    /** True only while the person has it switched on and it can work; otherwise speech stays on the phone. */
    val on: StateFlow<Boolean>

    /** Who gets the recordings now, e.g. "OpenRouter". */
    val service: String

    /** Suspends until the text arrives. Never throws for provider or network errors. */
    suspend fun write(audio: ByteArray, mimeType: String, seconds: Double): Result

    sealed interface Result {
        /** [text] is blank when nobody spoke. */
        data class Text(val text: String) : Result
        data class Failed(val message: String) : Result
    }
}

/** The app's [OnlineVoice]; null means voice input always uses the phone. */
val LocalOnlineVoice = staticCompositionLocalOf<OnlineVoice?> { null }
