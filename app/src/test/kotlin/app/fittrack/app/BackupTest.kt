package app.fittrack.app

import android.content.Context
import org.robolectric.RuntimeEnvironment
import app.fittrack.content.ContentLibrary
import app.fittrack.homegym.catalog.ExerciseCatalog
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.RetractionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Export everything, wipe it, restore: files and plugin settings come back as they were. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupTest {
    @Test
    fun roundTrip() {
        val app = RuntimeEnvironment.getApplication() as FitTrackApp
        File(app.filesDir, "records.jsonl").writeText("{\"a\":1}\n{\"b\":2}\n")
        File(app.filesDir, "homegym").apply { mkdirs() }.resolve("s1.json").writeText("gym")
        val prefs = app.getSharedPreferences("plugin.test", Context.MODE_PRIVATE)
        prefs.edit().putString("device", "AA|Strap").putInt("n", 3).putBoolean("on", true).commit()
        app.getSharedPreferences("planner.secrets", Context.MODE_PRIVATE).edit().putString("k", "secret").commit()

        val bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        assertEquals(2, Backup.inspect(ByteArrayInputStream(bytes)).records)

        // Change things after the backup: these must be undone by the restore.
        File(app.filesDir, "records.jsonl").writeText("")
        File(app.filesDir, "stray.json").writeText("x")
        prefs.edit().clear().putString("other", "y").commit()

        Backup.restore(app, ByteArrayInputStream(bytes))
        assertEquals("{\"a\":1}\n{\"b\":2}\n", File(app.filesDir, "records.jsonl").readText())
        assertEquals("gym", File(app.filesDir, "homegym/s1.json").readText())
        assertFalse(File(app.filesDir, "stray.json").exists())
        assertEquals("AA|Strap", prefs.getString("device", null))
        assertEquals(3, prefs.getInt("n", 0))
        assertEquals(true, prefs.getBoolean("on", false))
        assertNull(prefs.getString("other", null))
    }

    @Test(expected = java.io.IOException::class)
    fun rejectsOtherZips() {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { it.putNextEntry(java.util.zip.ZipEntry("x.txt")); it.write(1) }
        Backup.inspect(ByteArrayInputStream(out.toByteArray()))
    }
}

/** Versioned backups: installed content and data areas this version can't use are reported and left out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupCompatibilityTest {
    private val app get() = RuntimeEnvironment.getApplication() as FitTrackApp
    private val json = kotlinx.serialization.json.Json { encodeDefaults = true }

    /** A real ride workout from the starter pack, so the item itself is readable. */
    private val ride: String by lazy {
        val e = ContentLibrary.catalog.packs.first { it.id == "rides-starter" }
        val text = checkNotNull(javaClass.getResourceAsStream("/app/fittrack/content/" + e.file)).bufferedReader().readText()
        org.json.JSONObject(text).getJSONObject("content").getJSONArray("rideWorkouts").getJSONObject(0).toString()
    }

    private fun pack(id: String, version: Int, formatVersion: Int = 1, section: String = "rideWorkouts", item: String = ride) =
        """{"format":"fittrack-pack","formatVersion":$formatVersion,"id":"$id","version":$version,"name":"Pack $id","content":{"$section":[$item]}}"""

    private fun packs() = File(app.filesDir, "content/packs").apply { mkdirs() }

    /** Rewrites one entry of a backup zip. */
    private fun edit(zip: ByteArray, name: String, change: (String) -> String): ByteArray {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { w ->
            java.util.zip.ZipInputStream(ByteArrayInputStream(zip)).use { r ->
                while (true) {
                    val e = r.nextEntry ?: break
                    val bytes = r.readBytes()
                    w.putNextEntry(java.util.zip.ZipEntry(e.name))
                    w.write(if (e.name == name) change(bytes.decodeToString()).toByteArray() else bytes)
                    w.closeEntry()
                }
            }
        }
        return out.toByteArray()
    }

    @Test
    fun reportsWhatComesBackAndWhatCannot() {
        val shipped = ContentLibrary.catalog.packs.first { !it.external }
        val record = json.encodeToString(Record.serializer(),
            RetractionRecord(Provenance("x", "1"), "r1", 1L))
        File(app.filesDir, "records.jsonl").writeText("$record\n{\"type\":\"from.the.future\"}\n")
        packs().resolve("my-ride-1.json").writeText(pack("my-ride-1", 3))
        packs().resolve("future-format.json").writeText(pack("future-format", 1, formatVersion = 99))
        packs().resolve("odd-sections.json").writeText(pack("odd-sections", 1, section = "holograms"))
        packs().resolve("${shipped.id}.json").writeText(pack(shipped.id, shipped.version))
        File(app.filesDir, "content/state.json").writeText(
            """{"formatVersion":1,"files":[{"id":"my-ride-1","version":3,"installedMs":1},{"id":"future-format","version":1,"installedMs":1}],"defaults":{"future-format":1}}""")
        File(app.filesDir, "homegym").apply { mkdirs() }.resolve("s1.json").writeText("gym")
        app.getSharedPreferences("app.settings", Context.MODE_PRIVATE).edit().putString("language", "de").commit()

        var bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        // Pretend a newer app wrote the gym data in a format this one doesn't know.
        bytes = edit(bytes, "manifest.json") { org.json.JSONObject(it).apply { getJSONObject("areas").put("homegym", 9) }.toString() }

        val preview = Backup.preview(app, ByteArrayInputStream(bytes))
        fun fate(name: String) = preview.lines.first { it.name == name }.fate
        assertEquals(Backup.Fate.RESTORED, fate("Pack my-ride-1"))
        assertEquals(Backup.Fate.SKIPPED, preview.lines.first { it.name == "future-format" }.fate)
        assertEquals(Backup.Fate.PARTIAL, fate("Pack odd-sections"))
        assertEquals(Backup.Fate.APP_NEWER, fate("Pack ${shipped.id}"))
        assertEquals(Backup.Fate.PARTIAL, preview.lines.first { it.name.startsWith("Activity log") }.fate)
        assertEquals(Backup.Fate.SKIPPED, preview.lines.first { it.name.startsWith("Gym") }.fate)

        // Change things, then restore.
        packs().deleteRecursively()
        app.getSharedPreferences("app.settings", Context.MODE_PRIVATE).edit().putString("language", "en").commit()
        val report = Backup.restore(app, ByteArrayInputStream(bytes))

        assertEquals(preview.lines, report.lines)
        assert(packs().resolve("my-ride-1.json").exists())
        assertFalse(packs().resolve("future-format.json").exists())
        val state = File(app.filesDir, "content/state.json").readText()
        assertFalse(state.contains("future-format"))
        assertFalse(File(app.filesDir, "homegym").exists())
        assertEquals(2, File(app.filesDir, "records.jsonl").readLines().count { it.isNotBlank() }) // unreadable line kept for later
        assertEquals("de", app.getSharedPreferences("app.settings", Context.MODE_PRIVATE).getString("language", null))
        assertEquals(report.lines, Backup.lastRestore(app)!!.lines)
    }

    @Test
    fun namesFilesAndItemsThisVersionCannotRead() {
        File(app.filesDir, "run/runs").apply { mkdirs() }.resolve("broken.json").writeText("{\"id\": 5}")
        File(app.filesDir, "run/runs").resolve("good.json").writeText(BackupFormatsTest.sampleOf(BackupFormats.all.first { it.name == "run" }))
        packs().resolve("half.json").writeText(pack("half", 1).replace("[$ride]", "[$ride, {\"id\": \"x\"}]"))
        app.getSharedPreferences("plugin.future", Context.MODE_PRIVATE).edit().putString("k", "new layout").commit()
        var bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        // A newer app wrote this settings file in a layout this one doesn't know.
        bytes = edit(bytes, "manifest.json") { org.json.JSONObject(it).apply { getJSONObject("settings").put("plugin.future", 2) }.toString() }
        app.getSharedPreferences("plugin.future", Context.MODE_PRIVATE).edit().putString("k", "this phone").commit()

        val steps = ArrayList<Backup.Progress>()
        val prepared = Backup.prepare(app, ByteArrayInputStream(bytes)) { steps += it }
        val runs = prepared.report.lines.first { it.name == "Runs" }
        assertEquals(Backup.Fate.PARTIAL, runs.fate)
        assert("broken.json" in runs.detail && "good.json" !in runs.detail) { runs.detail }
        assertEquals(Backup.Fate.PARTIAL, prepared.report.lines.first { it.name == "Pack half" }.fate)
        assertEquals(Backup.Fate.SKIPPED, prepared.report.lines.first { it.name == "plugin.future" }.fate)
        assert(steps.isNotEmpty() && steps.zipWithNext().all { (a, b) -> b.fraction >= a.fraction } && steps.last().fraction <= 1f) { steps.toString() }

        Backup.apply(app, prepared)
        assertEquals("this phone", app.getSharedPreferences("plugin.future", Context.MODE_PRIVATE).getString("k", null))
        assert(File(app.filesDir, "run/runs/broken.json").exists()) // kept for a later update
    }

    @Test
    fun versionOneBackupsStillRestore() {
        File(app.filesDir, "records.jsonl").writeText("")
        File(app.filesDir, "run").apply { mkdirs() }.resolve("r.json").writeText("run")
        var bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        bytes = edit(bytes, "manifest.json") { org.json.JSONObject(it).apply { put("version", 1); remove("areas"); remove("inventory") }.toString() }
        app.getSharedPreferences("app.settings", Context.MODE_PRIVATE).edit().putString("language", "es-419").commit()
        File(app.filesDir, "run").deleteRecursively()

        val report = Backup.restore(app, ByteArrayInputStream(bytes))
        assertEquals(1, report.summary.formatVersion)
        assertEquals(Backup.Fate.PARTIAL, report.lines.first { it.name.startsWith("App-wide settings") }.fate)
        assertEquals("run", File(app.filesDir, "run/r.json").readText())
        // A version 1 file never held app-wide settings, so the phone's language stays.
        assertEquals("es-419", app.getSharedPreferences("app.settings", Context.MODE_PRIVATE).getString("language", null))
    }

    @Test
    fun defaultFilesComeBackAsTheUserHadThem() {
        ContentLibrary.start(app.filesDir)
        val foods = ContentLibrary.state.value.packs.single { it.id == "foods-common" }.pack
        ContentLibrary.install(foods.copy(name = "My foods"))
        ContentLibrary.setEnabled("runs-standard", false)
        ContentLibrary.delete("rides-short")
        ContentLibrary.removeItem("exercises", "bench_press_bb")
        val before = File(app.filesDir, "content/state.json").readText()
        val bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()

        // A new phone: the app has installed its default files before the restore.
        File(app.filesDir, "content").deleteRecursively()
        ContentLibrary.start(app.filesDir)
        val report = Backup.restore(app, ByteArrayInputStream(bytes))
        assertEquals(Backup.Fate.RESTORED, report.lines.single { it.name == "My foods" }.fate)
        assertEquals(before, File(app.filesDir, "content/state.json").readText())
        ContentLibrary.start(app.filesDir)

        val packs = ContentLibrary.state.value.packs.associateBy { it.id }
        assertEquals("My foods", packs.getValue("foods-common").pack.name)
        assertFalse(packs.getValue("runs-standard").enabled)
        assertNull(packs["rides-short"])
        assertNull(ExerciseCatalog.BUILT_IN.firstOrNull { it.id == "bench_press_bb" })
        assertEquals(setOf("foods-common", "rides-short"), ContentLibrary.restorable.map { it.id }.toSet())
    }

    @Test
    fun aBackupWithAFileThatLeftTheAppIsRestoredWithoutIt() {
        val packs = File(app.filesDir, "content/packs")
        File(packs, "rides-bullwatt.json").writeText(File(packs, "rides-starter.json").readText().replace("rides-starter", "rides-bullwatt"))
        val state = File(app.filesDir, "content/state.json")
        val o = org.json.JSONObject(state.readText())
        o.getJSONArray("files").put(org.json.JSONObject("""{"id":"rides-bullwatt","version":1,"installedMs":5}"""))
        o.getJSONObject("defaults").put("rides-bullwatt", 1)
        state.writeText(o.toString())
        val bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()

        val report = Backup.restore(app, ByteArrayInputStream(bytes))
        assertEquals(Backup.Fate.APP_NEWER, report.lines.single { it.detail == "No longer comes with the app, so it was left out." }.fate)
        ContentLibrary.start(app.filesDir)
        assertNull(ContentLibrary.state.value.packs.firstOrNull { it.id == "rides-bullwatt" })
        assertFalse(File(packs, "rides-bullwatt.json").exists())
    }

    @Test
    fun aBackupFromBeforeContentFilesGetsTheDefaultOnes() {
        File(app.filesDir, "content").deleteRecursively()
        val bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        ContentLibrary.start(app.filesDir)
        Backup.restore(app, ByteArrayInputStream(bytes))
        ContentLibrary.start(app.filesDir)
        assertEquals(ContentLibrary.catalog.packs.map { it.id }, ContentLibrary.state.value.packs.map { it.id })
        assert(packs().resolve("exercises-standard.json").exists())
    }
}
