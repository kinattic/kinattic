package app.fittrack.smarttrainer.export

import app.fittrack.smarttrainer.ride.Activity
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Garmin Training Center XML, the format Bullwatt exports and Strava, Garmin
 * Connect, intervals.icu and TrainingPeaks all accept. Power goes in the
 * ActivityExtension v2 "Watts" field.
 */
object TcxWriter {
    private val iso = DateTimeFormatter.ISO_INSTANT

    private fun t(ms: Long) = iso.format(Instant.ofEpochMilli(ms - ms % 1000))

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun write(a: Activity): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine(
            """<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2" """ +
                """xmlns:ns3="http://www.garmin.com/xmlschemas/ActivityExtension/v2" """ +
                """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""",
        )
        appendLine("  <Activities>")
        appendLine("""    <Activity Sport="Biking">""")
        appendLine("      <Id>${t(a.startEpochMs)}</Id>")
        appendLine("""      <Lap StartTime="${t(a.startEpochMs)}">""")
        appendLine("        <TotalTimeSeconds>${a.activeSeconds}</TotalTimeSeconds>")
        appendLine("        <DistanceMeters>${"%.1f".format(java.util.Locale.ROOT, a.distanceM)}</DistanceMeters>")
        appendLine("        <MaximumSpeed>${"%.2f".format(java.util.Locale.ROOT, a.maxSpeedKmh / 3.6)}</MaximumSpeed>")
        appendLine("        <Calories>${(a.energyKj / 4.184 / 0.24).toInt()}</Calories>") // ~24% gross efficiency
        a.avgHeartRate?.let { appendLine("        <AverageHeartRateBpm><Value>$it</Value></AverageHeartRateBpm>") }
        a.maxHeartRate?.let { appendLine("        <MaximumHeartRateBpm><Value>$it</Value></MaximumHeartRateBpm>") }
        appendLine("        <Intensity>Active</Intensity>")
        appendLine("        <Cadence>${a.avgCadenceRpm}</Cadence>")
        appendLine("        <TriggerMethod>Manual</TriggerMethod>")
        appendLine("        <Track>")
        for (p in a.points) {
            appendLine("          <Trackpoint>")
            appendLine("            <Time>${t(p.timeEpochMs)}</Time>")
            appendLine("            <DistanceMeters>${"%.1f".format(java.util.Locale.ROOT, p.distanceM)}</DistanceMeters>")
            p.heartRate?.let { appendLine("            <HeartRateBpm><Value>$it</Value></HeartRateBpm>") }
            appendLine("            <Cadence>${p.cadenceRpm.coerceIn(0, 254)}</Cadence>")
            appendLine("            <Extensions><ns3:TPX>")
            appendLine("              <ns3:Speed>${"%.2f".format(java.util.Locale.ROOT, p.speedKmh / 3.6)}</ns3:Speed>")
            appendLine("              <ns3:Watts>${p.powerW}</ns3:Watts>")
            appendLine("            </ns3:TPX></Extensions>")
            appendLine("          </Trackpoint>")
        }
        appendLine("        </Track>")
        appendLine("      </Lap>")
        appendLine("      <Notes>${esc(a.name)}</Notes>")
        appendLine("      <Creator xsi:type=\"Device_t\"><Name>${esc(a.trainerName ?: "KinAttic")}</Name></Creator>")
        appendLine("    </Activity>")
        appendLine("  </Activities>")
        appendLine("</TrainingCenterDatabase>")
    }
}
