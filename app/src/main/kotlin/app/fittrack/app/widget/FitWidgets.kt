package app.fittrack.app.widget

import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import app.fittrack.app.FitTrackApp
import app.fittrack.app.MainActivity
import app.fittrack.app.R
import app.fittrack.app.Tab
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.insights.Dashboard
import app.fittrack.insights.DashboardBuilder
import app.fittrack.plugin.Record
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** Home screen widget: today's calories, burn, weight and week at a glance. */
class FitTrackWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = FitWidgets.refresh(context)
}

/**
 * The same widget for the Galaxy Z Flip cover screen (FlexWindow). Samsung picks it up
 * through the com.samsung.android.appwidget.provider meta-data (display="sub_screen");
 * taps open the app on the cover screen instead of asking to unfold.
 */
class CoverScreenWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = FitWidgets.refresh(context)
}

object FitWidgets {
    /** Samsung's display id for the Flip's cover screen. */
    private const val COVER_DISPLAY_ID = 1

    private class Slot(val root: Int, val back: Int, val text: Int)

    private val slots = listOf(
        Slot(R.id.widget_btn_1, R.id.widget_btn_1_back, R.id.widget_btn_1_text),
        Slot(R.id.widget_btn_2, R.id.widget_btn_2_back, R.id.widget_btn_2_text),
        Slot(R.id.widget_btn_3, R.id.widget_btn_3_back, R.id.widget_btn_3_text),
    )

    private val providers = listOf(FitTrackWidget::class.java to false, CoverScreenWidget::class.java to true)

    /** Redraws every placed widget from the app's live record store. */
    fun refresh(context: Context) {
        val app = context.applicationContext as? FitTrackApp ?: return
        update(context, app.records.live.value)
    }

    fun update(context: Context, records: List<Record>) {
        val manager = AppWidgetManager.getInstance(context)
        val placed = providers.map { (cls, cover) -> Triple(cls, cover, manager.getAppWidgetIds(ComponentName(context, cls))) }
        if (placed.all { it.third.isEmpty() }) return
        val now = System.currentTimeMillis()
        val snapshot = WidgetSnapshot.from(DashboardBuilder().build(records, now))
        for ((_, cover, ids) in placed) {
            if (ids.isEmpty()) continue
            manager.updateAppWidget(ids, views(context, snapshot, cover))
        }
    }

    private fun views(context: Context, s: WidgetSnapshot, cover: Boolean): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_fittrack).apply {
            setTextViewText(R.id.widget_date, s.dateLabel)
            setTextViewText(R.id.widget_kcal, s.intake)
            setTextViewText(R.id.widget_kcal_goal, s.intakeCaption)
            setImageViewBitmap(R.id.widget_ring, ring(context, s.intakeProgress, s.overGoal))
            setTextViewText(R.id.widget_burn, s.burn)
            setTextViewText(R.id.widget_weight, s.weight)
            setTextViewText(R.id.widget_week, s.week)
            setOnClickPendingIntent(R.id.widget_root, open(context, Tab.DASHBOARD, cover))
            val starts = WidgetButton.of(BuiltInPlugin.all, (context.applicationContext as FitTrackApp)::isOn)
            slots.forEachIndexed { i, slot ->
                val start = starts.getOrNull(i)
                setViewVisibility(slot.root, if (start == null) View.GONE else View.VISIBLE)
                if (start == null) return@forEachIndexed
                setTextViewText(slot.text, start.text)
                setTextColor(slot.text, start.color)
                setInt(slot.back, "setColorFilter", start.color)
                setOnClickPendingIntent(slot.root, open(context, start.tab, cover))
            }
        }

    private fun open(context: Context, tab: Tab, cover: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("app.fittrack.app.OPEN_${tab.name}")
            .putExtra(WorkoutNotificationService.EXTRA_TAB, tab.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val options = if (cover) ActivityOptions.makeBasic().setLaunchDisplayId(COVER_DISPLAY_ID).toBundle() else null
        val code = tab.ordinal + if (cover) 100 else 0
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE, options)
    }

    /** Progress ring in the app's nutrition green (orange once over goal), drawn to a bitmap. */
    private fun ring(context: Context, progress: Float, over: Boolean): Bitmap {
        val size = (96 * context.resources.displayMetrics.density).roundToInt().coerceIn(96, 400)
        val stroke = size * 0.1f
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val oval = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        paint.color = 0xFF2C2C35.toInt()
        c.drawArc(oval, 0f, 360f, false, paint)
        if (progress > 0f) {
            paint.color = if (over) 0xFFFF6B3D.toInt() else 0xFF2FD27A.toInt()
            c.drawArc(oval, -90f, 360f * progress.coerceIn(0.01f, 1f), false, paint)
        }
        return bmp
    }
}

/** A button at the bottom of the widget, as its plugin describes it in the manifest. */
class WidgetButton(val text: String, /** On the widget's dark card. */ val color: Int, val tab: Tab) {
    companion object {
        /** Those of the plugins that are on, in their places. The widget has room for the first three. */
        fun of(plugins: List<BuiltInPlugin>, isOn: (id: String) -> Boolean): List<WidgetButton> =
            plugins.filter { isOn(it.id) }.mapNotNull { p -> p.plugin.manifest.start?.widget?.let { (place, text) -> p.tab?.let { place to WidgetButton(text, p.colors.dark.toArgb(), it) } } }
                .sortedBy { it.first }.map { it.second }.distinctBy { it.tab }
    }
}

/** The widget's text, worked out from the dashboard. Pure so it can be unit tested. */
data class WidgetSnapshot(
    val dateLabel: String,
    val intake: String,
    val intakeCaption: String,
    val intakeProgress: Float,
    val overGoal: Boolean,
    val burn: String,
    val weight: String,
    val week: String,
) {
    companion object {
        private val dateFormat = DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale)

        fun from(d: Dashboard): WidgetSnapshot {
            val t = d.today
            val goal = d.calorieGoal?.takeIf { it > 0 }
            val intake = t.intakeKcal.roundToInt()
            val caption = when {
                goal == null -> tr("kcal eaten")
                t.intakeKcal > goal -> tr("{0} over", (t.intakeKcal - goal).roundToInt())
                else -> tr("{0} left", (goal - t.intakeKcal).roundToInt())
            }
            val burn = buildString {
                append(t.activeKcal.roundToInt()).append(tr(" kcal active"))
                t.burnKcal?.let { append(" · ").append(tr("{0} total", it.roundToInt())) }
            }
            val weight = d.weight?.let { w ->
                val rate = w.projection?.kgPerWeek ?: w.trendKgPerWeek
                val trend = rate?.let { r ->
                    val sign = if (r < 0) "−" else if (r > 0) "+" else "±"
                    tr(" · {0}{1}/wk", sign, "%.1f".format(I18n.locale, abs(r)))
                }.orEmpty()
                "${"%.1f".format(I18n.locale, w.currentKg)} kg$trend"
            } ?: tr("No weigh-ins yet")
            val sessions = d.week.sumOf { it.sessions }
            val minutes = d.week.sumOf { it.activeSeconds } / 60
            val week = if (sessions == 0) tr("No workouts this week")
            else (if (sessions == 1) tr("{0} workout · {1} min this week", sessions, minutes) else tr("{0} workouts · {1} min this week", sessions, minutes))
            return WidgetSnapshot(
                dateLabel = t.date.format(dateFormat),
                intake = intake.toString(),
                intakeCaption = caption,
                intakeProgress = goal?.let { (t.intakeKcal / it).toFloat().coerceIn(0f, 1f) } ?: 0f,
                overGoal = goal != null && t.intakeKcal > goal,
                burn = burn,
                weight = weight,
                week = week,
            )
        }
    }
}
