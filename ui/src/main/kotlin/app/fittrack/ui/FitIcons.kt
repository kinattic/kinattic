package app.fittrack.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Simple line icons on a 24 x 24 grid, drawn here so the app needs no icon library. */
object FitIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block,
        )
    }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        close()
    }

    val Home = icon("home") {
        moveTo(3f, 11f); lineTo(12f, 3.5f); lineTo(21f, 11f)
        moveTo(5.5f, 9.5f); lineTo(5.5f, 20f); lineTo(18.5f, 20f); lineTo(18.5f, 9.5f)
        moveTo(10f, 20f); lineTo(10f, 14f); lineTo(14f, 14f); lineTo(14f, 20f)
    }

    val Bike = icon("bike") {
        circle(5.5f, 16.5f, 3.5f)
        circle(18.5f, 16.5f, 3.5f)
        moveTo(5.5f, 16.5f); lineTo(9f, 9f); lineTo(15.5f, 9f); lineTo(18.5f, 16.5f)
        moveTo(9f, 9f); lineTo(12f, 16.5f); lineTo(15.5f, 9f)
        moveTo(14f, 5.5f); lineTo(16.5f, 5.5f); lineTo(15.5f, 9f)
        moveTo(7.5f, 7f); lineTo(10.5f, 7f)
    }

    val Dumbbell = icon("dumbbell") {
        moveTo(7f, 12f); lineTo(17f, 12f)
        moveTo(5f, 7.5f); lineTo(5f, 16.5f); lineTo(7.5f, 16.5f); lineTo(7.5f, 7.5f); close()
        moveTo(16.5f, 7.5f); lineTo(16.5f, 16.5f); lineTo(19f, 16.5f); lineTo(19f, 7.5f); close()
        moveTo(2.5f, 10f); lineTo(2.5f, 14f)
        moveTo(21.5f, 10f); lineTo(21.5f, 14f)
    }

    val Food = icon("food") {
        moveTo(12f, 7.5f)
        curveTo(9f, 5.5f, 4.5f, 6.5f, 4.5f, 11.5f)
        curveTo(4.5f, 16.5f, 8f, 21f, 10.5f, 20.5f)
        curveTo(11.5f, 20.3f, 12.5f, 20.3f, 13.5f, 20.5f)
        curveTo(16f, 21f, 19.5f, 16.5f, 19.5f, 11.5f)
        curveTo(19.5f, 6.5f, 15f, 5.5f, 12f, 7.5f)
        close()
        moveTo(12f, 7.5f); curveTo(12f, 5.5f, 13f, 3.5f, 15f, 3f)
    }

    val Flame = icon("flame") {
        moveTo(12f, 21f)
        curveTo(8f, 21f, 5.5f, 18f, 5.5f, 14.5f)
        curveTo(5.5f, 10.5f, 9f, 8.5f, 9.5f, 4f)
        curveTo(12.5f, 6f, 13.5f, 8.5f, 13.5f, 11f)
        curveTo(14.5f, 10f, 15f, 9f, 15f, 8f)
        curveTo(17f, 9.5f, 18.5f, 12f, 18.5f, 14.5f)
        curveTo(18.5f, 18f, 16f, 21f, 12f, 21f)
        close()
    }

    /** Two-pan balance scale. */
    val Scale = icon("scale") {
        // Post on a base, beam across the top with a small knob.
        moveTo(12f, 5f); lineTo(12f, 20f)
        moveTo(8f, 20f); lineTo(16f, 20f)
        moveTo(5f, 7f); lineTo(19f, 7f)
        circle(12f, 4.2f, 0.9f)
        // Left pan on two hangers.
        moveTo(5f, 7f); lineTo(2.5f, 13.5f)
        moveTo(5f, 7f); lineTo(7.5f, 13.5f)
        moveTo(2f, 13.5f); lineTo(8f, 13.5f)
        arcTo(3f, 3f, 0f, false, true, 2f, 13.5f)
        // Right pan.
        moveTo(19f, 7f); lineTo(16.5f, 13.5f)
        moveTo(19f, 7f); lineTo(21.5f, 13.5f)
        moveTo(16f, 13.5f); lineTo(22f, 13.5f)
        arcTo(3f, 3f, 0f, false, true, 16f, 13.5f)
    }

    val Heart = icon("heart") {
        moveTo(12f, 20f)
        curveTo(6f, 15.5f, 3f, 12.5f, 3f, 8.5f)
        curveTo(3f, 6f, 5f, 4f, 7.5f, 4f)
        curveTo(9.5f, 4f, 11f, 5f, 12f, 6.5f)
        curveTo(13f, 5f, 14.5f, 4f, 16.5f, 4f)
        curveTo(19f, 4f, 21f, 6f, 21f, 8.5f)
        curveTo(21f, 12.5f, 18f, 15.5f, 12f, 20f)
        close()
    }

    val Bolt = icon("bolt") {
        moveTo(13f, 2.5f); lineTo(5f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21.5f); lineTo(19f, 10.5f); lineTo(12.5f, 10.5f); close()
    }

    val Moon = icon("moon") {
        moveTo(20f, 14.5f)
        curveTo(18.8f, 18.3f, 15.3f, 21f, 11.2f, 21f)
        curveTo(6.1f, 21f, 2f, 16.9f, 2f, 11.8f)
        curveTo(2f, 7.7f, 4.7f, 4.2f, 8.5f, 3f)
        curveTo(7.6f, 8.8f, 13.2f, 15.4f, 20f, 14.5f)
        close()
    }

    /** Two footprints, for steps. */
    val Steps = icon("steps") {
        moveTo(7f, 3.5f); curveTo(4.5f, 3.5f, 4f, 7f, 4.5f, 10f); lineTo(5f, 13f); lineTo(9f, 12.5f); lineTo(9.5f, 8f); curveTo(9.8f, 5.5f, 9f, 3.5f, 7f, 3.5f); close()
        moveTo(5.3f, 15.5f); lineTo(9f, 15f); lineTo(9.2f, 17f); curveTo(9.3f, 18.5f, 8.5f, 19.5f, 7.3f, 19.5f); curveTo(6.2f, 19.5f, 5.5f, 18.5f, 5.3f, 15.5f); close()
        moveTo(17f, 6.5f); curveTo(19.5f, 6.5f, 20f, 10f, 19.5f, 13f); lineTo(19f, 16f); lineTo(15f, 15.5f); lineTo(14.5f, 11f); curveTo(14.2f, 8.5f, 15f, 6.5f, 17f, 6.5f); close()
        moveTo(18.7f, 18.5f); lineTo(15f, 18f); lineTo(14.8f, 20f); curveTo(14.7f, 21.5f, 15.5f, 22.2f, 16.7f, 22.2f); curveTo(17.8f, 22.2f, 18.5f, 21.5f, 18.7f, 18.5f); close()
    }

    /** A watch face, for wearables. */
    val Watch = icon("watch") {
        moveTo(8f, 6f); lineTo(16f, 6f); lineTo(16f, 18f); lineTo(8f, 18f); close()
        moveTo(9f, 6f); lineTo(9.5f, 2.5f); lineTo(14.5f, 2.5f); lineTo(15f, 6f)
        moveTo(9f, 18f); lineTo(9.5f, 21.5f); lineTo(14.5f, 21.5f); lineTo(15f, 18f)
        moveTo(12f, 9.5f); lineTo(12f, 12f); lineTo(13.5f, 13f)
    }

    val Clock = icon("clock") {
        circle(12f, 12f, 9f)
        moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f)
    }

    val Play = icon("play") {
        moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close()
    }

    /** A cog: eight square-ish teeth around a hub. */
    val Settings = icon("settings") {
        val teeth = 8
        val step = 2 * Math.PI / teeth
        fun at(r: Double, a: Double) = Pair((12 + r * Math.cos(a)).toFloat(), (12 + r * Math.sin(a)).toFloat())
        for (i in 0 until teeth) {
            val c = i * step - Math.PI / 2
            val pts = listOf(at(7.0, c - step * 0.30), at(9.6, c - step * 0.17), at(9.6, c + step * 0.17), at(7.0, c + step * 0.30))
            pts.forEachIndexed { j, (x, y) -> if (i == 0 && j == 0) moveTo(x, y) else lineTo(x, y) }
        }
        close()
        circle(12f, 12f, 3f)
    }

    val Bluetooth = icon("bluetooth") {
        moveTo(7f, 7f); lineTo(17f, 16f); lineTo(12f, 20.5f); lineTo(12f, 3.5f); lineTo(17f, 8f); lineTo(7f, 17f)
    }

    val History = icon("history") {
        moveTo(3.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, true, 6f, 18f)
        moveTo(3.5f, 12f); lineTo(1.5f, 10f)
        moveTo(3.5f, 12f); lineTo(5.5f, 10f)
        moveTo(12f, 8f); lineTo(12f, 12f); lineTo(15f, 14f)
    }

    /** Two lines over a pair of axes. */
    val Chart = icon("chart") {
        moveTo(3.5f, 4f); lineTo(3.5f, 20f); lineTo(20.5f, 20f)
        moveTo(6.5f, 11f); lineTo(10.5f, 6f); lineTo(14f, 9.5f); lineTo(20f, 4.5f)
        moveTo(6.5f, 16.5f); lineTo(11f, 13f); lineTo(15f, 16f); lineTo(20f, 12f)
    }

    val Plus = icon("plus") {
        moveTo(12f, 5f); lineTo(12f, 19f)
        moveTo(5f, 12f); lineTo(19f, 12f)
    }

    val Minus = icon("minus") {
        moveTo(5f, 12f); lineTo(19f, 12f)
    }

    /** Three linked dots, Android's usual share sign. */
    val Share = icon("share") {
        circle(6f, 12f, 2.6f)
        circle(17.5f, 5.5f, 2.6f)
        circle(17.5f, 18.5f, 2.6f)
        moveTo(8.3f, 10.7f); lineTo(15.2f, 6.8f)
        moveTo(8.3f, 13.3f); lineTo(15.2f, 17.2f)
    }

    val Upload = icon("upload") {
        moveTo(12f, 15f); lineTo(12f, 4f)
        moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f)
        moveTo(4f, 15f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 15f)
    }

    val Microphone = icon("microphone") {
        moveTo(12f, 3f)
        curveTo(13.7f, 3f, 15f, 4.3f, 15f, 6f); lineTo(15f, 11.5f)
        curveTo(15f, 13.2f, 13.7f, 14.5f, 12f, 14.5f)
        curveTo(10.3f, 14.5f, 9f, 13.2f, 9f, 11.5f); lineTo(9f, 6f)
        curveTo(9f, 4.3f, 10.3f, 3f, 12f, 3f)
        moveTo(5.5f, 11.5f)
        curveTo(5.5f, 15.1f, 8.4f, 18f, 12f, 18f)
        curveTo(15.6f, 18f, 18.5f, 15.1f, 18.5f, 11.5f)
        moveTo(12f, 18f); lineTo(12f, 21f)
        moveTo(8.5f, 21f); lineTo(15.5f, 21f)
    }

    val Paperclip = icon("paperclip") {
        moveTo(19.5f, 11.5f); lineTo(12f, 19f)
        curveTo(9.8f, 21.2f, 6.6f, 21.2f, 4.7f, 19.3f)
        curveTo(2.8f, 17.4f, 2.8f, 14.2f, 5f, 12f)
        lineTo(12.5f, 4.5f)
        curveTo(14f, 3f, 16.2f, 3f, 17.5f, 4.3f)
        curveTo(18.8f, 5.6f, 18.8f, 7.8f, 17.3f, 9.3f)
        lineTo(10f, 16.6f)
        curveTo(9.2f, 17.4f, 8.2f, 17.4f, 7.5f, 16.7f)
        curveTo(6.8f, 16f, 6.8f, 15f, 7.6f, 14.2f)
        lineTo(14f, 7.8f)
    }

    val Camera = icon("camera") {
        moveTo(3f, 7.5f); lineTo(7.5f, 7.5f); lineTo(9.3f, 4.5f); lineTo(14.7f, 4.5f); lineTo(16.5f, 7.5f)
        lineTo(21f, 7.5f); lineTo(21f, 19.5f); lineTo(3f, 19.5f); close()
        circle(12f, 13f, 3.8f)
    }

    val Picture = icon("picture") {
        moveTo(3.5f, 4.5f); lineTo(20.5f, 4.5f); lineTo(20.5f, 19.5f); lineTo(3.5f, 19.5f); close()
        circle(8.5f, 9.3f, 1.6f)
        moveTo(3.5f, 17f); lineTo(9f, 12.5f); lineTo(12.5f, 15.5f); lineTo(16f, 11.5f); lineTo(20.5f, 16f)
    }

    val Document = icon("document") {
        moveTo(5.5f, 3f); lineTo(13.5f, 3f); lineTo(18.5f, 8f); lineTo(18.5f, 21f); lineTo(5.5f, 21f); close()
        moveTo(13.5f, 3f); lineTo(13.5f, 8f); lineTo(18.5f, 8f)
        moveTo(8.5f, 12.5f); lineTo(15.5f, 12.5f)
        moveTo(8.5f, 16.5f); lineTo(15.5f, 16.5f)
    }

    val Search = icon("search") {
        circle(10.5f, 10.5f, 6.5f)
        moveTo(15.3f, 15.3f); lineTo(20.5f, 20.5f)
    }

    /** A question mark in a circle. */
    val Help = icon("help") {
        circle(12f, 12f, 9.5f)
        moveTo(9f, 9.4f)
        curveTo(9f, 7.7f, 10.3f, 6.7f, 12f, 6.7f)
        curveTo(13.7f, 6.7f, 15f, 7.8f, 15f, 9.4f)
        curveTo(15f, 11.6f, 12f, 11.6f, 12f, 13.9f)
        moveTo(12f, 17.2f); lineTo(12f, 17.25f)
    }

    val Close = icon("close") {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }

    /** AI planner: a four-point sparkle with a small companion. */
    val Sparkle = icon("sparkle") {
        moveTo(10f, 3f); lineTo(11.8f, 8.2f); lineTo(17f, 10f); lineTo(11.8f, 11.8f)
        lineTo(10f, 17f); lineTo(8.2f, 11.8f); lineTo(3f, 10f); lineTo(8.2f, 8.2f); close()
        moveTo(18f, 15f); lineTo(18.8f, 17.2f); lineTo(21f, 18f); lineTo(18.8f, 18.8f)
        lineTo(18f, 21f); lineTo(17.2f, 18.8f); lineTo(15f, 18f); lineTo(17.2f, 17.2f); close()
    }

    /** A runner mid-stride. */
    val Run = icon("run") {
        circle(15.5f, 4.5f, 1.8f)
        moveTo(14f, 8f); lineTo(11f, 13.5f); lineTo(14.5f, 16.5f); lineTo(13f, 21f)
        moveTo(11f, 13.5f); lineTo(8.5f, 17f); lineTo(4.5f, 17.5f)
        moveTo(8.5f, 10.5f); lineTo(11f, 8f); lineTo(14f, 8f); lineTo(16f, 11f); lineTo(19f, 12f)
    }

    /** A route pin, for maps. */
    val Route = icon("route") {
        circle(6f, 18f, 2f)
        moveTo(8f, 18f); lineTo(14f, 18f); curveTo(17f, 18f, 17f, 13f, 14f, 13f); lineTo(10f, 13f); curveTo(7f, 13f, 7f, 8f, 10f, 8f); lineTo(15f, 8f)
        moveTo(18f, 2.5f); curveTo(15.8f, 2.5f, 15f, 4.2f, 15f, 5.3f); curveTo(15f, 7f, 18f, 10f, 18f, 10f); curveTo(18f, 10f, 21f, 7f, 21f, 5.3f); curveTo(21f, 4.2f, 20.2f, 2.5f, 18f, 2.5f); close()
    }

    /** Map layers: two sheets on top of each other, for changing what a map shows. */
    val Layers = icon("layers") {
        moveTo(12f, 3f); lineTo(21f, 8f); lineTo(12f, 13f); lineTo(3f, 8f); close()
        moveTo(3f, 12.5f); lineTo(12f, 17.5f); lineTo(21f, 12.5f)
        moveTo(3f, 16.5f); lineTo(12f, 21.5f); lineTo(21f, 16.5f)
    }

    /** Favorite, not set. */
    val Star = icon("star") {
        moveTo(12f, 3.3f); lineTo(14.35f, 9.56f); lineTo(21.04f, 9.86f); lineTo(15.8f, 14.04f); lineTo(17.58f, 20.49f); lineTo(12f, 16.8f); lineTo(6.42f, 20.49f); lineTo(8.2f, 14.04f); lineTo(2.96f, 9.86f); lineTo(9.65f, 9.56f); close()
    }

    /** Favorite, set: the same star, filled. */
    val StarFilled = ImageVector.Builder("star-filled", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = SolidColor(Color.Black), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 3.3f); lineTo(14.35f, 9.56f); lineTo(21.04f, 9.86f); lineTo(15.8f, 14.04f); lineTo(17.58f, 20.49f); lineTo(12f, 16.8f); lineTo(6.42f, 20.49f); lineTo(8.2f, 14.04f); lineTo(2.96f, 9.86f); lineTo(9.65f, 9.56f); close()
        }
    }.build()

    /** User guide: an open book. */
    val Book = icon("book") {
        moveTo(12f, 6.5f); curveTo(10f, 5f, 7f, 4.6f, 3.5f, 5f); lineTo(3.5f, 18.5f); curveTo(7f, 18.1f, 10f, 18.5f, 12f, 20f)
        curveTo(14f, 18.5f, 17f, 18.1f, 20.5f, 18.5f); lineTo(20.5f, 5f); curveTo(17f, 4.6f, 14f, 5f, 12f, 6.5f); close()
        moveTo(12f, 6.5f); lineTo(12f, 20f)
    }

    /** Delete. */
    val Trash = icon("trash") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
        moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
        moveTo(10f, 11f); lineTo(10f, 16f)
        moveTo(14f, 11f); lineTo(14f, 16f)
    }

    /** Grip lines: press and drag to reorder a card. */
    val DragHandle = icon("drag-handle") {
        moveTo(5f, 9f); lineTo(19f, 9f)
        moveTo(5f, 15f); lineTo(19f, 15f)
    }

    /** Points down: tap to expand. */
    val ChevronDown = icon("chevron-down") {
        moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
    }

    /** Points up: tap to collapse. */
    val ChevronUp = icon("chevron-up") {
        moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f)
    }

    /** An arrow under a bar: back to the top of a long page. */
    val ToTop = icon("to-top") {
        moveTo(5f, 4f); lineTo(19f, 4f)
        moveTo(12f, 20f); lineTo(12f, 9f)
        moveTo(7f, 14f); lineTo(12f, 9f); lineTo(17f, 14f)
    }

    /** Three sliders: opens the filters of a long list. */
    val Filter = icon("filter") {
        moveTo(4f, 6f); lineTo(20f, 6f)
        moveTo(4f, 12f); lineTo(20f, 12f)
        moveTo(4f, 18f); lineTo(20f, 18f)
        circle(9f, 6f, 2f)
        circle(15f, 12f, 2f)
        circle(8f, 18f, 2f)
    }
}
