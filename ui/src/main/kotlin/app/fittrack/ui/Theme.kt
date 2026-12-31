package app.fittrack.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/** A colour in both looks of the app: [light] on white cards, [dark] on charcoal ones. */
@Immutable
data class ColorPair(val light: Color, val dark: Color) {
    /** The one for the look the app has now. Read it while drawing, not once at the start. */
    val current: Color get() = if (FitColors.isDark) dark else light
}

/**
 * One accent per area of the app, so each plugin is recognisable at a glance. The light ones are
 * deeper, so that they can be read as text on white.
 */
object FitAccents {
    val Accent = ColorPair(light = Color(0xFF2B5BE0), dark = Color(0xFF4F7CFF))      // app accent, buttons and selection
    val Energy = ColorPair(light = Color(0xFFB83E14), dark = Color(0xFFFF6B3D))      // burn, workouts
    val Cycling = ColorPair(light = Color(0xFF4350DB), dark = Color(0xFF5B6CFF))
    val Strength = ColorPair(light = Color(0xFFC8234F), dark = Color(0xFFFF4D7E))
    val Nutrition = ColorPair(light = Color(0xFF0B7541), dark = Color(0xFF2FD27A))
    val Weight = ColorPair(light = Color(0xFF0A6C8C), dark = Color(0xFF3CC8F0))
    val Warning = ColorPair(light = Color(0xFF875900), dark = Color(0xFFFFC145))
    val Planner = ColorPair(light = Color(0xFF7436D1), dark = Color(0xFFB07CFF))     // AI planner
    val Vitals = ColorPair(light = Color(0xFF9B1FB0), dark = Color(0xFFE879F9))      // band and watch data: steps, heart rate, sleep
    val Running = ColorPair(light = Color(0xFF44700B), dark = Color(0xFFA3E635))     // runs: a volt green in the dark
    val Muted = ColorPair(light = Color(0xFF5A5A66), dark = Color(0xFFA1A1AA))       // secondary text
}

/**
 * KinAttic palette, in the look the app has now. Dark: a near-black canvas, raised charcoal cards and
 * white type. Light: a pale grey canvas, white cards and near-black type.
 * These are read while drawing, so never keep one in a top-level value; keep the [ColorPair].
 */
object FitColors {
    /** Set by [FitTheme]. */
    var isDark by mutableStateOf(true)
        internal set

    private fun pick(light: Long, dark: Long) = Color(if (isDark) dark else light)

    val Background get() = pick(0xFFF3F3F7, 0xFF0A0A0D)
    val Card get() = pick(0xFFFFFFFF, 0xFF16161B)
    val CardRaised get() = pick(0xFFEBEBF0, 0xFF1F1F26)
    val Outline get() = pick(0xFFD3D3DB, 0xFF2C2C35)
    val TextPrimary get() = pick(0xFF15151B, 0xFFF5F5F7)
    val TextSecondary get() = FitAccents.Muted.current
    /** Text and icons on a button filled with an accent. */
    val OnAccent get() = if (isDark) Color.Black else Color.White

    val Accent get() = FitAccents.Accent.current
    val Energy get() = FitAccents.Energy.current
    val Cycling get() = FitAccents.Cycling.current
    val Strength get() = FitAccents.Strength.current
    val Nutrition get() = FitAccents.Nutrition.current
    val Weight get() = FitAccents.Weight.current
    val Warning get() = FitAccents.Warning.current
    val Planner get() = FitAccents.Planner.current
    val Vitals get() = FitAccents.Vitals.current
    val Running get() = FitAccents.Running.current

    // Gradients carry white text and are the same in both looks. Every end of them is dark enough to read
    // it on: a contrast of 4.5 to 1 or more, see GradientContrastTest.
    fun gradient(color: Color): Brush = color.underWhite().let { Brush.linearGradient(listOf(it, it.shade(0.45f))) }
    /** From an accent into the card, for a highlight that changes colour. On white cards it stays deep, for its white text. */
    fun glow(color: Color): Brush = if (isDark) Brush.linearGradient(listOf(color.copy(alpha = 0.55f), Card)) else gradient(color)
    val CyclingGradient = Brush.linearGradient(listOf(Color(0xFF5B4BEB), Color(0xFF1B64C8)))
    val StrengthGradient = Brush.linearGradient(listOf(Color(0xFFC8234F), Color(0xFFB0470F)))
    val NutritionGradient = Brush.linearGradient(listOf(Color(0xFF0F7A45), Color(0xFF0B6E78)))
    val WeightGradient = Brush.linearGradient(listOf(Color(0xFF0F6E94), Color(0xFF3257D6)))
    val PlannerGradient = Brush.linearGradient(listOf(Color(0xFF7A3FDB), Color(0xFFB22F72)))
    val VitalsGradient = Brush.linearGradient(listOf(Color(0xFFA928BF), Color(0xFF7A1590)))
    val RunningGradient = Brush.linearGradient(listOf(Color(0xFF3F7611), Color(0xFF0B6E62)))
    /** Behind the summary cards, whose text follows the look. */
    val HeroGradient get() = Brush.linearGradient(if (isDark) listOf(Color(0xFF23233A), Color(0xFF15151C)) else listOf(Color(0xFFE3E7FB), Color(0xFFFFFFFF)))
}

/** Darker version of a colour (0 = unchanged, 1 = black). */
fun Color.shade(amount: Float) = Color(red * (1 - amount), green * (1 - amount), blue * (1 - amount), alpha)

/** This colour, made darker until white text can be read on it. */
fun Color.underWhite(): Color {
    var c = this
    while (1.05f / (c.luminance() + 0.05f) < 4.5f) c = c.shade(0.05f)
    return c
}

private val darkScheme = darkColorScheme(
    primary = FitAccents.Accent.dark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF243566),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = FitAccents.Energy.dark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2A2A33),
    onSecondaryContainer = Color(0xFFF5F5F7),
    tertiary = FitAccents.Nutrition.dark,
    background = Color(0xFF0A0A0D),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF0A0A0D),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1F1F26),
    onSurfaceVariant = FitAccents.Muted.dark,
    surfaceContainerLowest = Color(0xFF0A0A0D),
    surfaceContainerLow = Color(0xFF16161B),
    surfaceContainer = Color(0xFF16161B),
    surfaceContainerHigh = Color(0xFF1F1F26),
    surfaceContainerHighest = Color(0xFF16161B),
    outline = Color(0xFF2C2C35),
    outlineVariant = Color(0xFF2C2C35),
    error = Color(0xFFFF5C5C),
)

private val lightScheme = lightColorScheme(
    primary = FitAccents.Accent.light,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF14265C),
    secondary = FitAccents.Energy.light,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE3F8),
    onSecondaryContainer = Color(0xFF15151B),
    tertiary = FitAccents.Nutrition.light,
    background = Color(0xFFF3F3F7),
    onBackground = Color(0xFF15151B),
    surface = Color(0xFFF3F3F7),
    onSurface = Color(0xFF15151B),
    surfaceVariant = Color(0xFFEBEBF0),
    onSurfaceVariant = FitAccents.Muted.light,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFAFAFC),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFF9A9AA8),
    outlineVariant = Color(0xFFD3D3DB),
    error = Color(0xFFC62828),
)

private val base = Typography()
private fun typography(secondary: Color) = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium,
    bodySmall = base.bodySmall.copy(color = secondary),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
)

private val darkType = typography(FitAccents.Muted.dark)
private val lightType = typography(FitAccents.Muted.light)

/** Eyebrow text above headings: small, spaced capitals. */
val EyebrowStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** What the person chose under the cog on Home. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The choice, for every window of the app. Kept and restored by the app. */
object Appearance {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
}

/** True inside a card painted with a deep colour, where text is white in both looks. */
val LocalOnColor = staticCompositionLocalOf { false }

@Composable
fun FitTheme(content: @Composable () -> Unit) {
    val dark = when (Appearance.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // Before anything below reads a colour, so the first frame is right too.
    if (Snapshot.withoutReadObservation { FitColors.isDark } != dark) FitColors.isDark = dark
    MaterialTheme(colorScheme = if (dark) darkScheme else lightScheme, typography = if (dark) darkType else lightType, shapes = shapes) {
        SystemBarIcons()
        CoverScreenAware(content)
    }
}

/** On a card painted with a deep colour: the dark look's text and controls, whatever the app's look. */
@Composable
internal fun OnColor(content: @Composable () -> Unit) = MaterialTheme(colorScheme = darkScheme, typography = darkType, shapes = shapes) {
    CompositionLocalProvider(LocalOnColor provides true, LocalContentColor provides darkScheme.onSurface, content = content)
}

/** Status and navigation bar icons that can be seen on the app's background, in this window or full-screen dialog. */
@Composable
fun SystemBarIcons() {
    val view = LocalView.current
    val activity = LocalActivity.current
    val dark = FitColors.isDark
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: activity?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
