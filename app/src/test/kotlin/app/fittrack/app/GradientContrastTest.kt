package app.fittrack.app

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.fittrack.smarttrainer.android.ui.WorkoutKind
import app.fittrack.ui.FitAccents
import app.fittrack.ui.FitColors
import org.junit.Assert.assertEquals
import org.junit.Test

/** The big colored cards carry white text, which has to stay readable from one end to the other. */
class GradientContrastTest {
    private fun ends(b: Brush): List<Color> = b.javaClass.getDeclaredField("colors").run { isAccessible = true; (get(b) as List<*>).map { it as Color } }
    private fun Color.underWhite() = 1.05 / (luminance() + 0.05)

    @Test fun `white can be read on every card color`() {
        val cards = mapOf(
            "cycling" to FitColors.CyclingGradient, "strength" to FitColors.StrengthGradient, "food" to FitColors.NutritionGradient, "weight" to FitColors.WeightGradient,
            "assistant" to FitColors.PlannerGradient, "vitals" to FitColors.VitalsGradient, "run" to FitColors.RunningGradient,
        ) + WorkoutKind.entries.associate { it.name to Brush.linearGradient(it.gradient) } +
            // Any color an installed plugin may bring, the brightest ones included.
            listOf(FitAccents.Nutrition.dark, FitAccents.Running.dark, FitAccents.Energy.dark, Color.Yellow, Color.White).associate { "own $it" to FitColors.gradient(it) }
        assertEquals(emptyMap<String, Double>(), cards.mapValues { (_, b) -> ends(b).minOf { it.underWhite() } }.filterValues { it < 4.5 })
    }
}
