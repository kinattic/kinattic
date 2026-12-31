package app.fittrack.app

import android.content.Context
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.FormerPlugins
import app.fittrack.app.plugins.failedStatus
import app.fittrack.content.CatalogEntry
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.InstalledPack
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.LanguageConformance
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.pluginkit.PluginSections
import app.fittrack.pluginkit.isLanguagePack
import app.fittrack.pluginkit.isPlugin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * After the app was updated: tries out everything the user has installed with the new version,
 * switches off what does not work with it, and says what changed ([WhatsNew]), what is in the new version and what is not.
 *
 * Android replaces the app without asking it, so this runs on the first start of a new version. What
 * the last version held is remembered until the user has closed the report, so it is not lost when
 * the app is closed halfway. Nothing of this is in backups: it is about this phone's copy of the app.
 */
class UpdateCheck(private val app: FitTrackApp, private val current: Version = versionOf(app)) {
    data class Version(val code: Long, val name: String)

    enum class Outcome { INSTALLED, /** Works, but not everything in it. */ PARTLY, NOT_INSTALLED }

    data class Line(val group: String, val name: String, val detail: String, val outcome: Outcome)

    /** [from] is empty when the version before did not write down which one it was. */
    data class Report(val from: String, val to: String, val lines: List<Line>, /** The newest first. */ val news: List<WhatsNew.Note> = emptyList()) {
        fun count(o: Outcome) = lines.count { it.outcome == o }
    }

    sealed interface State {
        data object Idle : State
        data class Checking(val name: String, val done: Int, val of: Int, val news: List<WhatsNew.Note> = emptyList()) : State
        data class Done(val report: Report) : State
    }

    /** What an app version came with, to say what is new in the next one. */
    @Serializable
    private data class Seen(
        val code: Long = 0,
        val name: String = "",
        /** Null when it was not written down: then nothing is called new. */
        val plugins: Set<String>? = null,
        val packs: Map<String, Int> = emptyMap(),
        /** The changes that were shown, or came with the app when it was installed. Null when it was not written down. */
        val news: Set<String>? = null,
    )

    private val prefs: PluginSettings = prefsNamed(app, PREFS)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Files that do not work with this version, with the reasons, as found by the last check. */
    private val _refused = MutableStateFlow(read<Map<String, String>>(KEY_REFUSED).orEmpty())
    val refused: StateFlow<Map<String, String>> = _refused.asStateFlow()

    private var before: Seen? = null

    /** Call before [ContentLibrary.start], which already installs the content of the new version. */
    fun rememberVersionBefore() {
        before = read<Seen>(KEY_SEEN) ?: ContentLibrary.defaultsUnder(app.filesDir)?.let { Seen(packs = it) }?.also { write(KEY_SEEN, it) }
        // The app was just installed: nothing to compare with. The plugins follow in [run], as their names are not translated yet.
        if (before == null) before = Seen(current.code, current.name, packs = shippedVersions()).also { write(KEY_SEEN, it) }
    }

    /** True on the first starts of a new version, until the report was closed. */
    private val updated: Boolean get() = before.let { it != null && it.code != current.code }

    /** Does the check when one is due. Can take seconds with many plugins: not on the main thread. */
    fun run() {
        val again = prefs.getString(KEY_AGAIN) != null
        if (!updated && before?.plugins == null) closed()
        if (!updated && !again) return
        // A restored backup has a report of its own, so the check after it only switches off and on.
        val report = try {
            check(show = updated)
        } catch (e: Exception) {
            // Tried again on the next start.
            Log.e("update", "the check after the update failed", e)
            _state.value = State.Idle
            return
        }
        prefs.putString(KEY_AGAIN, null)
        if (updated) _state.value = State.Done(report)
    }

    /** The user has seen the report, so it does not come back. */
    fun closed() {
        before = Seen(current.code, current.name, BuiltInPlugin.all.map { it.id }.toSet(), shippedVersions(), WhatsNew.all(app.assets).map { it.id }.toSet()).also { write(KEY_SEEN, it) }
        _state.value = State.Idle
    }

    private fun shippedVersions(): Map<String, Int> = ContentLibrary.catalog.packs.associate { it.id to it.version }

    private fun check(show: Boolean): Report {
        val was = before ?: Seen()
        val news = if (show) WhatsNew.since(WhatsNew.all(app.assets), was.news, was.code) else emptyList()
        val packs = ContentLibrary.state.value.packs
        val files = ContentLibrary.files()
        val refused = LinkedHashMap<String, String>()
        val own = files.mapIndexedNotNull { i, file ->
            if (show) _state.value = State.Checking(file.name, i, files.size, news)
            line(file, on = packs.firstOrNull { it.id == file.id }?.let { it.enabled || it.blocked } != false) { refused[file.id] = it }
        }
        // Someone may have installed or deleted a file meanwhile; what they installed was checked then.
        val still = ContentLibrary.files()
        val out = refused.filterKeys { id -> still.firstOrNull { it.id == id } == files.firstOrNull { it.id == id } }
        ContentLibrary.block(out.keys)
        write(KEY_REFUSED, out)
        _refused.value = out
        follow(ContentLibrary.state.value.blocked)
        return Report(was.name, current.name, builtIn(was) + moved(files) + own.sortedBy { it.group } + shipped(was, packs, files.map { it.id }.toSet() - out.keys), news)
    }

    private fun builtIn(was: Seen): List<Line> = BuiltInPlugin.all.map { p ->
        // Its own code failed on this version. What it saved stays, and the next start tries again.
        if (p.id in app.failedPlugins) return@map Line(tr("Part of the app"), p.name, failedStatus().detail, Outcome.NOT_INSTALLED)
        val detail = when {
            was.plugins != null && p.id !in was.plugins -> tr("New in this version")
            !app.isOn(p.id) -> tr("Installed, switched off by you")
            else -> tr("Installed")
        }
        Line(tr("Part of the app"), p.name, detail, Outcome.INSTALLED)
    }

    /** Plugins the person uses that were part of the app and now have to be installed. */
    private fun moved(files: List<ContentPack>): List<Line> = FormerPlugins.missing(files.map { it.id }.toSet(), app::settingsOf).map { f ->
        Line(
            tr("Part of the app"), f.name,
            tr("Now a plugin of its own, in the file {0}", f.packId + ".fittrack") + "\n" + tr("Install the file and it goes on as before: what it recorded and the pairing are still here."),
            Outcome.NOT_INSTALLED,
        )
    }

    /** What came of a file the user installed. [refuse] is told why when this version cannot use it. */
    private fun line(pack: ContentPack, on: Boolean, refuse: (String) -> Unit): Line? {
        val group = if (pack.isPlugin) tr("Plugins you installed") else Backup.packGroup(pack)
        val name = pack.text(pack.name)
        // Anything a plugin does wrong, running out of memory included, is a reason to refuse it, not to crash.
        val problems = try {
            when {
                pack.isPlugin && apiOf(pack) > PluginSections.API -> listOf(tr("It was made for a newer version of KinAttic."))
                pack.isPlugin -> PluginConformance.broken(pack, installedBefore = true).map { tr("Failed check: {0}", it.title) }
                pack.isLanguagePack -> LanguageConformance.check(pack).failed.map { tr("Failed check: {0}", it.title) }
                else -> emptyList()
            }
        } catch (e: Throwable) {
            Log.w("update", "could not check ${pack.id}", e)
            listOf(tr("It could not be tried out."))
        }
        if (problems.isNotEmpty()) {
            val why = problems.joinToString("\n")
            refuse(why)
            return Line(group, name, tr("Switched off, because it does not work with this version. What it recorded stays. Install a newer file of it to use it again.") + "\n" + why, Outcome.NOT_INSTALLED)
        }
        val items = pack.counts.values.sum()
        val unusable = Backup.unusableItems(pack)
        return when {
            items == 0 -> Line(group, name, tr("This content file is damaged or incomplete."), Outcome.NOT_INSTALLED)
            unusable >= items -> Line(group, name, tr("Nothing this version of the app can use"), Outcome.NOT_INSTALLED)
            unusable > 0 -> Line(group, name, tr("{0} of {1} items can't be used by this version", unusable, items), Outcome.PARTLY)
            !on -> Line(group, name, tr("Works with this version, switched off by you"), Outcome.INSTALLED)
            else -> Line(group, name, tr("Works with this version"), Outcome.INSTALLED)
        }
    }

    /** The plugin API a file asks for; 0 when it does not say. */
    private fun apiOf(pack: ContentPack): Int =
        PluginSections.all.flatMap { pack.content[it].orEmpty() }.maxOfOrNull { (it["api"] as? JsonPrimitive)?.intOrNull ?: 0 } ?: 0

    /** The content and languages that come with the app. */
    private fun shipped(was: Seen, packs: List<InstalledPack>, ownFiles: Set<String>): List<Line> = ContentLibrary.catalog.packs.mapNotNull { e ->
        val old = was.packs[e.id]
        val have = packs.firstOrNull { it.id == e.id }
        val mine = e.id in ownFiles
        val group = tr("Content that comes with the app")
        val name = (if (mine) null else have?.pack)?.let { it.text(it.name) } ?: ContentLibrary.original(e).let { it.text(it.name) }
        fun line(detail: String, o: Outcome = Outcome.INSTALLED) = Line(group, name, detail, o)
        // Only worth a word when the update had something new for it.
        val unknown = old == null && !e.external && was.plugins == null
        val newer = !unknown && old != e.version
        when {
            mine -> if (newer) line(tr("Version {0} was left out, because you have your own version of it. You can put the original back in Plugins and content.", e.version), Outcome.NOT_INSTALLED) else null
            have == null -> if (newer) line(tr("Version {0} was left out, because you deleted it. You can put it back in Plugins and content.", e.version), Outcome.NOT_INSTALLED) else null
            have.version < e.version -> line(tr("Version {0} could not be saved, so version {1} is still used. Is the phone full? The app tries again the next time it starts.", e.version, have.version), Outcome.NOT_INSTALLED)
            else -> line(change(e, old, newer))
        }
    }

    private fun change(e: CatalogEntry, old: Int?, newer: Boolean): String = when {
        !newer -> tr("Version {0}", e.version)
        old == null -> tr("New in this version")
        else -> tr("Updated from version {0} to {1}", old, e.version)
    }

    /** For [ContentLibrary.state]: forgets a refusal once the file was replaced by one that works, or deleted. */
    fun follow(blocked: Set<String>) {
        val left = _refused.value.filterKeys { it in blocked }
        if (left.size == _refused.value.size) return
        write(KEY_REFUSED, left)
        _refused.value = left
    }

    private inline fun <reified T> read(key: String): T? = prefs.getString(key)?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }
    private inline fun <reified T> write(key: String, value: T) = prefs.putString(key, json.encodeToString(value))

    companion object {
        /** Neither "app." nor "plugin.", so it stays out of backups. */
        internal const val PREFS = "update"
        internal const val KEY_SEEN = "seen"
        private const val KEY_REFUSED = "refused"
        private const val KEY_AGAIN = "again"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** After a backup was restored: what is installed now may be something else. */
        fun checkAgain(context: Context) = prefsNamed(context, PREFS).putString(KEY_AGAIN, "1")

        fun versionOf(context: Context): Version {
            val p = context.packageManager.getPackageInfo(context.packageName, 0)
            return Version(PackageInfoCompat.getLongVersionCode(p), p.versionName ?: "?")
        }
    }
}
