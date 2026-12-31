package app.fittrack.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal sealed interface VoicePhase {
    data object Idle : VoicePhase
    data object Starting : VoicePhase
    /** [words] is the sentence being spoken, not yet in the box; always empty while recording for [online]. */
    data class Listening(val words: String = "", val level: Float = 0f, val online: Boolean = false) : VoicePhase
    /** Stopped; the last words are on their way. */
    data class Writing(val online: Boolean) : VoicePhase
    data class OfferDownload(val tag: String) : VoicePhase
    data class Downloading(val percent: Int?) : VoicePhase
    data class Note(val text: String, val isError: Boolean = true, val openAppSettings: Boolean = false) : VoicePhase
}

/**
 * Voice input for one text box. By default Android's on-device recognizer writes the words, so no
 * sound leaves the phone; a phone without one gets a message, never a silent switch to an online
 * service. With [OnlineVoice.on] the speech is recorded and sent there instead.
 *
 * Use it with [rememberVoiceInput], [VoiceInputButton] and [VoiceInputStatus]. Main thread only.
 */
@Stable
class VoiceInput internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val online: () -> OnlineVoice?,
    private val onWords: (String) -> Unit,
) {
    internal var phase by mutableStateOf<VoicePhase>(VoicePhase.Idle)
        private set
    internal var enabled by mutableStateOf(true)
    /** Who gets the recording being made. */
    internal var service = ""
        private set
    internal var askPermission: () -> Unit = {}

    internal val active: Boolean get() = phase is VoicePhase.Starting || phase is VoicePhase.Listening || phase is VoicePhase.Writing

    private var recognizer: SpeechRecognizer? = null
    private var recorder: MediaRecorder? = null
    private var recording: File? = null
    private var startedAt = 0L
    /** The time limit, the wait for a slow recognizer, or the online request: whatever is pending now. */
    private var job: Job? = null
    private var limit: Job? = null
    private var tag = ""
    private var heard = false
    /** What the recognizer has heard of the current sentence, for when it ends without a final answer. */
    private var pending = ""
    private var stopping = false
    private var triedCommonTag = false
    private var busyRetries = 0

    /** The microphone button. */
    internal fun toggle() {
        when (phase) {
            is VoicePhase.Listening -> stop()
            is VoicePhase.Starting, is VoicePhase.Writing -> cancel()
            else -> if (hasPermission()) start() else askPermission()
        }
    }

    internal fun permissionAnswered(granted: Boolean) {
        if (granted) start()
        else phase = VoicePhase.Note(tr("KinAttic needs the microphone permission to hear you."), openAppSettings = true)
    }

    private fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        release()
        heard = false
        pending = ""
        stopping = false
        triedCommonTag = false
        busyRetries = 0
        if (online()?.on?.value == true) startRecording() else startPhone()
    }

    /** Ends the dictation and keeps what was said. */
    private fun stop() {
        limit?.cancel()
        if (recorder != null) return finishRecording()
        stopping = true
        phase = VoicePhase.Writing(online = false)
        recognizer?.stopListening()
        // Some recognizers never answer; the words shown so far are then the result.
        job = scope.launch { delay(ANSWER_WAIT_MS); finish(pending) }
    }

    /** Ends the dictation without waiting for anything; [keepWords] saves the sentence being spoken. */
    internal fun cancel(keepWords: Boolean = false) {
        release()
        if (keepWords) take(pending)
        phase = VoicePhase.Idle
    }

    internal fun release() {
        job?.cancel(); job = null
        limit?.cancel(); limit = null
        recognizer?.let { r -> runCatching { r.setRecognitionListener(null) }; runCatching { r.cancel() }; runCatching { r.destroy() } }
        recognizer = null
        recorder?.let { r -> runCatching { r.stop() }; r.release() }
        recorder = null
        recording?.delete()
        recording = null
    }

    private fun take(words: String) {
        if (words.isNotBlank()) { heard = true; onWords(words.trim()) }
    }

    private fun finish(lastWords: String = "") {
        take(lastWords)
        release()
        phase = if (heard) VoicePhase.Idle else VoicePhase.Note(tr("Nothing was heard. Tap the microphone and try again."), isError = false)
    }

    private fun fail(message: String) {
        release()
        phase = VoicePhase.Note(message)
    }

    private fun startLimit() {
        limit = scope.launch { delay(MAX_SECONDS * 1000L); if (phase is VoicePhase.Listening) stop() }
    }

    // --- On the phone -----------------------------------------------------------

    private fun startPhone() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return fail(noRecognizer())
        val r = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() ?: return fail(noRecognizer())
        recognizer = r
        r.setRecognitionListener(Listener(r))
        phase = VoicePhase.Starting
        tag = I18n.locale.toLanguageTag()
        startLimit()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) checkLanguage(r) else listen()
    }

    private fun noRecognizer() = tr("This phone has no offline speech recognition for apps. Use the microphone on your keyboard, or switch on your AI provider for voice input in Assistant settings.")

    private fun languageName(tag: String) = java.util.Locale.forLanguageTag(tag.replace('_', '-')).getDisplayLanguage(I18n.locale)

    private fun intent(tag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun checkLanguage(r: SpeechRecognizer) {
        fun current() = recognizer === r && phase is VoicePhase.Starting && job?.isActive == true
        fun go() { job?.cancel(); listen() }
        job = scope.launch { delay(ANSWER_WAIT_MS); if (recognizer === r) listen() }
        val answer = object : RecognitionSupportCallback {
            override fun onSupportResult(s: RecognitionSupport) {
                if (!current()) return
                when (val p = VoiceLanguage.pick(I18n.locale, s.installedOnDeviceLanguages, s.pendingOnDeviceLanguages, s.supportedOnDeviceLanguages)) {
                    is VoiceLanguage.Pick.Ready -> { tag = p.tag; go() }
                    is VoiceLanguage.Pick.Download -> offerDownload(p.tag)
                    is VoiceLanguage.Pick.Pending -> {
                        release()
                        phase = VoicePhase.Note(tr("Android is still downloading {0} for speech. Try again in a few minutes.", languageName(p.tag)), isError = false)
                    }
                    VoiceLanguage.Pick.Unsupported -> fail(languageMissing())
                    VoiceLanguage.Pick.Unknown -> go()
                }
            }
            override fun onError(error: Int) { if (current()) go() }
        }
        runCatching { r.checkRecognitionSupport(intent(tag), ContextCompat.getMainExecutor(context), answer) }.onFailure { go() }
    }

    private fun languageMissing() = tr("This phone's speech recognition does not know {0}. Use the microphone on your keyboard, or switch on your AI provider for voice input in Assistant settings.", languageName(tag))

    private fun listen() {
        runCatching { recognizer?.startListening(intent(tag)) }.onFailure { fail(tr("Speech recognition stopped. Try again.")) }
    }

    private fun offerDownload(tag: String) {
        release()
        phase = VoicePhase.OfferDownload(tag)
    }

    /** Asks Android for the language pack; it may show its own question first. */
    internal fun download() {
        val tag = (phase as? VoicePhase.OfferDownload)?.tag ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val scheduled = VoicePhase.Note(tr("Android downloads {0} for speech in the background. Try the microphone again in a few minutes.", languageName(tag)), isError = false)
        val failed = tr("The language could not be downloaded. Check your connection and try again.")
        val r = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() ?: return fail(noRecognizer())
        recognizer = r
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // No news about the download on Android 13. The recognizer stays open, or the request could be lost with it.
            runCatching { r.triggerModelDownload(intent(tag)) }.onSuccess { phase = scheduled }.onFailure { fail(failed) }
            return
        }
        phase = VoicePhase.Downloading(null)
        fun end(note: VoicePhase) { if (recognizer === r) { release(); phase = note } }
        runCatching {
            r.triggerModelDownload(intent(tag), ContextCompat.getMainExecutor(context), object : ModelDownloadListener {
                override fun onProgress(completedPercent: Int) { if (recognizer === r) phase = VoicePhase.Downloading(completedPercent) }
                override fun onSuccess() = end(VoicePhase.Note(tr("Ready. Tap the microphone and speak."), isError = false))
                override fun onScheduled() = end(scheduled)
                override fun onError(error: Int) = end(VoicePhase.Note(failed))
            })
        }.onFailure { fail(failed) }
    }

    private inner class Listener(private val owner: SpeechRecognizer) : RecognitionListener {
        private val current get() = recognizer === owner

        override fun onReadyForSpeech(params: Bundle?) {
            if (current && !stopping) phase = VoicePhase.Listening()
        }

        override fun onRmsChanged(rmsdB: Float) {
            val p = phase
            // Recognizers report roughly -2 to 10.
            if (current && p is VoicePhase.Listening) phase = p.copy(level = ((rmsdB + 2) / 12).coerceIn(0f, 1f))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val p = phase
            val words = words(partialResults)
            if (!current || words.isBlank()) return
            pending = words
            if (p is VoicePhase.Listening) phase = p.copy(words = words)
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            val words = words(results).ifBlank { pending }
            if (stopping) return finish(words)
            take(words)
            pending = ""
            busyRetries = 0
            // A recognizer ends at every pause; go on until the person taps the button or falls silent.
            phase = VoicePhase.Listening()
            listen()
        }

        override fun onError(error: Int) {
            if (!current) return
            val words = pending
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(words)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { release(); permissionAnswered(false) }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    val common = VoiceLanguage.common(I18n.locale)
                    if (!triedCommonTag && tag != common) {
                        triedCommonTag = true
                        tag = common
                        listen()
                    } else if (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) offerDownload(tag)
                    else fail(languageMissing())
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> when {
                    stopping -> finish(words)
                    busyRetries++ < 3 -> { job?.cancel(); job = scope.launch { delay(300); listen() } }
                    else -> fail(tr("The microphone is in use by another app. Try again."))
                }
                SpeechRecognizer.ERROR_AUDIO -> { take(words); fail(tr("The microphone is in use by another app. Try again.")) }
                else -> if (stopping) finish(words) else { take(words); fail(tr("Speech recognition stopped. Try again.")) }
            }
        }

        private fun words(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    // --- Online -------------------------------------------------------------------

    private fun startRecording() {
        service = online()?.service.orEmpty()
        val file = File(context.cacheDir, "voice-note.m4a")
        recording = file
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        recorder = r
        try {
            r.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(16_000)
            r.setAudioEncodingBitRate(32_000)
            r.setOutputFile(file.path)
            r.prepare()
            r.start()
        } catch (_: Exception) {
            return fail(tr("The microphone is in use by another app. Try again."))
        }
        startedAt = SystemClock.elapsedRealtime()
        phase = VoicePhase.Listening(online = true)
        startLimit()
        job = scope.launch {
            while (true) {
                delay(100)
                val loud = runCatching { r.maxAmplitude }.getOrDefault(0)
                (phase as? VoicePhase.Listening)?.let { phase = it.copy(level = (loud / 12_000f).coerceIn(0f, 1f)) }
            }
        }
    }

    private fun finishRecording() {
        job?.cancel()
        val r = recorder ?: return
        val file = recording ?: return
        val seconds = (SystemClock.elapsedRealtime() - startedAt) / 1000.0
        // Throws when nothing was recorded yet (a double tap).
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        recorder = null
        val service = online()
        if (!ok || service == null) return finish()
        phase = VoicePhase.Writing(online = true)
        job = scope.launch {
            val audio = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrDefault(ByteArray(0)).also { file.delete() } }
            if (audio.isEmpty()) return@launch finish()
            when (val result = service.write(audio, "audio/m4a", seconds)) {
                is OnlineVoice.Result.Text -> finish(result.text)
                is OnlineVoice.Result.Failed -> fail(result.message)
            }
        }
    }

    internal companion object {
        /** One dictation, on the phone or online. */
        const val MAX_SECONDS = 120
        const val ANSWER_WAIT_MS = 3_000L
    }
}

/**
 * Voice input for a text box holding [text]. What is said goes after the text already there, and
 * nothing is sent to an AI until the person asks for it. Turning [enabled] off ends the dictation,
 * and so does leaving the screen.
 */
@Composable
fun rememberVoiceInput(text: String, onChange: (String) -> Unit, enabled: Boolean = true): VoiceInput {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val online by rememberUpdatedState(LocalOnlineVoice.current)
    // Sentences can arrive faster than the screen redraws, so [latest] runs ahead of [text].
    val latest = remember { arrayOf(text) }
    latest[0] = text
    val change by rememberUpdatedState(onChange)
    val voice = remember { VoiceInput(context, scope, { online }) { words -> latest[0] = addSpoken(latest[0], words); change(latest[0]) } }
    voice.enabled = enabled
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { voice.permissionAnswered(it) }
    voice.askPermission = { permission.launch(Manifest.permission.RECORD_AUDIO) }

    LaunchedEffect(enabled) { if (!enabled && voice.active) voice.cancel() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (voice.active) voice.cancel(keepWords = true) }
    DisposableEffect(voice) { onDispose { voice.release() } }
    // The screen going dark would end the dictation.
    val view = LocalView.current
    val active = voice.active
    DisposableEffect(active) {
        val before = view.keepScreenOn
        if (active) view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    return voice
}

/** The microphone, for the text box's trailing icon. */
@Composable
fun VoiceInputButton(voice: VoiceInput) {
    val on = voice.active
    IconButton(onClick = voice::toggle, enabled = voice.enabled) {
        Icon(
            FitIcons.Microphone, contentDescription = if (on) tr("Stop voice input") else tr("Speak instead of typing"),
            tint = if (on) FitColors.Planner else FitColors.TextSecondary,
        )
    }
}

/** What the microphone is doing, under the text box. Empty while it is off. */
@Composable
fun VoiceInputStatus(voice: VoiceInput) {
    val context = LocalContext.current
    val small = MaterialTheme.typography.bodySmall
    when (val p = voice.phase) {
        VoicePhase.Idle -> Unit
        VoicePhase.Starting -> Busy(tr("Starting the microphone…"))
        is VoicePhase.Listening -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (p.online) tr("Recording for {0}. Tap the microphone when you are done.", voice.service) else tr("Listening. Tap the microphone when you are done."),
                style = small, color = FitColors.Planner,
            )
            BarProgress(p.level, FitColors.Planner, height = 4.dp)
            if (p.words.isNotBlank()) Text(p.words, style = MaterialTheme.typography.bodyMedium, color = FitColors.TextPrimary)
        }
        is VoicePhase.Writing -> Busy(if (p.online) tr("{0} is writing it down…", voice.service) else tr("Writing it down…"))
        is VoicePhase.OfferDownload -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("To understand {0} offline, Android needs to download its speech language once.", java.util.Locale.forLanguageTag(p.tag.replace('_', '-')).getDisplayLanguage(I18n.locale)),
                Modifier.weight(1f), style = small, color = FitColors.TextSecondary,
            )
            TextButton(onClick = voice::download) { Text(tr("Download")) }
        }
        is VoicePhase.Downloading -> Busy(p.percent?.let { tr("Downloading the speech language… {0}%", it) } ?: tr("Downloading the speech language…"))
        is VoicePhase.Note -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(p.text, Modifier.weight(1f), style = small, color = if (p.isError) MaterialTheme.colorScheme.error else FitColors.TextSecondary)
            if (p.openAppSettings) TextButton(onClick = {
                val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                runCatching { context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text(tr("Open settings")) }
        }
    }
}

@Composable
private fun Busy(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(16.dp), color = FitColors.Planner, strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
    }
}
