package app.fittrack.app

import android.content.Context
import app.fittrack.content.ContentLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Sample backups from earlier versions of the app (app/src/test/resources/backup/samples) must keep
 * restoring with nothing left out: every file, record, pack and setting in them is still readable.
 *
 * Each sample holds a file of every kind the app saves, every field filled in, one record of every
 * type. Add a new sample whenever a saved format changes (BackupFormatsTest says when):
 *   ./gradlew :app:testDebugUnitTest --tests '*BackupSamplesTest*' -PwriteBackupSample=<yyyy-mm-dd>
 * Never edit or delete an old one: it stands for backups people already have.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupSamplesTest {
    private val app get() = RuntimeEnvironment.getApplication() as FitTrackApp
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val samples = File(root, "app/src/test/resources/backup/samples")

    @Test
    fun oldBackupsStillRestoreCompletely() {
        System.getProperty("fittrack.writeBackupSample")?.takeIf { it.isNotBlank() }?.let { write(it) }
        val files = samples.listFiles { f -> f.extension == "zip" }.orEmpty().sortedBy { it.name }
        assertTrue("no sample backups in $samples", files.isNotEmpty())
        files.forEach { zip ->
            val report = zip.inputStream().use { Backup.restore(app, it) }
            val bad = report.lines.filter { it.fate == Backup.Fate.SKIPPED || it.fate == Backup.Fate.PARTIAL }
            assertTrue("${zip.name} no longer restores completely:\n" + bad.joinToString("\n") { "${it.group} / ${it.name}: ${it.detail}" }, bad.isEmpty())
            // The newest sample holds every kind of file the app saves today, and all came back.
            if (zip == files.last()) BackupFormats.all.forEach { f ->
                val found = Backup.dataFiles(app.filesDir).any { f.matches(it.relativeTo(app.filesDir).invariantSeparatorsPath) }
                assertTrue("${zip.name}: no \"${f.name}\" file in it; write a new sample", found)
            }
        }
    }

    @Test
    fun everyKindOfFileHasAWorkingSample() {
        BackupFormats.all.forEach { f -> f.read(BackupFormatsTest.sampleOf(f)) }
    }

    /** Fills the app with one file of every kind and writes the backup to samples/<name>.zip. */
    private fun write(name: String) {
        Backup.dataFiles(app.filesDir).forEach { it.delete() }
        val paths = mapOf(
            "records" to "records.jsonl", "ride workout" to "workouts/sample.json",
            "gym session" to "homegym/history/sample.json", "gym routines" to "homegym/routines.json",
            "own exercises" to "homegym/custom_exercises.json", "gym session in progress" to "homegym/active.json",
            "run" to "run/runs/sample.json", "run in progress" to "run/active.json", "run workouts" to "run/workouts.json",
            "outdoor ride" to "bikeride/rides/sample.json", "outdoor ride in progress" to "bikeride/active.json",
            "trainer ride" to "smarttrainer/activities/sample.json", "AI plans" to "planner/plans.json",
            "AI usage" to "planner/usage.json", "AI prompts" to "planner/prompts.json",
            "plugin sport in progress" to "live-sport.json",
        )
        BackupFormats.all.forEach { f ->
            // Watches have a folder each.
            val folder = if (f.area == "watches") "watches/sample" else f.area
            val path = paths[f.name] ?: when (f.name) {
                "record" -> "records.jsonl"
                "band workout route" -> "$folder/tracks/sample.json"
                "band workouts" -> "$folder/workouts.json"
                "band sleep" -> "$folder/sleep.json"
                "band days" -> "$folder/days.json"
                "band files copied" -> "$folder/copied.json"
                "band minutes" -> "$folder/minutes/2026-01-05.csv"
                "band counts" -> "$folder/counts/2026-01-05.csv"
                else -> error("say where a \"${f.name}\" file goes")
            }
            assertTrue("$path is not a \"${f.name}\" path", f.matches(path))
            File(app.filesDir, path).apply { parentFile?.mkdirs() }.writeText(BackupFormatsTest.sampleOf(f))
        }
        // An installed pack (a ride made in the editor) with its state, and some settings.
        val shipped = ContentLibrary.catalog.packs.first { it.id == "rides-starter" }
        val pack = checkNotNull(javaClass.getResourceAsStream("/app/fittrack/content/" + shipped.file)).bufferedReader().readText()
            .replaceFirst("\"rides-starter\"", "\"my-ride-sample\"")
        File(app.filesDir, "content/packs/my-ride-sample.json").apply { parentFile?.mkdirs() }.writeText(pack)
        File(app.filesDir, "content/state.json").writeText("""{"formatVersion":1,"files":[{"id":"my-ride-sample","version":${shipped.version},"installedMs":1767600000000}]}""")
        app.getSharedPreferences("plugin.sample", Context.MODE_PRIVATE).edit().putString("device", "AA:BB|Strap|HEART_RATE").putBoolean("on", true).commit()
        app.getSharedPreferences("app.settings", Context.MODE_PRIVATE).edit().putString("language", "en").commit()
        val bytes = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        samples.mkdirs()
        File(samples, "$name.zip").writeBytes(bytes)
        assertEquals(true, File(samples, "$name.zip").exists())
    }
}
