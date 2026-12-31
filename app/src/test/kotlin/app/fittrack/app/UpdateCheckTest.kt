package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fittrack.app.UpdateCheck.Outcome
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.UpdateReportDialog
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.pluginkit.PluginSections
import app.fittrack.run.android.RunPlugin
import app.fittrack.ui.FitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The check of everything installed on the first start of a new version, and the pop-up about it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class UpdateCheckTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private fun example(name: String) = File(root, "plugins/examples/$name.fittrack").readText()
    /** A plugin written for an API this app does not have. */
    private fun fromTheFuture(name: String) = example(name).replaceFirst(Regex("\"api\"\\s*:\\s*\\d+"), "\"api\": ${PluginSections.API + 1}")

    /** Puts a file on the phone the way an earlier version had installed it, past today's checks. */
    private fun installedEarlier(text: String) {
        val pack = ContentPack.parse(text)
        ContentLibrary.start(app.filesDir, mayInstall = {})
        ContentLibrary.install(pack)
    }

    /** The first start of [version] with what is on the phone. */
    private fun start(version: Long): UpdateCheck {
        val check = UpdateCheck(app, UpdateCheck.Version(version, "0.1.$version"))
        check.rememberVersionBefore()
        ContentLibrary.start(app.filesDir, PluginConformance::require, check.refused.value.keys)
        check.run()
        return check
    }

    private fun report(c: UpdateCheck) = (c.state.value as UpdateCheck.State.Done).report
    private fun UpdateCheck.Report.line(name: String) = lines.single { it.name == name }

    @Test fun `a fresh install and an ordinary start say nothing`() {
        assertEquals(UpdateCheck.State.Idle, app.updateCheck.state.value)
        val v = UpdateCheck.versionOf(app).code
        assertEquals(UpdateCheck.State.Idle, start(v).state.value)
        assertEquals(UpdateCheck.State.Idle, start(v).state.value)
    }

    @Test fun `what works is listed, what does not is switched off with the reason`() {
        installedEarlier(example("tennis"))
        installedEarlier(fromTheFuture("thermometer"))
        val check = start(500)
        val r = report(check)
        assertEquals(BuiltInPlugin.all.size, r.lines.count { it.group == tr("Part of the app") && it.outcome == Outcome.INSTALLED })
        assertEquals(Outcome.INSTALLED, r.line("Tennis").outcome)
        val bad = r.lines.single { it.outcome == Outcome.NOT_INSTALLED }
        assertEquals(tr("Plugins you installed"), bad.group)
        assertTrue(bad.detail, tr("It was made for a newer version of KinAttic.") in bad.detail)
        assertEquals("every shipped pack", ContentLibrary.catalog.packs.size, r.lines.count { it.group == tr("Content that comes with the app") })
        assertTrue(InstalledPlugins.devices.items.isEmpty())
        assertEquals(1, InstalledPlugins.sports.items.size)

        // Still there after the app was closed without reading it, and gone for good once it was read.
        val again = start(500)
        assertEquals(r.lines, report(again).lines)
        again.closed()
        val later = start(500)
        assertEquals(UpdateCheck.State.Idle, later.state.value)
        assertTrue("it stays off", InstalledPlugins.devices.items.isEmpty())
        assertEquals(1, later.refused.value.size)
    }

    @Test fun `what is new since the version before is told once`() {
        val all = WhatsNew.all(app.assets).map { it.id }
        fun before(news: String) = prefsNamed(app, UpdateCheck.PREFS).putString(UpdateCheck.KEY_SEEN, """{"code":327,"name":"0.1.327","plugins":[]$news}""")
        // The version before did not write down what it had shown: its number tells.
        before("")
        val first = report(start(500)).news.map { it.id }
        assertTrue("2026-12-27-1228-plugins-collapsed" in first)
        assertFalse("2026-12-27-1130-log-again-meal" in first)
        // Several releases were skipped: everything missed is there, the newest first.
        before(""","news":[${all.drop(2).joinToString { "\"$it\"" }}]""")
        val check = start(500)
        assertEquals(all.take(2), report(check).news.map { it.id })
        check.closed()
        assertTrue(report(start(501)).news.isEmpty())
    }

    @Test fun `a plugin that breaks a rule is told which one`() {
        installedEarlier(ContentPack.encode(ContentPack.parse(example("tennis")).copy(author = "")))
        val bad = report(start(500)).lines.single { it.outcome == Outcome.NOT_INSTALLED }
        assertTrue(bad.detail, tr("Failed check: {0}", tr("It has its own id and says who made it")) in bad.detail)
    }

    @Test fun `a refused plugin comes back with a file that works`() {
        installedEarlier(fromTheFuture("thermometer"))
        val check = start(500)
        val id = check.refused.value.keys.single()
        ContentLibrary.install(ContentPack.parse(example("thermometer")))
        check.follow(ContentLibrary.state.value.blocked)
        assertTrue(check.refused.value.isEmpty())
        assertEquals(id, InstalledPlugins.devices.items.single().id)
        check.closed()
        start(500)
        assertEquals("also after a restart", 1, InstalledPlugins.devices.items.size)
    }

    @Test fun `a refused plugin comes back with an app that knows it, off if the user had it off`() {
        installedEarlier(example("tennis"))
        installedEarlier(example("thermometer"))
        val (tennis, thermometer) = listOf("tennis", "thermometer").map { ContentPack.parse(example(it)).id }
        ContentLibrary.setEnabled(thermometer, false)
        prefsNamed(app, UpdateCheck.PREFS).putString("refused", """{"$tennis":"old","$thermometer":"old"}""")
        val check = UpdateCheck(app, UpdateCheck.Version(500, "0.1.500"))
        check.rememberVersionBefore()
        ContentLibrary.start(app.filesDir, PluginConformance::require, check.refused.value.keys)
        assertTrue(InstalledPlugins.sports.items.isEmpty())
        check.run()
        assertEquals(1, InstalledPlugins.sports.items.size)
        assertTrue(InstalledPlugins.devices.items.isEmpty())
        assertEquals(Outcome.INSTALLED, report(check).line(ContentPack.parse(example("thermometer")).name).outcome)
    }

    @Test fun `new versions of content are named, also those left out`() {
        val external = ContentLibrary.catalog.packs.filter { it.external }
        val (updated, deleted, changed) = external
        val before = ContentLibrary.catalog.packs.associate { it.id to it.version } + listOf(updated, deleted, changed).associate { it.id to it.version - 1 } - external.last().id
        ContentLibrary.delete(deleted.id)
        ContentLibrary.install(ContentLibrary.original(changed).copy(author = "Me"))
        prefsNamed(app, UpdateCheck.PREFS).putString(UpdateCheck.KEY_SEEN,
            """{"code":499,"name":"0.1.499","plugins":[${BuiltInPlugin.all.filter { it.id != RunPlugin.ID }.joinToString { "\"${it.id}\"" }}],"packs":{${before.entries.joinToString { "\"${it.key}\":${it.value}" }}}}""")
        val r = report(start(500))
        assertEquals("0.1.499", r.from)
        fun of(id: String) = external.first { it.id == id }.let { e -> r.lines.filter { it.name == ContentLibrary.original(e).name && it.group == tr("Content that comes with the app") }.single() }
        assertEquals(tr("Updated from version {0} to {1}", updated.version - 1, updated.version), of(updated.id).detail)
        assertEquals(Outcome.NOT_INSTALLED, of(deleted.id).outcome)
        assertEquals(Outcome.NOT_INSTALLED, of(changed.id).outcome)
        assertEquals(tr("New in this version"), of(external.last().id).detail)
        assertEquals(tr("New in this version"), r.line(BuiltInPlugin[RunPlugin.ID]!!.name).detail)
        assertEquals("their own version works", 1, r.lines.count { it.group == tr("Content packs") && it.outcome == Outcome.INSTALLED })
    }

    @Test fun `a file with items this version cannot use says how many`() {
        installedEarlier("""{"format":"fittrack-pack","formatVersion":1,"id":"half","name":"Half","content":{"foods":[],"somethingNew":[{"id":"a"}]}}""")
        installedEarlier("""{"format":"fittrack-pack","formatVersion":1,"id":"part","name":"Part","content":{"activities":${activity()},"somethingNew":[{"id":"a"}]}}""")
        val r = report(start(500))
        assertEquals(Outcome.NOT_INSTALLED, r.line("Half").outcome)
        assertEquals(Outcome.PARTLY, r.line("Part").outcome)
        assertEquals(tr("{0} of {1} items can't be used by this version", 1, 2), r.line("Part").detail)
    }

    private fun activity() = ContentLibrary.catalog.packs.first { "activities" in it.contents }
        .let { ContentLibrary.original(it).content.getValue("activities").first() }.let { "[$it]" }

    @Test fun `after a restored backup files are checked again without a pop-up`() {
        app.updateCheck.closed()
        val v = UpdateCheck.versionOf(app).code
        installedEarlier(fromTheFuture("thermometer"))
        UpdateCheck.checkAgain(app)
        val check = start(v)
        assertEquals(UpdateCheck.State.Idle, check.state.value)
        assertEquals(1, check.refused.value.size)
        assertNull(prefsNamed(app, UpdateCheck.PREFS).getString("again"))
    }

    private fun shoot(dir: File) {
        dir.mkdirs()
        val picture = compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap()
        File(dir, "update-report.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `the pop-up shows both lists and stays away once closed`() {
        installedEarlier(example("tennis"))
        installedEarlier(fromTheFuture("thermometer"))
        prefsNamed(app, UpdateCheck.PREFS).putString(UpdateCheck.KEY_SEEN, """{"code":499,"name":"0.1.499","news":[]}""")
        val check = start(500)
        compose.runOnUiThread { compose.activity.setContent { FitTheme { UpdateReportDialog(check) } } }
        compose.onNodeWithText(tr("KinAttic {0} is installed", "0.1.500")).assertIsDisplayed()
        compose.onNodeWithText("✕ " + tr("Not installed") + " (1)").assertIsDisplayed()
        compose.onNodeWithText(tr("What's new")).assertExists()
        compose.onNodeWithText(WhatsNew.all(app.assets).first().text).assertExists()
        assertFalse(compose.onAllNodesWithText("✓ " + tr("Installed"), substring = true).fetchSemanticsNodes().isEmpty())
        System.getProperty("fittrack.screenshots")?.let { dir -> shoot(File(dir)) }
        compose.onNodeWithText(tr("Close")).performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText(tr("Close")).fetchSemanticsNodes().isEmpty())
        assertEquals(UpdateCheck.State.Idle, start(500).state.value)
    }
}
