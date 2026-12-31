package app.fittrack.app

import app.fittrack.app.ui.InstalledPluginScreen
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.plan.PlanItemType
import androidx.activity.compose.setContent
import app.fittrack.smarttrainer.android.WorkoutLibrary
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.smarttrainer.android.ui.RidesState
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.app.ui.TabOrder
import app.fittrack.app.ui.sectionInfos
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.ShareFile
import app.fittrack.pluginkit.isPlugin
import app.fittrack.homegym.catalog.Equipment
import app.fittrack.homegym.catalog.Exercise
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.homegym.android.HomeGymPlugin
import app.fittrack.homegym.workout.Routine
import app.fittrack.homegym.workout.RoutineExercise
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.planner.Plan
import app.fittrack.planner.PlanContent
import app.fittrack.planner.PlanDay
import app.fittrack.plugin.plan.PlanExercise
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.tr
import app.fittrack.run.RunWorkouts
import app.fittrack.smarttrainer.workout.Workout
import androidx.compose.ui.test.onAllNodesWithText
import app.fittrack.homegym.catalog.ExerciseCatalog
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import app.fittrack.app.plugins.BuiltInPlugin
import androidx.compose.ui.test.isDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Turning plugins off, and sharing, opening and backing up content. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class PluginsAndContentTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp

    private fun tabCount() = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size

    /** What another phone gets: the file, written and read again. */
    private fun sent(pack: ContentPack) = ContentPack.parse(ContentPack.encode(pack))

    private fun open(text: String, name: String = "x") {
        val uri = Uri.parse("content://com.whatsapp.provider.media/item/$name")
        shadowOf(compose.activity.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(text.toByteArray()) }
        compose.runOnUiThread {
            val activity = compose.activity
            val launch = activity.intent
            activity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }
                .invoke(activity, Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream"))
            activity.intent = launch // the test rule finds the activity by it when closing
        }
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            compose.onAllNodes(hasText(tr("Cancel")) or hasText(tr("Close"))).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Installing happens beside the main thread, with a dialog on top until it is done. */
    private fun add() {
        compose.onNodeWithText(tr("Add")).performClick()
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun `opening the soccer plugin from a chat installs it and opens its page`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        open(File(root, "plugins/examples/soccer.fittrack").readText(), "soccer")
        compose.onNodeWithText(tr("Install")).performClick()
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText(tr("Open")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(ContentLibrary.state.value.packs.any { it.id == "soccer" && it.enabled })
        compose.onNodeWithText(tr("Open")).performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Soccer").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `turning a plugin off hides its tab and keeps the order`() {
        val all = Tab.entries.size
        assertEquals(all, tabCount())
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(tr("Plugins")))
        compose.onNodeWithText(tr("Plugins")).performClick()
        compose.onNodeWithContentDescription(tr("Food, weight and profile")).performClick()
        compose.onNode(hasContentDescription(tr("Assistant")) and isToggleable()).performClick()
        compose.waitForIdle()
        assertFalse(app.isOn(NutritionPlugin.ID))
        repeat(2) { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
        assertEquals(all - 2, tabCount())
        compose.runOnUiThread { app.setPluginOn(NutritionPlugin.ID, true) }
        compose.waitForIdle()
        assertEquals(all - 1, tabCount())
        assertTrue("plugin." in prefsFileOf())
    }

    @Test fun `a default file can be changed, and the original put back on the page`() {
        fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        val foods = ContentLibrary.state.value.packs.single { it.id == "foods-common" }.pack
        compose.runOnUiThread {
            ContentLibrary.delete("exercises-standard")
            ContentLibrary.install(foods.copy(name = "My foods"))
        }
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        scrollTo(tr("Plugins"))
        compose.onNodeWithText(tr("Plugins")).performClick()
        scrollTo("Standard exercises")
        compose.onAllNodesWithText(tr("Put back"))[0].performClick() // deleted: comes back right away
        compose.waitForIdle()
        assertTrue(ExerciseCatalog.BUILT_IN.any { it.id == "trap_bar_deadlift" })
        scrollTo(foods.name)
        compose.onNodeWithText(tr("Put back")).performClick()
        compose.waitForIdle()
        assertTrue("asks before replacing the user's version", ContentLibrary.state.value.packs.any { it.pack.name == "My foods" })
        compose.onAllNodesWithText(tr("Put back"))[1].performClick()
        compose.waitForIdle()
        assertTrue(ContentLibrary.restorable.isEmpty())
        assertEquals(foods, ContentLibrary.state.value.packs.single { it.id == "foods-common" }.pack)
    }

    @Test fun `the example file with own exercises can be added`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val before = ExerciseCatalog.BUILT_IN.size
        open(File(root, "docs/examples/My exercises.fittrack").readText())
        add()
        assertEquals(before + 3, ExerciseCatalog.BUILT_IN.size)
    }

    @Test fun `every built-in plugin and every pack can be turned off and on again`() {
        fun scrollTo(name: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(name) and isToggleable())
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(tr("Plugins")))
        compose.onNodeWithText(tr("Plugins")).performClick()
        val names = BuiltInPlugin.all.map { it.name } + ContentLibrary.state.value.packs.map { it.pack.text(it.pack.name) }
        listOf(false, true).forEach { on ->
            names.forEach { name ->
                scrollTo(name)
                val switch = compose.onNode(hasContentDescription(name) and isToggleable())
                switch.performClick()
                compose.waitForIdle()
                if (on) switch.assertIsOn() else switch.assertIsOff()
            }
            assertEquals(on, BuiltInPlugin.all.all { app.isOn(it.id) })
            assertEquals(if (on) emptySet<String>() else BuiltInPlugin.all.map { it.id }.toSet(), app.pluginsOff.value)
        }
    }

    @Test fun `a pack shows its details only after a press`() {
        val pack = ContentLibrary.state.value.packs.first { !it.pack.isPlugin && it.pack.description.isNotBlank() }.pack
        val name = pack.text(pack.name)
        val details = hasText(pack.text(pack.description), substring = true)
        fun shown() = compose.onAllNodes(details).fetchSemanticsNodes().size
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(tr("Plugins")))
        compose.onNodeWithText(tr("Plugins")).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        assertEquals(0, shown())
        assertEquals(0, compose.onAllNodes(hasContentDescription(tr("Delete"))).fetchSemanticsNodes().size)
        // The switch works without opening the card.
        val switch = compose.onNode(hasContentDescription(name) and isToggleable())
        switch.performClick().assertIsOff()
        assertEquals(0, shown())
        switch.performClick().assertIsOn()
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
        assertEquals(1, shown())
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
        assertEquals(0, shown())
    }

    /** Where the switches are kept; backups carry every "plugin." file. */
    private fun prefsFileOf() = app.dataDir.resolve("shared_prefs").list().orEmpty().toList().first { it.contains("app.plugins") }

    @Test fun `merging a new order leaves hidden tabs in place`() {
        val full = listOf(Tab.DASHBOARD, Tab.PLANNER, Tab.CYCLING, Tab.RUN, Tab.GYM, Tab.NUTRITION, Tab.HISTORY)
        val shown = full - Tab.CYCLING - Tab.NUTRITION
        assertEquals(full, TabOrder.merge(full, shown))
        assertEquals(
            listOf(Tab.DASHBOARD, Tab.GYM, Tab.CYCLING, Tab.PLANNER, Tab.RUN, Tab.NUTRITION, Tab.HISTORY),
            TabOrder.merge(full, listOf(Tab.DASHBOARD, Tab.GYM, Tab.PLANNER, Tab.RUN, Tab.HISTORY)),
        )
    }

    @Test fun `opening a shared workout previews it, adds it and shows it`() {
        val w = Workout.fromJson("""{"id":"mine","training_name":"Tower climb","description":"Hard","duration":600,"phases":[{"start":0,"ftp_ratio":0.6},{"start":300,"ftp_ratio":1.1}]}""")
        open(ContentPack.encode(ShareFile().also { Workout.share(it, w, own = true) }.build(w.name)))
        assertNull("nothing is added before the user agrees", Workout.section.items.firstOrNull { it.name == "Tower climb" })
        add()
        val got = Workout.section.items.single { it.name == "Tower climb" }
        assertEquals(w.phases, got.phases)
        assertTrue(WorkoutLibrary(app).all().any { it.id == got.id })
    }

    @Test fun `the example workout in the docs installs with its exercise`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        open(File(root, "docs/examples/Back and triceps.fittrack").readText())
        add()
        val gym = app.homeGym.controller
        val routine = gym.routines.value.single { it.name == "Back and triceps" }
        assertEquals(6, routine.exercises.size)
        routine.exercises.forEach { e ->
            val x = gym.catalog.value[e.exerciseId]
            assertTrue("${e.exerciseId} is unknown", x != null && gym.catalog.value.all.any { it.id == e.exerciseId })
        }
        assertEquals(5, gym.catalog.value["example-straight-arm-band-pulldown"]!!.instructions.lines().size)
    }

    @Test fun `a file that is not ours only gets an explanation`() {
        open("%PDF-1.7 something else")
        compose.onNodeWithText(tr("This is not a KinAttic content file.")).assertIsDisplayed()
        compose.onNodeWithText(tr("Close")).performClick()
        assertTrue(ContentLibrary.state.value.packs.all { it.bundled || it.byDefault })
    }

    @Test fun `a routine arrives with the exercises the other phone does not have`() {
        val gym = app.homeGym.controller
        val own = gym.addCustomExercise(Exercise("", "Sandbag carry", MuscleGroup.FULL_BODY, Equipment.OTHER, ExerciseKind.WEIGHT_REPS, 6.0, custom = true, instructions = "Lift it.\nWalk."))
        val routine = Routine("r1", "Garage day", listOf(RoutineExercise(own.id, 45, listOf(SetEntry(30.0, 8), SetEntry(35.0, 6))), RoutineExercise("bench_press_bb", 120, listOf(SetEntry(60.0, 5)))), "Go easy")
        gym.saveRoutine(routine)
        val pack = sent(gym.shareRoutine(routine))
        assertEquals(1, pack.content["exercises"]!!.count { it.toString().contains("Sandbag") })

        ContentLibrary.install(pack)
        compose.waitForIdle()
        val got = gym.routines.value.single { it.name == "Garage day" && it.id != "r1" }
        assertEquals(routine.exercises.map { it.sets to it.restSeconds }, got.exercises.map { it.sets to it.restSeconds })
        assertEquals("Go easy", got.notes)
        val carry = gym.catalog.value[got.exercises[0].exerciseId]!!
        assertEquals("Sandbag carry" to "Lift it.\nWalk.", carry.name to carry.instructions)
        assertEquals("bench_press_bb", got.exercises[1].exerciseId)

        // Deleting it does not touch the user's own, and only the own one is in the user's file.
        gym.deleteRoutine(got.id)
        compose.waitForIdle()
        assertEquals(listOf("r1"), gym.routines.value.filter { it.name == "Garage day" }.map { it.id })
    }

    @Test fun `the assistant plans an installed sport, which starts with its answers or is logged`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val bridge = PlannerBridge(app)
        assertTrue(bridge.capabilities().none { it.type == PlanItemType.SPORT })
        ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/tennis.fittrack").readText()))
        val offered = bridge.capabilities().single { it.type == PlanItemType.SPORT }.vocabulary.single()
        assertTrue(offered, offered.startsWith("example-tennis = Tennis.") && "doubles = Doubles" in offered && "breaks" !in offered)

        val item = PlanItem(type = "sport", ref = "example-tennis", effort = "light", inputs = mapOf("met" to "doubles", "nonsense" to "1"))
        val plan = bridge.expand(Plan(id = "p", title = "Week", days = listOf(PlanDay(1, items = listOf(item)))))
        val shown = plan.days.single().items.single()
        assertEquals("Tennis", shown.title)
        assertEquals(60, shown.durationMin)
        assertEquals("Doubles", shown.notes)
        var opened = ""
        val actions = bridge.actions(onSport = { opened = it }, openTab = {}, openOngoing = {}, listsChanged = {}).actionsFor(shown, plan)
        assertEquals(listOf(tr("Start"), tr("Log as done")), actions.map { it.label })
        actions[0].run()
        assertEquals("installed.example-tennis", opened)
        assertEquals(mapOf("met" to "doubles"), app.liveSports.planned.value!!.inputs)
        // Its page asks before the clock starts, with the plan's answers.
        compose.runOnUiThread { compose.activity.setContent { InstalledPluginScreen(app, opened) } }
        compose.onNodeWithText(tr("Start {0}", "Tennis")).assertIsDisplayed()
        compose.waitForIdle()
        assertEquals(null, app.liveSports.planned.value)

        actions[1].run()
        val done = app.records.live.value.filterIsInstance<SessionRecord>().single { it.provenance.pluginId == opened }
        assertEquals(3600L, done.activeSeconds)
        assertEquals("doubles", done.tags["input.met"])
        assertEquals("LIGHT", done.tags["intensity"])
        // Someone without the plugin still sees the entry.
        ContentLibrary.delete("example-tennis")
        assertTrue(bridge.actions({}, {}, {}, {}).actionsFor(shown, plan).isEmpty())
    }

    @Test fun `a shared plan leaves the request, dates and cost out`() {
        val plan = Plan(
            id = "p1", title = "Easy week", summary = "Calm", prompt = "I weigh 81 kg and my knee hurts", model = "secret-model", costUsd = 1.5, startDate = "2026-12-01",
            days = listOf(PlanDay(1, "2026-12-01", "Legs", listOf(PlanItem("strength", title = "Legs", exercises = listOf(PlanExercise("squat_bb", sets = 3, reps = 5)))))),
        )
        val pack = sent(PlannerBridge(app).share(plan))
        val text = ContentPack.encode(pack)
        listOf("81 kg", "secret-model", "2026-12-01", "1.5").forEach { assertFalse(it, it in text) }
        val got = PlanContent.section.read(pack).single()
        assertEquals("Easy week", got.title)
        assertEquals("squat_bb", got.days[0].items[0].exercises[0].exerciseId)
    }

    @Test fun `the short rides are installed on first start and can be deleted`() {
        val library = WorkoutLibrary(app)
        // Ids are what favorites, rides and backups refer to.
        val w = library.all().single { it.id == "minutes_5x1" }
        assertEquals(9, library.all().size)
        assertTrue(library.canDelete(w))
        ContentLibrary.delete("rides-short")
        assertEquals(4, library.all().size)
    }

    @Test fun `a star on a ride that left the app moves to its replacement`() {
        app.getSharedPreferences("plugin.${SmartTrainerPlugin.ID}", Context.MODE_PRIVATE).edit().putStringSet("favorite_workouts", setOf("flash_burn", "vo2_5x3")).commit()
        assertEquals(setOf("minutes_5x1", "vo2_5x3"), RidesState(app.smartTrainer, app).favorites)
    }

    @Test fun `every item of every bundled pack is usable`() {
        ContentLibrary.state.value.packs.forEach { p ->
            p.pack.counts.forEach { (section, n) ->
                assertEquals("${p.id} $section", n, sectionInfos.first { it.name == section }.usable(p.pack))
            }
        }
    }

    @Test fun `every example in the format docs is usable`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val examples = Regex("### `(\\w+)`.*?```json\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(File(root, "docs/content-packs.md").readText()).toList()
        assertEquals(sectionInfos.map { it.name }.toSet(), examples.map { it.groupValues[1] }.toSet())
        examples.forEach { m ->
            val (section, item) = m.destructured
            // A whole pack (languages need their phrases next to the item), or one item to wrap in a pack.
            val pack = if (item.contains("\"format\"")) ContentPack.parse(item)
                else ContentPack.parse("""{"format":"fittrack-pack","formatVersion":1,"id":"x","name":"x","content":{"$section":[$item]}}""")
            assertEquals(section, 1, sectionInfos.first { it.name == section }.usable(pack))
        }
    }

    @Test fun `runs can be shared too`() {
        val run = RunWorkouts.all.first()
        val got = RunWorkouts.section.read(sent(ShareFile().also { RunWorkouts.share(it, run, own = false) }.build(run.name))).single()
        assertEquals(run, got)
    }

    @Test fun `backups carry packs and switches, and a backup from before packs still restores`() {
        val old = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()
        ContentLibrary.install(ContentPack(id = "mine", name = "Mine"))
        ContentLibrary.setEnabled("foods-common", false)
        app.setPluginOn(HomeGymPlugin.ID, false)
        val new = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()

        Backup.restore(app, ByteArrayInputStream(old))
        ContentLibrary.start(app.filesDir)
        assertTrue(ContentLibrary.state.value.packs.all { (it.bundled || it.byDefault) && it.enabled })
        assertTrue("the backup has the default files too", ContentLibrary.state.value.packs.any { it.id == "rides-short" })

        Backup.restore(app, ByteArrayInputStream(new))
        ContentLibrary.start(app.filesDir)
        assertTrue(ContentLibrary.state.value.packs.any { it.id == "mine" })
        assertFalse(ContentLibrary.state.value.packs.first { it.id == "foods-common" }.enabled)
        assertEquals(HomeGymPlugin.ID, app.getSharedPreferences(prefsFileOf().removeSuffix(".xml"), Context.MODE_PRIVATE).getString("off", null))
    }

    @Test fun `files saved by earlier versions are still read`() {
        // Exactly what the versions before content packs wrote.
        val file = File(app.filesDir, "workouts/kept.json").apply { parentFile!!.mkdirs() }
        file.writeText("""{"id":"kept","training_name":"Kept ride","description":"","duration":300,"phases":[{"start":0,"ftp_ratio":0.6,"notes":""}]}""")
        val library = WorkoutLibrary(app)
        val w = library.all().single { it.id == "kept" }
        assertTrue(library.canDelete(w))
        library.delete(w)
        assertFalse(file.exists())
        // Nothing asked for packs to be off, so all of them are on.
        assertTrue(ContentLibrary.state.value.packs.all { it.enabled })
    }
}
