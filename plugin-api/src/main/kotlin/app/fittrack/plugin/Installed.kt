package app.fittrack.plugin

/**
 * Sports and devices that people installed as a file, as the app's figures (calorie balance, history, collected data)
 * need them. The figures never read plugin files themselves: the app hands them this list when it starts, filled by the
 * plugin checker (plugin-kit), whose sports and devices are these.
 */
interface InstalledPluginList {
    /** Installed sports that are turned on, to pick from. */
    val sportsOn: List<InstalledSport>
    /** Every installed sport, also those turned off: their saved workouts still count. */
    val sports: List<InstalledSport>
    /** Every installed device, also those turned off: their readings still count. */
    val devices: List<InstalledDevice>

    companion object {
        private val none = object : InstalledPluginList {
            override val sportsOn: List<InstalledSport> get() = emptyList()
            override val sports: List<InstalledSport> get() = emptyList()
            override val devices: List<InstalledDevice> get() = emptyList()
        }

        /** Set once by the app when it starts; none until then. */
        @Volatile var current: InstalledPluginList = none
    }
}

/** A sport installed as a file. */
interface InstalledSport {
    /** Its file's id. */
    val id: String
    /** What its records carry as [Provenance.pluginId]. */
    val provenanceId: String
    /** Its English name, as stored with what was recorded. */
    val name: String
    /** Its name in the person's language. */
    val label: String
    /** The kind of workout it adds to in totals. */
    val countsAs: ActivityType

    /**
     * Active kcal of a session by its own formula. [effort] is LIGHT, MODERATE or HARD; null for another one, or when
     * the sport cannot say. [heartRateKcal] is the app's heart rate figure for the same session, when there is one.
     */
    fun activeKcal(
        minutes: Int, weightKg: Double, effort: String, inputs: Map<String, String>,
        heartRateAvg: Double?, heartRateKcal: Double?, distanceKm: Double?,
    ): Double?
}

/** A device installed as a file. */
interface InstalledDevice {
    /** What its records carry as [Provenance.pluginId]. */
    val provenanceId: String
    /** Its name in the person's language. */
    val label: String
    /** What it measures, in the person's language; empty when it says nothing. */
    val markerLabel: String
    /** The shared measurement it names, so that two devices of the same go together; null for one of its own. */
    val measurement: String?
    /** How many decimals its values are shown with. */
    val decimals: Int
    /** Whether its readings change the day's energy burn. */
    val changesBurn: Boolean

    /** Its readings among [records], oldest first. */
    fun markerPoints(records: List<Record>): List<SeriesRecord.Point>

    /** What one day's [readings] (at least one, oldest first) add to the day's burn, in kcal, with its saved settings. */
    fun effectKcal(readings: List<Double>, weightKg: Double, restingKcalPerDay: Double): Double
}
