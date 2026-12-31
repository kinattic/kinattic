package app.fittrack.run.android

import app.fittrack.plugin.tr
import app.fittrack.run.Effort
import app.fittrack.run.Paces
import app.fittrack.run.RunEvent
import app.fittrack.run.StepKind
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.android.VoiceCoach
import kotlin.math.roundToInt

private fun VoiceCoach.stepWords(m: Double?, s: Int?, unit: DistanceUnit): String = when {
    s != null -> duration(s.toDouble())
    m != null && m < 1000 -> tr("{0} metres", m.roundToInt())
    m != null -> distanceWords(m, unit)
    else -> ""
}

/** What to say during a run or [walk] for [e], or null to stay quiet. */
fun VoiceCoach.phrase(e: RunEvent, unit: DistanceUnit, hr: Int?, fiveKTimeS: Double?, walk: Boolean = false): String? = when (e) {
    is RunEvent.SplitDone -> buildString {
        append(distanceWords(e.totalM, unit)).append(". ")
        append(tr("Time {0}. ", duration(e.movingS)))
        e.split.paceSPerKm?.let { append(tr("Split pace {0}. ", paceWords(it, unit))) }
        hr?.let { append(tr("Heart rate {0}.", it)) }
    }
    is RunEvent.StepStarted -> buildString {
        val st = e.step
        if (e.index > 0) append(tr("Step {0} of {1}. ", e.index + 1, e.total))
        append(if (st.kind == StepKind.RUN) tr("Run") else st.kind.label).append(' ')
        append(stepWords(st.distanceM, st.durationS, unit))
        if (st.effort != Effort.WALK && !(st.kind != StepKind.RUN && st.effort == Effort.EASY)) append(tr(", {0} effort", st.effort.label.lowercase()))
        Paces.target(st.effort, fiveKTimeS)?.takeIf { st.kind == StepKind.RUN }?.let { append(tr(", about {0}", paceWords(it, unit))) }
        append('.')
    }
    RunEvent.WorkoutDone -> tr("Workout complete. Nice work. Keep going or finish when you're ready.")
    RunEvent.GoalHalfway -> tr("You're halfway there.")
    RunEvent.GoalReached -> if (walk) tr("Goal reached. Great walk.") else tr("Goal reached. Great run.")
    RunEvent.AutoPaused -> tr("Auto paused")
    RunEvent.AutoResumed -> tr("Resumed")
}
