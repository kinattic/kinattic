package app.fittrack.plugin

/**
 * What a plugin says about itself: who it is, what it is for, how it looks and where it wants to be in the app.
 * The app never describes a plugin itself. Home, the bottom bar, the settings, the search and the widget are all
 * built from this, and `ManifestConformance` (plugin-kit) holds every built-in plugin to it, as
 * `PluginConformance` does for the ones that come as a file.
 */
data class PluginManifest(
    /** Reverse-DNS id, stable across versions. */
    val id: String,
    /** Short name, next to what it recorded. */
    val name: String,
    val version: String,
    /** One sentence on what it does. */
    val description: String,
    /** What it is in the app. At least one. */
    val roles: Set<PluginRole>,
    val look: PluginLook,
    /** What it can record or measure. */
    val produces: Set<Metric>,
    /** Platform capabilities the host must grant before [SourcePlugin.attach]. */
    val capabilities: Set<Capability>,
    /** What the person has with it and misses when it is turned off, in a few words. */
    val brings: String,
    /** Its name in the settings, where it says more than what it recorded. */
    val title: String = name,
    /** What it collects, for its entry in the settings. Null for a plugin that collects nothing. */
    val collects: String? = null,
    /** Its button in the bottom bar. Plugins that name the same tab share it. */
    val tab: TabPlace? = null,
    /** Its button on Home to start with it. Plugins with the same [StartButton.key] share one. */
    val start: StartButton? = null,
    /** Every workout uses it, so it cannot be turned off during any of them. */
    val usedByWorkouts: Boolean = false,
    /** What it may read of what others recorded. It always sees its own records, and nothing else that is not named here. */
    val reads: Set<DataKind> = emptySet(),
)

/** What a plugin is in the app. It says which parts of a plugin are needed; one plugin can be several. */
enum class PluginRole {
    /** Records workouts, live or logged by hand. */
    SPORT,
    /** Measures something or fetches it from a device. */
    SOURCE,
    /** A source worn all day, or an app that speaks for one: it hands over days, nights and workouts. */
    WEARABLE,
    /** Has buttons that do something in a workout. */
    CONTROLLER,
    /** Works with what the person enters or the others recorded. */
    TOOL,
}

/** An icon and colors. The colors are "#RRGGBB". */
data class PluginLook(
    /** One of the names a plugin file can use too. */
    val icon: String,
    /** Its color on white cards. */
    val light: String,
    /** Its color on near-black cards. */
    val dark: String,
    /** The two colors its start button runs between, under white text. Left out, they are made from its color. */
    val gradient: Pair<String, String>? = null,
)

/** A button of the bottom bar. */
data class TabPlace(
    /** Its name in the saved order of the tabs: never change it. */
    val key: String,
    val label: String,
    val icon: String,
    /** Where it is until the person moves it, from left to right. History is at [HISTORY]. */
    val place: Int,
) {
    companion object { const val HISTORY = 60 }
}

/** A button on Home. */
data class StartButton(
    /** Its name in the saved order of these buttons: never change it. */
    val key: String,
    val title: String,
    /** What starts there. Those of plugins that share the button stand next to each other. */
    val detail: String,
    /** Its text on the home screen widget, and its place there; the first three are shown. Null to stay off it. */
    val widget: Pair<Int, String>? = null,
)

enum class Capability { BLUETOOTH, CAMERA, NETWORK, HEALTH_STORE, FOREGROUND_SERVICE, NOTIFICATIONS, LOCATION, ACTIVITY_SENSORS }

/** How far a plugin is set up, for its entry in the settings. */
data class PluginStatus(
    val state: State,
    /** One line: what is connected, or what to do first. */
    val detail: String,
    /** The button to its page, when "Open" does not say it. */
    val action: String? = null,
) {
    enum class State {
        /** Works right now. */
        READY,
        /** Set up, but its device or app is not there right now. */
        PARTIAL,
        /** Needs something from the person first. */
        NEEDED,
        /** Needs no setup. */
        ALWAYS,
    }
}

/** One number on a card; [value] is null while there is none. */
class CardStat(val label: String, val value: String?, val unit: String? = null)

/** What a plugin's card on Home shows: up to three numbers and a bar. */
class CardNumbers(val stats: List<CardStat>, /** 0 to 1. */ val progress: Double? = null)
