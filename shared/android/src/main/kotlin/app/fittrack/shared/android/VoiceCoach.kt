package app.fittrack.shared.android

import app.fittrack.plugin.tr

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.fittrack.shared.DistanceUnit
import app.fittrack.plugin.I18n
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Spoken feedback during a workout: the engine, and how to say times, paces and distances. The
 * sports choose what to say. Uses the phone's text to speech engine (works offline)
 * and ducks music while speaking.
 */
class VoiceCoach(private val context: Context) {
    private var ready = false
    private val pending = ArrayList<String>()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()

    private val tts: TextToSpeech by lazy {
        TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts.setAudioAttributes(attributes)
                runCatching { tts.language = I18n.locale }
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) { audio?.abandonAudioFocusRequest(focus) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) { audio?.abandonAudioFocusRequest(focus) }
                })
                pending.forEach { speak(it) }
            }
            pending.clear()
        }
    }

    fun say(text: String) {
        if (!ready) { pending += text; tts; return }
        speak(text)
    }

    private fun speak(text: String) {
        audio?.requestAudioFocus(focus)
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "fittrack-${text.hashCode()}-${System.nanoTime()}")
    }

    fun duration(seconds: Double): String {
        val s = seconds.roundToInt()
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return buildList {
            if (h > 0) add(if (h > 1) tr("{0} hours", h) else tr("1 hour"))
            if (m > 0) add(if (m > 1) tr("{0} minutes", m) else tr("1 minute"))
            if (sec > 0 && h == 0) add(if (sec > 1) tr("{0} seconds", sec) else tr("1 second"))
        }.ifEmpty { listOf(tr("0 seconds")) }.joinToString(" ")
    }

    fun paceWords(sPerKm: Double, unit: DistanceUnit): String {
        val s = (sPerKm * unit.meters / 1000).roundToInt()
        val per = if (unit == DistanceUnit.KM) tr("per kilometre") else tr("per mile")
        return if (s % 60 == 0) tr("{0} minutes {1}", s / 60, per) else "${s / 60} ${"%02d".format(s % 60)} $per"
    }

    fun distanceWords(m: Double, unit: DistanceUnit): String {
        val v = m / unit.meters
        val n = (if (v >= 10) "%.1f".format(Locale.ROOT, v) else "%.2f".format(Locale.ROOT, v)).trimEnd('0').trimEnd('.')
        val km = unit == DistanceUnit.KM
        return when {
            n == "1" -> if (km) tr("1 kilometre") else tr("1 mile")
            else -> if (km) tr("{0} kilometres", n) else tr("{0} miles", n)
        }
    }
}
