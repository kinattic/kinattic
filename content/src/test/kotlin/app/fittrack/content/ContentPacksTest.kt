package app.fittrack.content

import app.fittrack.plugin.I18n
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class ContentPacksTest {
    @get:Rule val tmp = TemporaryFolder()

    private data class Thing(val id: String, val name: String)

    /** A stand-in for a plugin's section: foods, reduced to id and name. */
    private val foods = ContentSection(Sections.FOODS, Thing::id) { o, p -> Thing(o.str("id")!!, p.pack.text(o.str("name")!!)) }

    @Before fun fresh() { I18n.use(I18n.Language.EN); ContentLibrary.start(tmp.newFolder()) }
    @After fun reset() = I18n.use(I18n.Language.EN)

    private fun item(id: String, name: String) = jsonOf("id" to JsonPrimitive(id), "name" to JsonPrimitive(name))
    private fun pack(id: String, version: Int = 1, vararg items: JsonObject) =
        ContentPack(id = id, version = version, name = id, content = mapOf(Sections.FOODS to items.toList()))

    private fun refused(text: String) = try {
        ContentPack.parse(text); fail("accepted: ${text.take(60)}")
    } catch (e: ContentException) { assertTrue(e.message!!.isNotBlank()) }

    @Test fun `the catalog matches the packs inside the app`() {
        assertTrue(ContentLibrary.catalog.packs.isNotEmpty())
        ContentLibrary.catalog.packs.forEach { e ->
            val bytes = ContentLibrary::class.java.getResourceAsStream("/app/fittrack/content/${e.file}")!!.readBytes()
            val pack = ContentPack.parse(bytes.decodeToString())
            assertEquals(e.id, pack.id)
            assertEquals(e.version, pack.version)
            assertEquals(e.contents, pack.counts)
            assertEquals("${e.id}: run tools/build_content_catalog.py", e.sha256, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
            assertTrue("${e.id} has an unknown section", Sections.all.containsAll(pack.content.keys))
        }
    }

    @Test fun `our own packs are translated`() {
        // Codes and units of the format and names of products, not text anyone translates.
        val codes = setOf("id", "muscle", "secondary", "equipment", "kind", "effort", "countsAs", "source", "category", "color", "provider", "owner", "repository", "address", "sport", "label", "horizon")
        fun texts(e: JsonElement): List<String> = when (e) {
            is JsonObject -> e.filterKeys { it !in codes }.values.flatMap(::texts)
            is JsonArray -> e.flatMap(::texts)
            is JsonPrimitive -> if (e.isString) listOf(e.content) else emptyList()
        }
        // Language packs are in their own language; content by others stays as its author wrote it.
        ContentLibrary.state.value.packs.filter { it.pack.license.isEmpty() && it.pack.content[Sections.LANGUAGES].isNullOrEmpty() }.forEach { p ->
            val all = (listOf(p.pack.name, p.pack.description) + p.pack.content.values.flatten().flatMap(::texts)).filter { it.isNotBlank() }.distinct()
            listOf("es-419", "de").forEach { lang ->
                val missing = all.filter { p.pack.translations[lang]?.get(it).isNullOrBlank() && it !in LanguagePack.appPhrases }
                assertTrue("${p.id} is missing $lang for:\n" + missing.joinToString("\n"), missing.isEmpty())
            }
        }
    }

    @Test fun `files that are not ours are refused with a reason`() {
        refused("")
        refused("not json")
        refused("[]")
        refused("""{"a":1}""")
        refused("""{"format":{},"id":"x","name":"x"}""")
        refused("""{"format":"fittrack-pack","formatVersion":2,"id":"x","name":"x"}""")
        refused("""{"format":"fittrack-pack","formatVersion":1,"name":"no id"}""")
        refused("""{"format":"fittrack-pack","formatVersion":1,"id":"../../evil","name":"x"}""")
        refused("""{"format":"fittrack-pack","formatVersion":1,"id":"x","name":" "}""")
        refused("""{"format":"fittrack-pack","formatVersion":1,"id":"x","name":"x","content":{"foods":"many"}}""")
        // Unknown fields and sections from a later app are fine.
        assertEquals("x", ContentPack.parse("""{"format":"fittrack-pack","formatVersion":1,"id":"x","name":"x","extra":1,"content":{"new":[{}]}}""").id)
    }

    @Test fun `install, switch off, delete and restart`() {
        val dir = tmp.newFolder()
        ContentLibrary.start(dir)
        val standard = foods.items.size
        assertTrue(standard > 50)

        ContentLibrary.install(pack("mine", 1, item("a", "Apple pie"), item("b", "Bread")))
        assertEquals(standard + 2, foods.items.size)
        assertEquals(ContentLibrary.Standing.SAME, ContentLibrary.standing(pack("mine", 1, item("a", "Apple pie"), item("b", "Bread"))))

        ContentLibrary.start(dir) // the app restarts
        assertEquals("Apple pie", foods.items.first { it.id == "a" }.name)

        ContentLibrary.removeItem(Sections.FOODS, "a")
        assertNull(foods.items.firstOrNull { it.id == "a" })
        assertEquals("still found by what uses it", "Apple pie", foods.find("a")!!.name)

        ContentLibrary.setEnabled("mine", false)
        assertNull(foods.items.firstOrNull { it.id == "b" })
        assertEquals("Bread", foods.find("b")!!.name)

        // Adding it again brings everything back, a new version replaces the old one, an old one does not.
        ContentLibrary.install(pack("mine", 2, item("a", "Apple pie 2")))
        assertEquals(listOf("Apple pie 2"), foods.items.filter { it.id in setOf("a", "b") }.map { it.name })
        try { ContentLibrary.install(pack("mine", 1)); fail() } catch (_: ContentException) {}

        ContentLibrary.delete("mine")
        assertNull(foods.find("a"))
        assertEquals(standard, foods.items.size)
        assertFalse(File(dir, "content/packs/mine.json").exists())
    }

    private fun foodPack() = ContentLibrary.state.value.packs.singleOrNull { it.id == "foods-common" }

    @Test fun `all default content is installed as files of the user`() {
        val dir = tmp.newFolder()
        ContentLibrary.start(dir)
        ContentLibrary.state.value.packs.forEach { p ->
            val language = !p.pack.content[Sections.LANGUAGES].isNullOrEmpty()
            assertEquals(p.id, language, p.bundled)
            assertEquals(p.id, !language, File(dir, "content/packs/${p.id}.json").exists())
        }
        assertEquals(
            setOf(
                Sections.EXERCISES, Sections.FOODS, Sections.ACTIVITIES, Sections.RIDE_WORKOUTS, Sections.RUN_WORKOUTS, Sections.RUN_PLANS,
                Sections.TRACKING_RULES, Sections.HEART_RATE_ZONES, Sections.RECORD_DISTANCES, Sections.AI_MODELS, Sections.PLAN_IDEAS, Sections.WORKOUT_SOURCES, Sections.FOOD_SOURCES, Sections.EXERCISE_SOURCES,
            ),
            ContentLibrary.state.value.packs.filter { !it.bundled }.flatMap { it.pack.content.keys }.toSet(),
        )
        assertTrue(ContentLibrary.restorable.isEmpty())
    }

    @Test fun `a changed default file stays the user's and the original can be put back`() {
        val dir = tmp.newFolder()
        ContentLibrary.start(dir)
        val old = foods.items.first()
        // Edited without raising the version, as people do.
        val mine = foodPack()!!.pack.copy(content = mapOf(Sections.FOODS to listOf(item("new", "New"))))
        assertEquals(ContentLibrary.Standing.UPDATE, ContentLibrary.standing(mine))
        ContentLibrary.install(mine)
        ContentLibrary.start(dir)
        assertEquals(listOf("New"), foods.items.map { it.name })
        assertFalse(foodPack()!!.byDefault)
        assertEquals("what uses the original still finds it", old, foods.find(old.id))

        // An app update with a newer default file.
        val state = File(dir, "content/state.json")
        state.writeText(state.readText().replace(Regex("\"foods-common\": \\d+"), "\"foods-common\": 0"))
        ContentLibrary.start(dir)
        assertEquals(listOf("New"), foods.items.map { it.name })

        assertEquals(listOf("foods-common"), ContentLibrary.restorable.map { it.id })
        ContentLibrary.restore("foods-common")
        assertEquals(old, foods.items.first())
        assertNull(foods.find("new"))
        assertTrue(foodPack()!!.byDefault)
        assertTrue(ContentLibrary.restorable.isEmpty())
    }

    @Test fun `a deleted default file stays deleted until it is put back`() {
        val dir = tmp.newFolder()
        ContentLibrary.start(dir)
        val old = foods.items.first()
        ContentLibrary.removeItem(Sections.FOODS, old.id)
        ContentLibrary.delete("foods-common")
        ContentLibrary.start(dir)
        assertNull(foodPack())
        assertTrue(foods.items.isEmpty())
        assertEquals(old, foods.find(old.id))
        ContentLibrary.restore("foods-common")
        assertEquals(old, foods.items.first())
        // Adding the original file by hand is the same as putting it back.
        val original = foodPack()!!.pack
        ContentLibrary.delete("foods-common")
        ContentLibrary.install(original)
        assertTrue(foodPack()!!.byDefault)
    }

    @Test fun `damaged state or pack files do not break the app`() {
        val dir = tmp.newFolder()
        ContentLibrary.start(dir)
        ContentLibrary.install(pack("mine", 1, item("a", "A")))
        File(dir, "content/packs/mine.json").writeText("{broken")
        ContentLibrary.start(dir)
        assertNull(foods.find("a"))
        File(dir, "content/packs/foods-common.json").writeText("{broken")
        ContentLibrary.start(dir)
        assertTrue(foods.items.isNotEmpty())
        File(dir, "content/state.json").writeText("{broken")
        ContentLibrary.start(dir)
        assertTrue(ContentLibrary.state.value.packs.all { (it.bundled || it.byDefault) && it.enabled })
    }

    @Test fun `sharing something you made gives it an id from its content`() {
        fun share(name: String) = ShareFile().also { foods.addTo(it, "custom_1", item("custom_1", name)) }.build(name)
        val one = share("Soup")
        assertEquals(one, share("Soup"))
        assertNotEquals(one.id, share("Soup, spicy").id)
        val back = ContentPack.parse(ContentPack.encode(one))
        assertEquals(one, back)
        ContentLibrary.install(back)
        val got = foods.items.single { it.name == "Soup" }
        assertTrue(got.id.startsWith("s-"))
        // Passed on once more, it keeps that id, so nobody ends up with it twice.
        val again = ShareFile().also { foods.addTo(it, got.id, null) }.build("Soup")
        assertEquals(one.id, again.id)
    }

    @Test fun `license, credits and translations travel with borrowed items`() {
        val rides = ContentSection(Sections.RIDE_WORKOUTS, Thing::id) { o, p -> Thing(o.str("id")!!, p.pack.text(o.str("training_name")!!)) }
        val ride = JsonObject(mapOf("id" to JsonPrimitive("loop"), "training_name" to JsonPrimitive("Loop")))
        ContentLibrary.install(ContentPack(id = "borrowed", name = "Borrowed", license = "CC-BY-4.0", licenseUrl = "https://example.org/license", attribution = "From example/rides", content = mapOf(Sections.RIDE_WORKOUTS to listOf(ride))))
        val file = ShareFile().also { rides.addTo(it, "loop", null) }.build("Loop")
        assertEquals("CC-BY-4.0", file.license)
        assertEquals("https://example.org/license", file.licenseUrl)
        assertTrue("example/rides" in file.attribution)

        val food = ContentLibrary.state.value.packs.first { it.id == "foods-common" }
        val shared = ShareFile().also { foods.addTo(it, foods.items.first().id, null) }.build("x")
        assertEquals("", shared.license)
        val name = foods.items.first().name
        assertEquals(food.pack.translations["de"]!![name], shared.translations["de"]!![name])
    }

    private fun bullwatt() = ContentLibrary.state.value.packs.singleOrNull { it.id == "rides-bullwatt" }

    @Test fun `updating from an app that had this content built in keeps what the user chose`() {
        val dir = tmp.newFolder()
        File(dir, "content/packs").mkdirs()
        File(dir, "content/packs/mine.json").writeText(ContentPack.encode(pack("mine", 1, item("a", "A"))))
        // As release 0.1.186 wrote it: only Bullwatt was a file (here deleted), the rest was in the app.
        File(dir, "content/state.json").writeText("""{"formatVersion":1,"off":["foods-common"],"hidden":["rideWorkouts:vo2"],"files":[{"id":"mine","version":1,"installedMs":5}],"defaults":{"rides-bullwatt":1}}""")
        ContentLibrary.start(dir)
        assertNull("no longer comes with the app", bullwatt())
        assertFalse(foodPack()!!.enabled)
        assertTrue(foodPack()!!.byDefault)
        assertEquals(listOf("A"), foods.items.map { it.name })
        assertTrue(ContentLibrary.state.value.packs.any { it.id == "exercises-standard" && it.enabled })
        assertTrue(ContentLibrary.restorable.isEmpty())
    }

    @Test fun `a default file that no longer comes with the app leaves the phone, the user's own version stays`() {
        val old = pack("rides-bullwatt", 1, item("a", "A"))
        fun phone(own: Boolean) = tmp.newFolder().also { dir ->
            File(dir, "content/packs").mkdirs()
            File(dir, "content/packs/rides-bullwatt.json").writeText(ContentPack.encode(old))
            File(dir, "content/state.json").writeText("""{"formatVersion":1,"files":[{"id":"rides-bullwatt","version":1,"installedMs":5,"own":$own}],"defaults":{"rides-bullwatt":1,"rides-starter":1}}""")
            ContentLibrary.start(dir)
        }
        val dir = phone(own = false)
        assertNull(bullwatt())
        assertNull(foods.find("a"))
        assertFalse(File(dir, "content/packs/rides-bullwatt.json").exists())
        assertFalse("rides-bullwatt" in File(dir, "content/state.json").readText())
        assertTrue("the new one is there", ContentLibrary.state.value.packs.any { it.id == "rides-short" && it.enabled })

        phone(own = true)
        assertEquals("A", foods.find("a")!!.name)
    }

    @Test fun `a newer default file updates the installed one`() {
        val dir = tmp.newFolder()
        ContentLibrary.start(dir)
        ContentLibrary.setEnabled("foods-common", false)
        val state = File(dir, "content/state.json")
        val entry = Regex("(\"id\": \"foods-common\",\\s*\"version\": )\\d+")
        assertTrue(entry.containsMatchIn(state.readText()))
        state.writeText(state.readText().replace(entry, "$10").replace(Regex("\"foods-common\": \\d+"), "\"foods-common\": 0"))
        File(dir, "content/packs/foods-common.json").writeText(ContentPack.encode(pack("foods-common", 0, item("a", "Old"))))
        ContentLibrary.start(dir)
        assertNull(foods.find("a"))
        assertTrue(foodPack()!!.pack.counts[Sections.FOODS]!! > 50)
        assertFalse(foodPack()!!.enabled)
    }

    @Test fun `file names are safe`() {
        assertEquals("Push day.fittrack", ShareFile.fileName("Push day"))
        assertEquals("Traccion espalda.fittrack", ShareFile.fileName("Tracción / espalda"))
        assertEquals("workout.fittrack", ShareFile.fileName("../"))
        assertEquals("workout.fittrack", ShareFile.fileName("训练"))
    }
}
