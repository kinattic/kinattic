package app.fittrack.app

import app.fittrack.app.plugins.guarded
import app.fittrack.plugin.DataFolder
import app.fittrack.plugin.tr
import app.fittrack.run.MadeRuns

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.SearchSources
import app.fittrack.content.Sections
import app.fittrack.plugin.Record
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.pluginkit.PluginSections
import app.fittrack.pluginkit.isPlugin
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Whole-app backup as one ZIP file the user keeps outside the app (Drive, Downloads, a PC),
 * so a reinstall or a new phone can get everything back.
 *
 * Layout (format "fittrack-backup", version 2; version 1 files still restore):
 *  - `manifest.json`  what made the file, when, and an inventory: every file with its size and
 *                     area, the format version of each area, and id + version of each installed
 *                     pack (content packs, sport/device plugins, language packs, rides made in the
 *                     ride editor), so a restore can say what came back and what this version can't use.
 *  - `files/...`      the app's private storage as is: `records.jsonl` (every record from every
 *                     plugin, one JSON object per line, field names from Health Connect / IEEE 1752.1),
 *                     rides, runs, gym sessions, workout library, planner plans.
 *  - `settings.json`  every plugin's and app setting (paired devices, goals, language, Home cards), typed.
 *  - `export/`        copies in open standard formats for other apps, ignored on restore:
 *                     rides as TCX, runs as GPX (both import into Strava, Garmin Connect, etc.).
 *
 * Not included: API keys for the AI planner. They are encrypted with a key that never leaves
 * this phone's keystore, so they could not be read after a reinstall anyway.
 */
object Backup {
    const val FORMAT = "fittrack-backup"
    /** 2: manifest inventory + area versions, app.* settings. Raise when the layout changes. */
    const val VERSION = 2
    private const val MANIFEST = "manifest.json"
    private const val SETTINGS = "settings.json"
    private const val FILES = "files/"
    private const val PACKS = "content/packs/"
    private const val STATE = "content/state.json"
    private val PREFS_PREFIXES = listOf("plugin.", "app.")
    /** Kept out of backups and never replaced: when the last backup and restore were. */
    const val OWN_PREFS = "app.backup"

    /** Top-level entries of filesDir that belong to libraries (such as the map tiles seen lately), not to our data. */
    private val SKIP = setOf("profileInstaller", "profileinstaller_profileWrittenFor_lastUpdateTime.dat", "backup-restore", "mbgl-offline.db", "mbgl-offline.db-journal", "mbgl-offline.db-wal", "mbgl-offline.db-shm")

    /**
     * The app's own data areas (top-level entries of filesDir) and the version of the format each is written in.
     * Raise an area's version when a change means older apps can no longer read it: a restore into
     * an older app then leaves that area out and says so, instead of loading data it would misread.
     * Content packs carry their own versions (pack `version`, `formatVersion`, plugin `api`).
     */
    val AREAS: Map<String, Int> = linkedMapOf("records.jsonl" to 1, "content" to 1, "live-sport.json" to 1)

    /** The same for what plugins save: each says which folders are its own, and how to read them. */
    @Volatile var pluginFolders: List<DataFolder> = emptyList()

    /** Built-in areas and the folders plugins name, with their format versions. */
    fun areas(): Map<String, Int> = AREAS + pluginFolders.associate { it.name to it.format }

    /**
     * Settings files (SharedPreferences) whose layout changed in a way older apps would misread,
     * with their version. Every other file is version 1. Raise a file's version when you change
     * how a value in it is written (for example the saved device list): an older app then keeps
     * its own copy and says so, instead of loading settings it would misread. A newer app must
     * still read every older version.
     */
    val SETTINGS_VERSIONS: Map<String, Int> = emptyMap()

    fun settingsVersion(prefs: String): Int = SETTINGS_VERSIONS[prefs] ?: 1

    private fun areaName(area: String): String = when (area) {
        "records.jsonl" -> tr("Activity log (meals, workouts, weigh-ins, goals)")
        "content" -> tr("Installed content")
        "live-sport.json" -> tr("Activity in progress")
        else -> pluginFolders.firstOrNull { it.name == area }?.label ?: area
    }

    data class Summary(
        val createdEpochMs: Long,
        val appVersion: String,
        val records: Int,
        val files: Int,
        val formatVersion: Int = VERSION,
    )

    /** What happens to one thing in a backup when it is restored. */
    enum class Fate { RESTORED, APP_NEWER, PARTIAL, SKIPPED }

    data class Line(val group: String, val name: String, val detail: String, val fate: Fate)

    /** What a restore brings over and what this version of the app cannot use. */
    data class Report(val summary: Summary, val lines: List<Line>, val restoredEpochMs: Long = 0) {
        val brought: Int get() = lines.count { it.fate != Fate.SKIPPED }
        val skipped: Int get() = lines.count { it.fate == Fate.SKIPPED || it.fate == Fate.PARTIAL }

        fun toJson(): JSONObject = JSONObject()
            .put("created", summary.createdEpochMs).put("app", summary.appVersion).put("records", summary.records)
            .put("files", summary.files).put("format", summary.formatVersion).put("restored", restoredEpochMs)
            .put("lines", JSONArray(lines.map { JSONObject().put("g", it.group).put("n", it.name).put("d", it.detail).put("f", it.fate.name) }))

        companion object {
            fun fromJson(o: JSONObject): Report {
                val arr = o.getJSONArray("lines")
                return Report(
                    Summary(o.optLong("created"), o.optString("app"), o.optInt("records"), o.optInt("files"), o.optInt("format", 1)),
                    (0 until arr.length()).map { i ->
                        val l = arr.getJSONObject(i)
                        Line(l.optString("g"), l.optString("n"), l.optString("d"), runCatching { Fate.valueOf(l.optString("f")) }.getOrDefault(Fate.RESTORED))
                    },
                    o.optLong("restored"),
                )
            }
        }
    }

    fun suggestedName(nowMs: Long = System.currentTimeMillis()): String =
        "fittrack-backup-" + DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm").withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(nowMs)) + ".zip"

    /** Writes the full backup to [out]. Call off the main thread, after [FitTrackApp.dropUnused]. */
    fun export(app: FitTrackApp, out: OutputStream): Summary {
        val files = dataFiles(app.filesDir)
        val records = File(app.filesDir, "records.jsonl").takeIf { it.exists() }?.useLines { l -> l.count { it.isNotBlank() } } ?: 0
        val summary = Summary(System.currentTimeMillis(), appVersion(app), records, files.size)
        ZipOutputStream(out.buffered()).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            put(MANIFEST, manifest(app, summary, files).toString(2).toByteArray())
            files.forEach { f ->
                zip.putNextEntry(ZipEntry(FILES + f.relativeTo(app.filesDir).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            put(SETTINGS, settingsJson(app).toString(2).toByteArray())
            app.plugins.forEach { p ->
                p.guarded("exports", emptyList()) { exports() }.forEach { e -> runCatching { put("export/${e.path}", e.text().toByteArray()) } }
            }
        }
        return summary
    }

    /** Reads only the manifest. */
    fun inspect(input: InputStream): Summary {
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == MANIFEST) return parseManifest(JSONObject(zip.readBytes().decodeToString()))
            }
        }
        throw IOException(tr("This file is not a KinAttic backup"))
    }

    /** How far a restore has got, for the progress bar: [fraction] 0..1 and what it is doing. */
    data class Progress(val fraction: Float, val step: String)

    /**
     * A backup unpacked and checked, waiting for the user to confirm. [apply] reuses it, so the
     * file is read and checked only once; [discard] it if the user cancels.
     */
    class Prepared internal constructor(internal val staged: Staged, internal val plan: Plan) {
        val report: Report get() = plan.report
    }

    /**
     * Unpacks the backup to a staging folder and checks everything in it, without changing any
     * data. Can take a while for a big backup or new plugins: never call it on the main thread.
     */
    fun prepare(context: Context, input: InputStream, onProgress: (Progress) -> Unit = {}): Prepared {
        val staged = stage(context, input) { f -> onProgress(Progress(f * 0.4f, tr("Reading the backup..."))) }
        try {
            val plan = analyse(staged, settingsNames(context), context.filesDir) { f, step -> onProgress(Progress(0.4f + f * 0.6f, step)) }
            return Prepared(staged, plan)
        } catch (e: Exception) {
            staged.dir.deleteRecursively()
            throw e
        }
    }

    fun discard(prepared: Prepared) { prepared.staged.dir.deleteRecursively() }

    /** Everything a restore of this file would do, without changing anything. */
    fun preview(context: Context, input: InputStream): Report {
        val p = prepare(context, input)
        discard(p)
        return p.report
    }

    /**
     * Replaces all app data with the prepared backup's, except what this version cannot use, and
     * returns the report. Only moves files, so it is quick. Off the main thread, then [restart].
     */
    fun apply(context: Context, prepared: Prepared, nowMs: Long = System.currentTimeMillis()): Report {
        val staged = prepared.staged
        val plan = prepared.plan
        try {
            check(staged.dir.exists()) { "This backup was already used or discarded" }
            plan.leaveOut.forEach { File(staged.dir, it).deleteRecursively() }
            dropPacksFromState(File(staged.dir, STATE), plan.droppedPacks)

            // Point of no return: swap the files, then the settings.
            dataTopLevel(context.filesDir).forEach { it.deleteRecursively() }
            staged.dir.listFiles().orEmpty().forEach { src ->
                val dst = File(context.filesDir, src.name)
                if (!src.renameTo(dst)) { src.copyRecursively(dst, overwrite = true) }
            }
            restoreSettings(context, staged.settings ?: JSONObject(), replaceApp = staged.summary.formatVersion >= 2, keep = plan.leaveOutSettings)
            val report = plan.report.copy(restoredEpochMs = nowMs)
            context.getSharedPreferences(OWN_PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_RESTORE, report.toJson().toString()).commit()
            UpdateCheck.checkAgain(context)
            return report
        } finally {
            staged.dir.deleteRecursively()
        }
    }

    /** [prepare] and [apply] in one go (tests, and callers that need no confirmation). */
    fun restore(context: Context, input: InputStream, nowMs: Long = System.currentTimeMillis()): Report =
        apply(context, prepare(context, input), nowMs)

    const val KEY_LAST_RESTORE = "lastRestore"

    /** The report of the last restore on this phone, if any. */
    fun lastRestore(context: Context): Report? =
        context.getSharedPreferences(OWN_PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_RESTORE, null)
            ?.let { runCatching { Report.fromJson(JSONObject(it)) }.getOrNull() }

    /** Starts the app afresh so every plugin reloads the restored data. */
    fun restart(context: Context) {
        val intent = Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java))
        context.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }

    /**
     * Resets the app: Android itself deletes all its files, settings, databases, keys, caches and permissions, and
     * ends the process, so nothing still running can write old data back. Does not return when it works; false when
     * Android refuses.
     */
    fun eraseEverything(context: Context): Boolean =
        context.applicationContext.getSystemService(ActivityManager::class.java).clearApplicationUserData()

    // ---- reading a backup ----

    internal class Staged(val dir: File, val summary: Summary, val manifest: JSONObject, val settings: JSONObject?)

    internal class Plan(val report: Report, val leaveOut: List<String>, val droppedPacks: Set<String>, val leaveOutSettings: Set<String>)

    private fun stage(context: Context, input: InputStream, onProgress: (Float) -> Unit = {}): Staged {
        val dir = File(context.cacheDir, "backup-restore").apply { deleteRecursively(); mkdirs() }
        try {
            var manifest: JSONObject? = null
            var settings: JSONObject? = null
            var expected = 0
            var seen = 0
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    seen++
                    if (expected > 0 && seen % 20 == 0) onProgress((seen.toFloat() / expected).coerceAtMost(1f))
                    when {
                        e.isDirectory -> Unit
                        e.name == MANIFEST -> manifest = JSONObject(zip.readBytes().decodeToString()).also { expected = it.optInt("files") + 2 }
                        e.name == SETTINGS -> settings = JSONObject(zip.readBytes().decodeToString())
                        e.name.startsWith(FILES) -> {
                            val target = File(dir, e.name.removePrefix(FILES))
                            // Refuse entries that would land outside the staging folder ("../").
                            if (!target.canonicalPath.startsWith(dir.canonicalPath + File.separator)) throw IOException("Bad entry ${e.name}")
                            target.parentFile?.mkdirs()
                            target.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }
            val m = manifest ?: throw IOException(tr("This file is not a KinAttic backup"))
            onProgress(1f)
            return Staged(dir, parseManifest(m), m, settings)
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
    }

    private val knownSections = Sections.all.toSet() + PluginSections.all

    /** Works out, for every area and installed pack in the staged backup, whether this version can use it. */
    private fun analyse(s: Staged, settingsName: (String) -> String, current: File, onProgress: (Float, String) -> Unit = { _, _ -> }): Plan {
        val total = s.dir.walkTopDown().count { it.isFile }.coerceAtLeast(1)
        var done = 0
        var lastShown = -1
        val tick: (String) -> Unit = { step ->
            done++
            val pct = done * 100 / total
            if (pct != lastShown) { lastShown = pct; onProgress(done.toFloat() / total, step) }
        }
        val lines = ArrayList<Line>()
        val leaveOutSettings = HashSet<String>()
        val leaveOut = ArrayList<String>()
        val dropped = HashSet<String>()
        val areaVersions = s.manifest.optJSONObject("areas")
        val data = tr("Data")

        val known = areas()
        s.dir.listFiles().orEmpty().sortedBy { known.keys.indexOf(it.name).let { i -> if (i < 0) Int.MAX_VALUE else i } }.forEach { top ->
            val area = top.name
            val have = known[area]
            val theirs = areaVersions?.optInt(area, 1) ?: 1
            when {
                have == null -> lines += Line(data, area, tr("Not used by this version; kept for when the app is updated."), Fate.PARTIAL)
                theirs > have -> { leaveOut += area; lines += Line(data, areaName(area), tr("Made by a newer version of KinAttic (format {0}). Update the app to bring it back.", theirs), Fate.SKIPPED) }
                else -> {
                    val result = checkFiles(top, s.dir, tick)
                    when {
                        area == "records.jsonl" && result.badItems == 0 -> lines += Line(data, areaName(area), tr("{0} records", result.goodItems), Fate.RESTORED)
                        area == "records.jsonl" -> lines += Line(data, areaName(area), tr("{0} records; {1} this version can't read are kept for when the app is updated", result.goodItems, result.badItems), Fate.PARTIAL)
                        area == "content" -> {
                            analysePacks(top, File(current, "content/packs"), lines, leaveOut, dropped, tick)
                            if (result.badFiles.isNotEmpty()) lines += Line(tr("Installed content"), areaName(area), unreadable(result), Fate.PARTIAL)
                        }
                        result.badFiles.isNotEmpty() -> lines += Line(data, areaName(area), unreadable(result), Fate.PARTIAL)
                        result.files > 0 -> lines += Line(data, areaName(area), tr("{0} files", result.files), Fate.RESTORED)
                    }
                }
            }
        }
        analyseSettings(s, lines, leaveOutSettings, settingsName)
        return Plan(Report(s.summary, lines), leaveOut, dropped, leaveOutSettings)
    }

    private class FileCheck(val files: Int, val badFiles: List<String>, val goodItems: Int, val badItems: Int)

    /**
     * Reads every file of an area with the app's own readers ([BackupFormats]). Files no entry
     * describes are restored without a check (installed packs are checked by [analysePacks]).
     */
    private fun checkFiles(top: File, root: File, tick: (String) -> Unit): FileCheck {
        val files = if (top.isFile) listOf(top) else top.walkTopDown().filter { it.isFile }.toList()
        val bad = ArrayList<String>()
        var good = 0; var badItems = 0
        val step = tr("Checking {0}...", areaName(top.name))
        files.forEach { f ->
            val path = f.relativeTo(root).invariantSeparatorsPath
            if (!BackupFormats.checkedElsewhere(path)) tick(step)
            val format = BackupFormats.of(path) ?: return@forEach
            if (format.lines) {
                // Streamed: the activity log can be large.
                f.useLines { seq -> seq.filter { it.isNotBlank() }.forEach { l -> if (runCatching { format.readLine(l) }.isSuccess) good++ else badItems++ } }
            } else if (runCatching { format.read(f.readText()) }.isFailure) bad += path
        }
        return FileCheck(files.size, bad, good, badItems)
    }

    private fun unreadable(c: FileCheck): String =
        tr("{0} files; {1} this version can't read are kept for when the app is updated:", c.files, c.badFiles.size) + " " +
            c.badFiles.take(5).joinToString { it.substringAfterLast('/') } + if (c.badFiles.size > 5) " …" else ""

    /**
     * Settings files carry versions too ([SETTINGS_VERSIONS]). One written in a newer layout is left out and
     * named; the rest come back. Version 1 backups had no app-wide settings, so the phone keeps its own.
     */
    private fun analyseSettings(s: Staged, lines: MutableList<Line>, leaveOut: MutableSet<String>, settingsName: (String) -> String) {
        val st = s.settings ?: return
        val group = tr("Settings")
        val versions = s.manifest.optJSONObject("settings")
        var n = 0
        st.keys().asSequence().filter(::ours).sorted().forEach { name ->
            val theirs = versions?.optInt(name, 1) ?: 1
            if (theirs > settingsVersion(name)) {
                leaveOut += name
                lines += Line(group, settingsName(name), tr("Made by a newer version of KinAttic (format {0}). Update the app to bring it back.", theirs), Fate.SKIPPED)
            } else n += st.optJSONObject(name)?.length() ?: 0
        }
        lines += Line(group, group, tr("{0} settings (paired devices, goals, preferences)", n), Fate.RESTORED)
        if (s.summary.formatVersion < 2) {
            lines += Line(group, tr("App-wide settings (language, theme, Home cards, order)"),
                tr("Backups this old don't hold them, so this phone's own are kept."), Fate.PARTIAL)
        }
    }

    /**
     * [installed]: this phone's own pack files. A pack identical to one installed here passed the
     * checks when it was installed, so it is not tried out again (plugin checks can take seconds).
     */
    private fun analysePacks(content: File, installed: File, lines: MutableList<Line>, leaveOut: MutableList<String>, dropped: MutableSet<String>, tick: (String) -> Unit) {
        val own = runCatching {
            val a = JSONObject(File(content, "state.json").readText()).getJSONArray("files")
            (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("own") }.map { it.optString("id") }
        }.getOrDefault(emptyList())
        File(content, "packs").listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }.forEach { f ->
            val id = f.name.removeSuffix(".json")
            val text = f.readText()
            val pack = try {
                ContentPack.parse(text)
            } catch (e: ContentException) {
                leaveOut += PACKS + f.name; dropped += id
                lines += Line(tr("Installed content"), id, e.message ?: tr("This content file is damaged or incomplete."), Fate.SKIPPED)
                return@forEach
            }
            val group = packGroup(pack)
            val name = pack.text(pack.name)
            tick(tr("Checking {0}...", name))
            val sameAsHere = runCatching { File(installed, f.name).readText() == text }.getOrDefault(false)
            val problem = if (sameAsHere) null else runCatching { PluginConformance.require(pack, installedBefore = true) }.exceptionOrNull()
            // The user's own version of a default file always comes back, whatever this app has.
            val shipped = ContentLibrary.catalog.packs.firstOrNull { it.id == pack.id && it.id !in own }
            val unknown = unusableItems(pack)
            lines += when {
                problem != null -> {
                    leaveOut += PACKS + f.name; dropped += pack.id
                    Line(group, name, tr("Version {0} does not pass this version's checks, so it was left out.", pack.version) + "\n" + problem.message.orEmpty(), Fate.SKIPPED)
                }
                pack.id in ContentLibrary.retired && pack.id !in own -> {
                    leaveOut += PACKS + f.name; dropped += pack.id
                    Line(group, name, tr("No longer comes with the app, so it was left out."), Fate.APP_NEWER)
                }
                shipped != null && (shipped.version > pack.version || !shipped.external && shipped.version == pack.version) ->
                    Line(group, name, tr("Backup has version {0}; this app already has version {1}.", pack.version, shipped.version), Fate.APP_NEWER)
                unknown > 0 -> Line(group, name, tr("Version {0}; {1} items this version can't use are kept for when the app is updated.", pack.version, unknown), Fate.PARTIAL)
                else -> Line(group, name, tr("Version {0}", pack.version), Fate.RESTORED)
            }
        }
    }

    /** The heading an installed file goes under in reports. */
    internal fun packGroup(pack: ContentPack): String = when {
        Sections.LANGUAGES in pack.content -> tr("Language packs")
        pack.isPlugin -> tr("Plugins")
        pack.id.startsWith("my-ride-") -> tr("My rides")
        pack.id.startsWith(MadeRuns.runs.prefix) -> tr("My runs")
        pack.id.startsWith(MadeRuns.plans.prefix) -> tr("My training plans")
        pack.id.startsWith(SearchSources.PREFIX) -> tr("My search sources")
        else -> tr("Content packs")
    }

    /** How many items of a pack this version cannot use. */
    internal fun unusableItems(pack: ContentPack): Int =
        pack.content.filterKeys { it !in knownSections }.values.sumOf { it.size } + unreadableItems(pack)

    /** Items of known sections that this version's readers skip (they stay in the file). */
    private fun unreadableItems(pack: ContentPack): Int = pack.content.entries.sumOf { (name, items) ->
        val section = BackupFormats.sections[name] ?: return@sumOf 0
        (items.size - runCatching { section.read(pack).size }.getOrDefault(0)).coerceAtLeast(0)
    }

    /** Takes packs that were left out off the installed list, so a default pack is installed afresh. */
    private fun dropPacksFromState(state: File, ids: Set<String>) {
        if (ids.isEmpty() || !state.exists()) return
        runCatching {
            val o = JSONObject(state.readText())
            o.optJSONArray("files")?.let { arr ->
                o.put("files", JSONArray((0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("id") !in ids }))
            }
            o.optJSONObject("defaults")?.let { d -> ids.forEach { d.remove(it) } }
            state.writeText(o.toString(1))
        }
    }

    // ---- details ----

    private fun dataTopLevel(dir: File): List<File> = dir.listFiles().orEmpty().filter { it.name !in SKIP }

    internal fun dataFiles(dir: File): List<File> =
        dataTopLevel(dir).flatMap { top -> top.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.toList() }

    internal fun appVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"

    private fun manifest(context: Context, s: Summary, files: List<File>): JSONObject {
        val inventory = JSONArray()
        files.forEach { f ->
            val path = f.relativeTo(context.filesDir).invariantSeparatorsPath
            val entry = JSONObject().put("path", FILES + path).put("bytes", f.length()).put("area", path.substringBefore('/'))
            if (path.startsWith(PACKS) && path.endsWith(".json")) runCatching { ContentPack.parse(f.readText()) }.getOrNull()?.let { p ->
                entry.put("pack", JSONObject().put("id", p.id).put("version", p.version).put("formatVersion", p.formatVersion)
                    .put("name", p.name).put("sections", JSONArray(p.content.keys.toList())))
            }
            inventory.put(entry)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("app", "FitTrack")
            .put("appVersion", s.appVersion)
            .put("created", Instant.ofEpochMilli(s.createdEpochMs).toString())
            .put("createdEpochMs", s.createdEpochMs)
            .put("records", s.records)
            .put("files", s.files)
            .put("recordsFormat", "JSON Lines, one app.fittrack.plugin.Record per line")
            .put("packFormatVersion", ContentPack.FORMAT_VERSION)
            .put("pluginApi", PluginSections.API)
            .put("areas", JSONObject(areas() as Map<*, *>))
            .put("settings", JSONObject(prefsNames(context).sorted().associateWith { settingsVersion(it) } as Map<*, *>))
            .put("inventory", inventory)
            .put("exports", JSONObject().put("rides", "TCX (Garmin Training Center XML v2)").put("runs", "GPX 1.1").put("outdoor-rides", "GPX 1.1"))
    }

    private fun parseManifest(m: JSONObject): Summary {
        if (m.optString("format") != FORMAT) throw IOException(tr("This file is not a KinAttic backup"))
        if (m.optInt("version") > VERSION) throw IOException(tr("This backup was made by a newer version of KinAttic; update the app first"))
        return Summary(m.optLong("createdEpochMs"), m.optString("appVersion"), m.optInt("records"), m.optInt("files"), m.optInt("version", 1))
    }

    /** A readable name for a settings file: the plugin's name, or the file name. */
    private fun settingsNames(context: Context): (String) -> String {
        val plugins = (context.applicationContext as? FitTrackApp)?.let { app ->
            runCatching { app.pluginNames().mapKeys { "plugin." + it.key } }.getOrNull()
        }.orEmpty()
        return { name -> plugins[name]?.let { tr(it) } ?: name }
    }

    private fun ours(name: String) = name != OWN_PREFS && PREFS_PREFIXES.any { name.startsWith(it) }

    private fun prefsNames(context: Context): List<String> =
        File(context.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
            .map { it.name.removeSuffix(".xml") }
            .filter(::ours)

    /** { "plugin.x": { "key": { "type": "string", "value": ... } } } so types survive the trip. */
    private fun settingsJson(context: Context): JSONObject {
        val out = JSONObject()
        prefsNames(context).sorted().forEach { name ->
            val values = JSONObject()
            context.getSharedPreferences(name, Context.MODE_PRIVATE).all.toSortedMap().forEach { (k, v) ->
                val entry = when (v) {
                    is String -> JSONObject().put("type", "string").put("value", v)
                    is Boolean -> JSONObject().put("type", "boolean").put("value", v)
                    is Int -> JSONObject().put("type", "int").put("value", v)
                    is Long -> JSONObject().put("type", "long").put("value", v)
                    is Float -> JSONObject().put("type", "float").put("value", v.toDouble())
                    is Set<*> -> JSONObject().put("type", "stringSet").put("value", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                entry?.let { values.put(k, it) }
            }
            out.put(name, values)
        }
        return out
    }

    /**
     * Version 1 backups only held `plugin.*` settings: restoring one keeps this phone's app-wide
     * settings (language, Home cards) rather than wiping them. Files in [keep] were written in a
     * newer layout: this phone keeps its own copy.
     */
    private fun restoreSettings(context: Context, json: JSONObject, replaceApp: Boolean, keep: Set<String>) {
        val wanted: (String) -> Boolean = { ours(it) && it !in keep && (replaceApp || it.startsWith("plugin.")) }
        val names = prefsNames(context).filter(wanted).toSet() + json.keys().asSequence().filter(wanted).toSet()
        names.forEach { name ->
            val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            val values = json.optJSONObject(name)
            values?.keys()?.forEach { k ->
                val e = values.getJSONObject(k)
                when (e.optString("type")) {
                    "string" -> edit.putString(k, e.getString("value"))
                    "boolean" -> edit.putBoolean(k, e.getBoolean("value"))
                    "int" -> edit.putInt(k, e.getInt("value"))
                    "long" -> edit.putLong(k, e.getLong("value"))
                    "float" -> edit.putFloat(k, e.getDouble("value").toFloat())
                    "stringSet" -> {
                        val arr = e.getJSONArray("value")
                        edit.putStringSet(k, (0 until arr.length()).map { arr.getString(it) }.toSet())
                    }
                }
            }
            edit.commit()
        }
    }
}

/** Opens a document picked with the system file picker. */
internal fun Context.openOut(uri: Uri): OutputStream =
    contentResolver.openOutputStream(uri, "wt") ?: throw IOException(tr("Cannot write to the chosen file"))

internal fun Context.openIn(uri: Uri): InputStream =
    contentResolver.openInputStream(uri) ?: throw IOException(tr("Cannot read the chosen file"))
