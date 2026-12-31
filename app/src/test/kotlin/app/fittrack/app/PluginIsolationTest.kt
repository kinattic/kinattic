package app.fittrack.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keeps the plugins that are part of the app apart, as docs/plugin-api.md describes it: a plugin knows neither the
 * app nor another plugin, what plugins share knows none of them, and the app names a plugin only where it has to.
 */
class PluginIsolationTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val plugins = File(root, "plugins").listFiles { f -> f.isDirectory && (File(f, "android").isDirectory || File(f, "core").isDirectory) }!!.map { it.name }.sorted()

    /** Packages of the app's own classes and of what the plugins share. The rest under app.fittrack belongs to a plugin. */
    private val shared = setOf("plugin", "pluginkit", "content", "shared", "insights", "ui")
    private val common = listOf("plugin-api", "plugin-kit", "content", "shared/core", "shared/android", "insights", "ui")
    private val name = Regex("""\bapp\.fittrack\.([a-z]+)\b""")

    private fun code(dir: String) = File(root, dir).walkTopDown().onEnter { it.name != "build" && it.name != "test" }.filter { it.extension == "kt" }.toList()
    /** The parts of KinAttic that [f] names, in an import or in the middle of the code. Text in quotes, such as a stored name, does not count. */
    private fun named(f: File) = name.findAll(f.readText().replace(Regex("\"[^\"\n]*\""), "\"\"")).map { it.groupValues[1] }.toSet()
    private fun needs(dir: String) = Regex("""project\("([^"]+)"\)""").findAll(File(root, "$dir/build.gradle.kts").readText()).map { it.groupValues[1] }.toList()
    private fun modules(plugin: String) = listOf("core", "android").map { "plugins/$plugin/$it" }.filter { File(root, "$it/build.gradle.kts").exists() }

    @Test fun `the plugins are found`() { assertTrue("$plugins", plugins.containsAll(listOf("smarttrainer", "run", "homegym", "sensors")) && plugins.size >= 9) }

    @Test fun `no plugin is built with the app or another plugin`() {
        val wrong = plugins.flatMap { p -> modules(p).flatMap { m -> needs(m).filter { it == ":app" || it.startsWith(":plugins:") && !it.startsWith(":plugins:$p:") }.map { "$m needs $it" } } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `no plugin names the app or another plugin`() {
        val wrong = plugins.flatMap { p ->
            // Each plugin has one package, named by the namespace of its Android part.
            modules(p).flatMap { code(it) }.flatMap { f -> (named(f) - shared - p).map { "${f.relativeTo(root)} names app.fittrack.$it" } }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `what plugins share knows none of them`() {
        assertEquals(emptyList<String>(), common.flatMap { m -> needs(m).filter { it == ":app" || it.startsWith(":plugins:") }.map { "$m needs $it" } })
        assertEquals(emptyList<String>(), common.flatMap { code(it) }.flatMap { f -> (named(f) - shared).map { "${f.relativeTo(root)} names app.fittrack.$it" } })
    }

    /** Android's ways into the app's files and settings. Plugins go through PluginFiles (shared/android) instead. */
    private val storage = Regex("""\b(filesDir|cacheDir|noBackupFilesDir|getSharedPreferences|openFileOutput|openFileInput|getExternalFilesDir|externalCacheDir|getDir)\b""")

    @Test fun `plugins reach the app's files and settings only through PluginFiles`() {
        val wrong = plugins.flatMap { p -> modules(p).flatMap { code(it) } }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> storage.containsMatchIn(l.substringBefore("//")) && !l.trimStart().startsWith("*") && !l.trimStart().startsWith("/**") }
                .map { (i, l) -> "${f.relativeTo(root)}:${i + 1}: ${l.trim()}" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `plugins run background work only in a plugin scope`() {
        val wrong = plugins.flatMap { p -> modules(p).flatMap { code(it) } }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> Regex("""(?<![A-Za-z])CoroutineScope\(""").containsMatchIn(l) }.map { (i, l) -> "${f.relativeTo(root)}:${i + 1}: ${l.trim()}" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** What in a plugin's code needs which capability. Some of it is in shared/android, which plugins reach by these names. */
    private val needs = mapOf(
        "BLUETOOTH" to Regex("""\b(GattClient|GattLink|DeviceLink|BleScanner|BlePermissions|BluetoothGatt|BluetoothAdapter)\b"""),
        "LOCATION" to Regex("""\b(MovementController|GpsSource|LocationManager)\b"""),
        "NETWORK" to Regex("""\b(HttpURLConnection|DefaultWebGet|LlmClient|OpenWorkoutLibrary|WebCache)\b"""),
        "HEALTH_STORE" to Regex("""\bHealthConnectClient\b"""),
        "ACTIVITY_SENSORS" to Regex("""\b(SensorManager|StepSource)\b"""),
        "FOREGROUND_SERVICE" to Regex("""\bWorkoutNotificationService\b"""),
        "NOTIFICATIONS" to Regex("""\bWorkoutNotificationService\b"""),
    )

    @Test fun `every plugin declares the capabilities its code uses, and no others`() {
        val wrong = plugins.flatMap { p ->
            val files = modules(p).flatMap { code(it) }
            val text = files.joinToString("\n") { it.readText() }
            val declared = Regex("""capabilities = setOf\(([^)]*)\)""").find(text)?.groupValues?.get(1).orEmpty()
                .split(',').map { it.trim().removePrefix("Capability.") }.filter { it.isNotEmpty() }.toSet()
            val used = needs.filterValues { it.containsMatchIn(text) }.keys
            (used - declared).map { "$p uses $it without declaring it" } + (declared - used).map { "$p declares $it without using it" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `plugins go online only through the network gateway`() {
        // Network.open names the plugin and holds it to its manifest; a connection of its own would go around that.
        val direct = Regex("""openConnection\(|openStream\(|\bSocket\(|okhttp|java\.net\.http|HttpsURLConnection\(""")
        val gateway = File(root, "shared/core/src/main/kotlin/app/fittrack/plugin/web/Web.kt")
        val wrong = (listOf("ui", "insights", "plugin-kit") + common + plugins.flatMap(::modules)).distinct().flatMap { code("$it/src/main") }
            .filter { it != gateway }.mapNotNull { f -> direct.find(f.readText())?.let { "${f.relativeTo(root)}: ${it.value}" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun `no code is loaded from outside the app`() {
        // Plugins from files are formulas and locked-up scripts (DeviceCode.kt); nothing else may run code the app was not built with.
        val loads = Regex("""\b(DexClassLoader|PathClassLoader|InMemoryDexClassLoader|DelegateLastClassLoader|URLClassLoader|createPackageContext|loadLibrary|Class\.forName|ScriptEngineManager)\b|System\.load\(""")
        val scripts = Regex("""\b(evaluateString|compileString|evaluateReader)\b""")
        val dirs = listOf("app", "ui", "insights", "plugin-kit") + common + plugins.flatMap(::modules)
        val wrong = dirs.distinct().flatMap { code("$it/src/main") }.flatMap { f ->
            val text = f.readText()
            listOfNotNull(
                loads.find(text)?.let { "${f.relativeTo(root)}: ${it.value}" },
                scripts.find(text)?.takeIf { f.name != "DeviceCode.kt" }?.let { "${f.relativeTo(root)}: ${it.value}" },
            )
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** Adding a file here means one more place to touch for a new plugin. Ask the plugin through SourcePlugin instead. */
    private val mayNamePlugins = setOf(
        // Which plugins there are, and which page belongs to which.
        "FitTrackApp.kt", "plugins/PluginPages.kt", "shell/PluginTabs.kt",
        // Pages where two of them meet.
        "shell/Pages.kt", "shell/Shell.kt", "shell/RideTab.kt", "ui/HomeScreen.kt", "plugins/UpNext.kt",
        // The assistant's link to the plugins; a backup names the packs of what people made.
        "PlannerBridge.kt", "Backup.kt",
    )

    @Test fun `the assistant asks the plugins about plan items instead of naming them`() {
        val bridge = File(root, "app/src/main/kotlin/app/fittrack/app/PlannerBridge.kt")
        assertEquals("plugins PlannerBridge names: let them answer through PlanSupport", setOf("planner"), named(bridge) - shared - "app")
    }

    @Test fun `the app names plugins only where they are put together`() {
        val dir = File(root, "app/src/main/kotlin/app/fittrack/app")
        val found = code(dir.relativeTo(root).path).filter { (named(it) - shared - "app").isNotEmpty() }.map { it.relativeTo(dir).path }.toSet()
        assertEquals("files that name a plugin and should not", emptySet<String>(), found - mayNamePlugins)
        assertEquals("files that no longer do: take them off the list", emptySet<String>(), mayNamePlugins - found)
    }
}
