package app.fittrack.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's logo: a leaning K, a solid upright and three speed lines that fade back. The same shape as the
 * launcher icon (res/drawable/ic_launcher_foreground.xml), drawn here in a box of [W] by [H] units.
 */
@Composable
fun AppLogo(height: Dp = 24.dp, modifier: Modifier = Modifier) {
    val dark = FitColors.isDark
    val ink = if (dark) Color.White else Color(0xFF0E0E12)
    val lines = Brush.linearGradient(
        if (dark) listOf(Color(0xFF4F7CFF), Color(0xFF3CC8F0)) else listOf(Color(0xFF2B5BE0), Color(0xFF0AA6D6)),
        start = Offset(23.19f, 0f), end = Offset(53.71f, H),
    )
    Canvas(modifier.height(height).width(height * (W / H))) {
        scale(size.height / H, pivot = Offset.Zero) {
            drawPath(UPRIGHT, ink)
            CHEVRONS.forEachIndexed { k, p -> drawPath(p, lines, alpha = 1f - k * 0.28f) }
        }
    }
}

/** The logo with the app's name next to it, as at the top of Home. */
@Composable
fun AppBrand(name: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AppLogo(22.dp)
        Spacer(Modifier.width(10.dp))
        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = FitColors.TextPrimary)
    }
}

private const val W = 64.193f
private const val H = 54f

private val UPRIGHT = Path().apply {
    moveTo(14.193f, 0f); lineTo(21.193f, 0f); cubicTo(22.849f, 0f, 23.907f, 1.343f, 23.555f, 3f)
    lineTo(13.352f, 51f); cubicTo(13f, 52.657f, 11.371f, 54f, 9.715f, 54f); lineTo(2.715f, 54f)
    cubicTo(1.058f, 54f, 0f, 52.657f, 0.352f, 51f); lineTo(10.555f, 3f); cubicTo(10.907f, 1.343f, 12.536f, 0f, 14.193f, 0f); close()
}

/** One chevron per line, 5.533 units apart. */
private val CHEVRONS = List(3) { k ->
    val o = k * 5.533f
    Path().apply {
        moveTo(49.193f + o, 0f); lineTo(53.126f + o, 0f); lineTo(24.387f + o, 27f)
        lineTo(41.648f + o, 54f); lineTo(37.715f + o, 54f); lineTo(20.454f + o, 27f); close()
    }
}
