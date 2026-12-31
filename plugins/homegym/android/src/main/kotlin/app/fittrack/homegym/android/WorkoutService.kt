package app.fittrack.homegym.android

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.fittrack.plugin.tr
import app.fittrack.shared.Format
import app.fittrack.shared.android.WorkoutNotice
import app.fittrack.shared.android.WorkoutNotificationService

/**
 * The gym workout in progress: elapsed time and rest countdown, short beeps for the last 3 seconds
 * of a rest and a longer beep plus vibration when it ends, also with the screen off.
 */
class WorkoutService : WorkoutNotificationService("gym_workout", 1827, android.R.drawable.ic_menu_recent_history) {
    private var tones: ToneGenerator? = null
    private var alertedRestEnd = 0L
    /** "endMs:secondsLeft" of the last countdown beep, so each second beeps once. */
    private var lastPip = ""

    override val channelName get() = tr("Workout in progress")
    override val startTitle get() = tr("Workout")
    override fun foregroundType() = specialUseType()

    // Media stream: heard over music and through headphones, and not silenced by notification
    // mute or Do Not Disturb the way the notification stream is.
    override fun onStarted() { tones = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }.getOrNull() }

    override fun notice(): WorkoutNotice? {
        val controller = (application as? HomeGymHost)?.homeGym?.controller ?: return null
        val w = controller.active.value ?: return null
        val now = controller.now()
        val rest = w.rest
        val resting = rest?.takeIf { !it.isOver(now) }
        val sound = controller.settings.value.restSound
        if (resting != null) {
            val left = resting.remainingS(now)
            val key = "${resting.endMs}:$left"
            if (left in 1..COUNTDOWN_S && key != lastPip && resting.durationS > COUNTDOWN_S) {
                lastPip = key
                if (sound) tones?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            }
        } else if (rest != null && rest.endMs != alertedRestEnd) {
            alertedRestEnd = rest.endMs
            // Only alert for rests that just ended, not ones that ended while the app was dead.
            if (now - rest.endMs < 10_000) restOver(sound)
        }
        val text = buildString {
            append(Format.clock(w.elapsedS(now)))
            append(tr(" · {0}/{1} sets", w.doneSets, w.totalSets))
            if (resting != null) append(tr(" · rest {0}", Format.clock(resting.remainingS(now))))
        }
        // Wake on the rest's own second boundaries so the beeps line up with the countdown shown.
        val restPhase = resting?.let { ((it.endMs - now) % 1000).let { d -> if (d < 50) d + 1000 else d } }
        return WorkoutNotice(w.name, text, restPhase ?: (1000 - now % 1000))
    }

    private fun restOver(sound: Boolean) {
        if (sound) tones?.startTone(ToneGenerator.TONE_PROP_BEEP2, 700)
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
    }

    override fun onDestroy() {
        tones?.release()
        super.onDestroy()
    }

    private companion object { const val COUNTDOWN_S = 3L }
}
