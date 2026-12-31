package app.fittrack.plugin

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** The calendar day [epochMs] falls on in [zone]. */
fun dayOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

/**
 * [v] with exactly [decimals] digits after the point. [locale] is the app's language for text on
 * screen; texts read by a program or an AI use [Locale.ROOT], so "2.5" never turns into "2,5".
 */
fun fixed(v: Double, decimals: Int, locale: Locale = I18n.locale): String = String.format(locale, "%.${decimals}f", v)
