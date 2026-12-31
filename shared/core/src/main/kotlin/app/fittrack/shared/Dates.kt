package app.fittrack.shared

import app.fittrack.plugin.I18n
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(I18n.locale).withZone(ZoneId.systemDefault())

/** A day and time in the person's language. */
fun shortDateTime(epochMs: Long): String = dateTime.format(Instant.ofEpochMilli(epochMs))
