package app.fittrack.app

import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.web.Network
import app.fittrack.plugin.Capability
import app.fittrack.plugin.DataKind
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.HostContext
import app.fittrack.app.plugins.attachAll
import app.fittrack.app.plugins.guarded
import app.fittrack.plugin.ActivityType
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginContext
import app.fittrack.plugin.PluginLook
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginRole
import app.fittrack.plugin.PluginStatus
import app.fittrack.plugin.PromptInfo
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.SourcePlugin
import app.fittrack.shared.android.WorkoutNotificationService
import app.fittrack.shared.android.pluginScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.lang.reflect.Modifier

/** A plugin with a problem stays alone with it: the app and the other plugins go on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class PluginHostTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()

    private class MadeUp(id: String, private val onAttach: () -> Unit = {}) : SourcePlugin {
        override val manifest = PluginManifest(id, id, "1", "", setOf(PluginRole.SOURCE), PluginLook("heart", "#C8234F", "#FF4D7E"), produces = setOf(Metric.HEART_RATE), capabilities = emptySet(), brings = "")
        override fun status(records: List<Record>) = PluginStatus(PluginStatus.State.ALWAYS, "")
        override val promptInfo = emptyList<PromptInfo>()
        lateinit var context: PluginContext
        override fun attach(context: PluginContext) { onAttach(); this.context = context }
        override fun detach() = Unit
    }

    private val retracted = ArrayList<SessionRecord>()
    private fun contextOf(m: PluginManifest) = HostContext(app, m, app.records, app.sensors.hub, app.planner.assist, app.exchange) { retracted += it }
    private fun session(id: String, by: String) = SessionRecord(Provenance(by, "1"), id, ActivityType.OTHER, id, 0L, 60_000L, 60, emptyMap())
    private fun has(r: Record) = r in app.records.live.value

    @Test fun `a plugin that cannot start leaves the others alone`() {
        val before = MadeUp("before"); val after = MadeUp("after")
        val broken = MadeUp("broken") { error("does not work on this phone") }
        assertEquals(setOf("broken"), attachAll(listOf(before, broken, after), ::contextOf))
        assertEquals(listOf("before", "after"), listOf(before, after).map { it.context; it.manifest.id })
    }

    @Test fun `a failing answer is replaced, a cancelled one is not`() {
        val p = MadeUp("made-up")
        assertEquals("usual", p.guarded("answer", "usual") { error("broken") })
        assertThrows(CancellationException::class.java) { p.guarded("answer", Unit) { throw CancellationException() } }
    }

    @Test fun `a plugin sees only its own records and the kinds it reads`() {
        val mine = session("mine", "made.up"); val theirs = session("theirs", "someone.else")
        app.records.append(mine); app.records.append(theirs)
        val none = contextOf(MadeUp("made.up").manifest).records.value
        assertTrue(mine in none); assertFalse(theirs in none)
        val workouts = contextOf(MadeUp("made.up").manifest.copy(reads = setOf(DataKind.WORKOUTS))).records.value
        assertTrue(mine in workouts && theirs in workouts)
    }

    @Test fun `only plugins that declare the network go online, and the assistant only to the AI providers`() {
        fun refused(owner: String, url: String) = runCatching { Network.open(owner, url) }.exceptionOrNull()?.message
        app.plugins.filter { Capability.NETWORK !in it.manifest.capabilities }.forEach { assertNotNull(it.manifest.id, refused(it.manifest.id, "https://example.com/")) }
        assertNotNull(refused("not.a.plugin", "https://example.com/"))
        assertNotNull(refused(PlannerController.ID, "https://example.com/"))
        assertNull(refused(PlannerController.ID, "https://api.anthropic.com/v1/messages"))
        assertNull(refused(NutritionPlugin.ID, "https://world.openfoodfacts.org/"))
        assertNotNull(refused(NutritionPlugin.ID, "file:///data/data/app.fittrack/files/records.jsonl"))
    }

    @Test fun `a plugin adds and withdraws only its own records`() {
        val one = contextOf(MadeUp("one").manifest); val two = contextOf(MadeUp("two").manifest)
        val own = session("own", "one")
        one.emit(own)
        one.emit(session("forged", "two"))
        assertTrue(has(own))
        assertFalse(has(session("forged", "two")))
        two.retract("own")
        assertTrue("another plugin withdrew it", has(own))
        assertTrue(retracted.isEmpty())
        val sample = SampleRecord(Provenance("one", "1"), Metric.HEART_RATE, 1L, 60.0, id = "sample")
        one.emit(sample)
        two.retract("sample")
        assertTrue(has(sample))
        one.retract("sample"); one.retract("own")
        assertFalse(has(sample) || has(own))
        assertEquals(listOf(own), retracted)
    }

    /** What a plugin only has once it started, taken away, so that touching it fails like on a phone where it did not start. */
    private fun neverStarted(p: SourcePlugin) = p.javaClass.declaredFields
        .filter { !Modifier.isStatic(it.modifiers) && !Modifier.isFinal(it.modifiers) && !it.type.isPrimitive }
        .forEach { it.isAccessible = true; it.set(p, null) }

    @Test fun `every page opens with any plugin missing`() {
        for (plugin in app.plugins) {
            val id = plugin.manifest.id
            // Every workout measures through it, so the app holds on to its hub, which is there before it starts.
            val fields = plugin.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) && !Modifier.isFinal(it.modifiers) }.onEach { it.isAccessible = true }.associateWith { it.get(plugin) }
            neverStarted(plugin)
            app.failedPlugins = setOf(id)
            try {
                assertFalse(app.isOn(id))
                app.setPluginOn(id, true)
                assertFalse("$id can be switched on", app.isOn(id))
                app.promptInfo(); PlannerBridge(app).capabilities(); app.setForeground(false); app.setForeground(true)
                Robolectric.buildActivity(MainActivity::class.java).setup().use { c ->
                    compose.waitForIdle()
                    for (tab in Tab.entries) { c.newIntent(Intent().putExtra(WorkoutNotificationService.EXTRA_TAB, tab.name)); compose.waitForIdle() }
                    check(!c.get().isFinishing)
                }
            } catch (e: Throwable) {
                throw AssertionError("without $id", e)
            } finally {
                fields.forEach { (f, v) -> f.set(plugin, v) }
                app.failedPlugins = emptySet()
            }
            assertTrue("$id stays off", app.isOn(id))
        }
    }

    /** What is on the phone can be damaged. Whatever a plugin finds in its folder, the app opens. */
    @Test @Config(application = Application::class) fun `damaged files do not keep the app from opening`() {
        val phone = ApplicationProvider.getApplicationContext<Application>()
        for (text in listOf(null, "", "{ not json", "[1, null]", "{\"id\": 5}")) {
            // The first start is a clean one, after which every folder is known.
            if (text != null) BackupFormats.all.forEach { f ->
                val name = f.file.path.pattern.replace("[^/]+", "broken").replace("\\", "")
                val path = if (f.area == name) name else "${f.area}/$name"
                check(f.matches(path)) { path }
                File(phone.filesDir, path).apply { parentFile!!.mkdirs(); writeText(text) }
            }
            val app = FitTrackApp()
            ReflectionHelpers.callInstanceMethod<Unit>(app, "attachBaseContext", ReflectionHelpers.ClassParameter.from(Context::class.java, phone.baseContext))
            app.onCreate()
            ShadowLooper.idleMainLooper()
            assertEquals("could not start with \"$text\"", emptySet<String>(), app.failedPlugins)
        }
    }

    @Test fun `failing background work of a plugin stops that plugin, not the app`() {
        val id = app.plugins.first().manifest.id
        app.failedPlugins = app.failedPlugins - id
        pluginScope(id, Dispatchers.Unconfined).launch { error("broken") }
        assertTrue(id in app.failedPlugins)
        assertTrue(id in app.pluginsOff.value)
        ShadowLooper.idleMainLooper()
        assertTrue("the others go on", app.plugins.drop(1).none { it.manifest.id in app.failedPlugins })
    }

}
