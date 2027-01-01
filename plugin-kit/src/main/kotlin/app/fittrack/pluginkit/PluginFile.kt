package app.fittrack.pluginkit

import app.fittrack.content.ContentPack
import app.fittrack.content.ContentSection
import app.fittrack.plugin.InstalledSport
import app.fittrack.plugin.InstalledPluginList
import app.fittrack.plugin.InstalledDevice
import app.fittrack.plugin.ActivityType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * What a plugin file says, field by field. docs/plugin-api.md is the description for authors;
 * [PluginConformance] checks all of it before a plugin is installed.
 *
 * A plugin file is a content pack whose content is exactly one sport or one device, so it is opened,
 * shared, switched, updated and backed up like any other `.fittrack` file.
 */
object PluginSections {
    const val SPORTS = "sports"
    const val DEVICES = "devices"
    val all = setOf(SPORTS, DEVICES)

    /** The newest version of the plugin API this app understands ("api" in the file). */
    const val API = 16

    /** The first version with code for devices and live tracking. */
    const val API_CODE = 2

    /** The first version where a plugin brings its colors for the light and the dark look. */
    const val API_COLORS = 3

    /** The first version in which live tracking knows acceleration and steps, counts efforts and has named values. */
    const val API_EFFORTS = 4

    /** The first version in which a sport says when the phone's own GPS and step counter are used. */
    const val API_PHONE = 5

    /** The first version in which a device can be a band or watch, count steps and hear what workouts want measured. */
    const val API_WORN = 6

    /** The first version in which a device can have buttons that do something in a workout, and measure nothing. */
    const val API_CONTROLS = 7

    /** The first version in which a plugin has to bring its user guide, and a sport can react to a controller. */
    const val API_GUIDE = 8

    /** The first version in which a file can bring a band or watch with everything it saves, see [WatchSpec]. */
    const val API_WATCH = 9

    /** The first version in which a marker says what it measures by an id every plugin shares, and a sport can be planned. */
    const val API_SHARED = 10

    /** The first version in which a controller names its buttons and the person chooses which command each one sends. */
    const val API_BUTTONS = 11

    /** The first version in which a controller only sends button events, and each sport links them to its own actions. */
    const val API_EVENTS = 12

    /** The first version in which the code of a band or watch can have the phone's position, to give the device a head start. */
    const val API_POSITION = 13

    /** The first version in which the code of a band or watch can talk over classic Bluetooth, through a serial port ([CodeSpec.classic]). */
    const val API_CLASSIC = 14

    /** The first version in which a band or watch can show the phone's notifications ([CodeSpec.notifications]). */
    const val API_NOTIFICATIONS = 15

    /** The first version in which a watch can carry an app of its own ([CodeSpec.app]) and follow the phone's workouts ([CodeSpec.workouts]). */
    const val API_WORKOUTS = 16
}

/** True for a file that holds a plugin, good or bad, rather than workouts, foods and so on. */
val ContentPack.isPlugin: Boolean get() = content.keys.any { it in PluginSections.all }

/** Kind of plugin 1, "a source of information": a sport and the energy it takes. */
@Serializable
data class SportSpec(
    val api: Int,
    val name: String,
    /** The kind of workout it adds to in weekly totals and history. */
    val countsAs: String,
    /** Questions the log form asks on top of duration and effort. */
    val inputs: List<InputSpec> = emptyList(),
    val energy: EnergySpec,
    /** Extras for tracking it live. */
    val live: LiveSpec? = null,
    /** Lets the AI assistant put it into plans. */
    val plan: PlanSpec? = null,
    val ui: UiSpec,
    val prompt: PromptSpec,
    /** Its part of the user guide, see [PluginGuide]. */
    val guide: Map<String, List<String>>? = null,
    /** Worked examples: what the formula must give. */
    val tests: List<SportTest>,
)

/** What the AI assistant has to know to plan a sport. It gets the questions tracking live asks as well. */
@Serializable
data class PlanSpec(
    /** What it trains and how hard it is, for the AI. */
    val about: String,
    /** How long a usual session is. */
    val minutes: Int = 60,
)

@Serializable
data class InputSpec(
    /** The name formulas use. */
    val key: String,
    val label: String,
    /** A choice: one of these, each standing for a number. */
    val options: List<OptionSpec> = emptyList(),
    /** A number: its limits. */
    val min: Double? = null,
    val max: Double? = null,
    val unit: String = "",
    /** The id of an option, or a number. */
    val default: String,
    /** False for a question that is only known afterwards, such as breaks; tracking live uses the default. */
    val live: Boolean = true,
    /** False for a question that only matters while tracking live, such as where the phone is; the log form uses the default. */
    val logged: Boolean = true,
)

@Serializable
data class OptionSpec(val id: String, val label: String, val value: Double)

/** Energy on top of resting, in kcal, for the whole session. */
@Serializable
data class EnergySpec(val activeKcal: String)

@Serializable
data class SportTest(
    val minutes: Int,
    val weightKg: Double,
    val effort: String = "MODERATE",
    val inputs: Map<String, String> = emptyMap(),
    val heartRateAvg: Double? = null,
    /** What the app's heart rate formula is taken to give, when [heartRateAvg] is set. */
    val heartRateKcal: Double? = null,
    val distanceKm: Double? = null,
    val settings: Map<String, String> = emptyMap(),
    val expectKcal: Double,
)

/** Kind of plugin 2, "a data source": hardware, what it measures, and what that does to the energy balance. */
@Serializable
data class DeviceSpec(
    val api: Int,
    val name: String,
    /** Devices it works with, for the person choosing one. */
    val models: List<String> = emptyList(),
    /** What it measures. Only a controller, whose code has "controls", can go without. */
    val marker: MarkerSpec? = null,
    /** How to read it over Bluetooth, or null when readings are only typed in. */
    val bluetooth: BluetoothSpec? = null,
    /** Instead of [bluetooth], for a device with a protocol of its own. */
    val code: CodeSpec? = null,
    /** Set for a band or watch that hands over days, nights and workouts. Its [code] has the `watch` object. */
    val watch: WatchSpec? = null,
    /** Whether a reading can be typed in. */
    val manualEntry: Boolean = true,
    val effect: EffectSpec? = null,
    val ui: UiSpec,
    /** Needed with a [marker]; a controller has nothing to tell. */
    val prompt: PromptSpec? = null,
    /** Its part of the user guide, see [PluginGuide]. */
    val guide: Map<String, List<String>>? = null,
)

/**
 * A band or watch. It needs no marker: what it saved goes into the app's own days, nights and workouts, and shows
 * on Home, in History and in the charts like that of any other band.
 */
@Serializable
data class WatchSpec(
    /** What to do on the device and in other apps before the search, one step per entry. */
    val pairing: List<String>,
    /** Something to know about it, shown at the end of its page. */
    val note: String = "",
)

@Serializable
data class MarkerSpec(
    val key: String,
    val name: String,
    val unit: String,
    /** Readings outside these limits are thrown away as errors. */
    val min: Double,
    val max: Double,
    /** A usual value, at which there is no effect. */
    val normal: Double,
    val decimals: Int = 1,
    /** Until [PluginSections.API_SHARED]: set when the marker is one the app already uses for goals. */
    val metric: String? = null,
    /** What it is: one of [DevicePlugin.goalMetrics], or an id as in [app.fittrack.plugin.SharedMeasurements]. */
    val measurement: String? = null,
)

@Serializable
data class BluetoothSpec(
    /** GATT service and characteristic: 4 hex digits for standard ones, else the full UUID. */
    val service: String,
    val characteristic: String,
    /** "notify" or "indicate". */
    val mode: String = "notify",
    val fields: Map<String, FieldSpec>,
    /** The reading, worked out from the fields. */
    val value: String,
    /** When given, a packet only counts if this is not 0. */
    val accept: String? = null,
    /** Real or worked-out packets and the reading each must give. */
    val tests: List<PacketTest>,
)

@Serializable
data class FieldSpec(val offset: Int, val type: FieldType, val bigEndian: Boolean = false)

@Serializable
enum class FieldType(val bytes: Int) {
    @SerialName("uint8") UINT8(1), @SerialName("int8") INT8(1),
    @SerialName("uint16") UINT16(2), @SerialName("int16") INT16(2),
    @SerialName("uint32") UINT32(4), @SerialName("int32") INT32(4),
    /** IEEE 754 single precision. */
    @SerialName("float32") FLOAT32(4),
    /** IEEE 11073 FLOAT and SFLOAT, used by the standard Bluetooth health devices. */
    @SerialName("medfloat32") MEDFLOAT32(4), @SerialName("medfloat16") MEDFLOAT16(2),
}

@Serializable
data class PacketTest(val hex: String, /** Null when the packet must be ignored. */ val expect: Double? = null)

/** What the readings of a day do to that day's energy burn, in kcal (negative burns less). */
@Serializable
data class EffectSpec(val kcalPerDay: String, val explanation: String, val tests: List<EffectTest>)

@Serializable
data class EffectTest(val readings: List<Double>, val weightKg: Double = 70.0, val restingKcalPerDay: Double, val settings: Map<String, String> = emptyMap(), val expectKcal: Double)

/** The installed plugins, ready to use. */
object InstalledPlugins {
    private val json = Json { ignoreUnknownKeys = true }

    val sports = ContentSection(PluginSections.SPORTS, SportPlugin::id) { o, p -> SportPlugin(p.pack, json.decodeFromJsonElement(SportSpec.serializer(), o)) }
    val devices = ContentSection(PluginSections.DEVICES, DevicePlugin::id) { o, p -> DevicePlugin(p.pack, json.decodeFromJsonElement(DeviceSpec.serializer(), o)) }

    /** Plugin id (as in record provenance) to its name, for every installed plugin. */
    fun names(packs: List<ContentPack>): Map<String, String> = packs.filter { it.isPlugin }.associate { provenanceId(it.id) to it.text(it.name) }

    /** Records of an installed plugin carry this, so they cannot be taken for those of a built-in one. */
    fun provenanceId(packId: String) = SUCCESSORS[packId] ?: "installed.$packId"

    /**
     * Files that took the place of a plugin that used to be part of the app. They keep its id, so that its records,
     * settings and pairing carry on.
     */
    private val SUCCESSORS = mapOf("huawei-band" to "app.fittrack.source.huaweiband")

    /** The installed sports and devices as the app's figures need them, for [InstalledPluginList.current]. */
    val asList: InstalledPluginList = object : InstalledPluginList {
        override val sportsOn: List<InstalledSport> get() = this@InstalledPlugins.sports.items
        override val sports: List<InstalledSport> get() = this@InstalledPlugins.sports.installed
        override val devices: List<InstalledDevice> get() = this@InstalledPlugins.devices.installed
    }

    /** Where the person's answers to a plugin's settings are kept; the app sets it at startup. */
    @Volatile var savedSettings: (provenanceId: String) -> Map<String, String> = { emptyMap() }

    /** What the person chose for each button of a controller, by the button's key: a command's name, or "" for nothing. */
    @Volatile var savedButtons: (provenanceId: String) -> Map<String, String> = { emptyMap() }

    internal val strict = Json { ignoreUnknownKeys = false }
    internal fun sport(pack: ContentPack, o: JsonObject) = SportPlugin(pack, strict.decodeFromJsonElement(SportSpec.serializer(), o))
    internal fun device(pack: ContentPack, o: JsonObject) = DevicePlugin(pack, strict.decodeFromJsonElement(DeviceSpec.serializer(), o))
}

/** Kinds of workout a sport can count as. */
internal val workoutKinds = listOf(
    ActivityType.RUNNING, ActivityType.CYCLING, ActivityType.WALKING, ActivityType.STRENGTH,
    ActivityType.SWIMMING, ActivityType.HIKING, ActivityType.OTHER,
)
