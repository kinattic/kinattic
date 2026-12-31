package app.fittrack.app.plugins

import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.I18n
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.ScreenValues

/** The last 7 days of a sport: what a plugin's card on Home shows unless it says otherwise. */
internal fun weekNumbers(sessions: List<SessionRecord>, nowMs: Long = System.currentTimeMillis()): CardNumbers {
    val v = ScreenValues.ofSport(sessions, nowMs)
    fun value(key: String) = v.getValue(key).let { String.format(I18n.locale, "%.0f", it) }
    return CardNumbers(listOf(CardStat(tr("This week"), value("weekSessions"), "x"), CardStat(tr("Time"), value("weekMinutes"), "min"), CardStat(tr("Burnt"), value("weekKcal"), "kcal")))
}
