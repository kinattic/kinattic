package app.fittrack.app

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Catches a saved data format that changed without its version being raised.
 *
 * app/src/test/resources/backup/schemas.json holds, per data area of [Backup.AREAS], its version
 * and the shape of every kind of file in it ([BackupFormats]): classes, fields, types, which fields
 * may be left out, enum values. This test compares today's shapes with it:
 *
 *  - A change older apps can't read (a field removed or renamed, a type changed, a new enum value
 *    or subtype) needs the area's version raised in Backup.AREAS (or, for a folder a plugin keeps,
 *    the `format` of its DataFolder). Then an older app leaves that
 *    area out of a restore and says so, instead of misreading it.
 *  - A change that stops this app from reading its own older files (a new field without a default,
 *    an enum value or subtype removed) is never allowed: give the field a default, keep the value.
 *  - Any other change (such as a new field with a default) only needs the snapshot refreshed.
 *
 * Refresh after checking the message: ./gradlew :app:testDebugUnitTest --tests '*BackupFormatsTest*' -PupdateBackupSchemas=true
 * Records (one per line) are read one by one, so a new record type or metric there needs no new
 * version: an older app keeps those records and reports them. New values of the shared lists in
 * [GROWING] (metrics, activity types) need none either: they grow with every sport and device, and
 * an older app reports each file it can't read and keeps it, rather than skipping the whole area.
 */
@OptIn(ExperimentalSerializationApi::class)
@RunWith(RobolectricTestRunner::class) // the app starting up tells Backup which folders its plugins keep
@Config(sdk = [35])
class BackupFormatsTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val snapshotFile = File(root, "app/src/test/resources/backup/schemas.json")
    private val pretty = Json { prettyPrint = true; prettyPrintIndent = " " }

    @Test
    fun everyAreaHasFormats() {
        val withFormats = BackupFormats.all.map { it.area }.toSet()
        val areas = Backup.areas().keys
        assertTrue("formats for unknown areas: ${withFormats - areas}", (withFormats - areas).isEmpty())
        val without = areas - withFormats - "content"
        assertTrue("add the files of these areas to BackupFormats: $without", without.isEmpty())
    }

    @Test
    fun formatsMatchSnapshot() {
        val now = current()
        val update = System.getProperty("fittrack.updateBackupSchemas") == "true"
        val old = if (snapshotFile.exists()) Json.parseToJsonElement(snapshotFile.readText()).jsonObject else JsonObject(emptyMap())
        val mustBump = ArrayList<String>()
        val never = ArrayList<String>()
        val changed = ArrayList<String>()
        now.forEach { (area, entry) ->
            val version = entry.jsonObject.getValue("version").jsonPrimitive.int
            val before = old[area]?.jsonObject
            if (before == null) { changed += "$area: new area"; return@forEach }
            val beforeVersion = before.getValue("version").jsonPrimitive.int
            if (beforeVersion > version) never += "$area: version went down from $beforeVersion to $version"
            val c = Compare(tolerant = area == "records.jsonl")
            val nowFormats = entry.jsonObject.getValue("formats").jsonObject
            val oldFormats = before.getValue("formats").jsonObject
            (nowFormats.keys + oldFormats.keys).forEach { name ->
                val a = oldFormats[name]?.jsonObject
                val b = nowFormats[name]?.jsonObject
                when {
                    a == null -> c.other += "new kind of file \"$name\""
                    b == null -> c.other += "kind of file \"$name\" is gone"
                    else -> c.format(name, a, b)
                }
            }
            if (c.oldCantRead.isNotEmpty() && version == beforeVersion) mustBump += "$area (now version $version):\n  " + c.oldCantRead.joinToString("\n  ")
            if (c.newCantRead.isNotEmpty() && (MIGRATED[area] != version || beforeVersion >= version)) never += "$area:\n  " + c.newCantRead.joinToString("\n  ")
            if (c.oldCantRead.isNotEmpty() || c.newCantRead.isNotEmpty() || c.other.isNotEmpty() || version != beforeVersion) changed += "$area: " + (c.oldCantRead + c.newCantRead + c.other).distinct().joinToString("; ").ifEmpty { "version $beforeVersion -> $version" }
        }
        (old.keys - now.keys).forEach { changed += "$it: area is gone" }

        val problems = buildString {
            if (mustBump.isNotEmpty()) append("Older apps could no longer read these files. Raise the area's version in Backup.AREAS, then refresh the snapshot:\n" + mustBump.joinToString("\n") + "\n\n")
            if (never.isNotEmpty()) append("This app could no longer read its own older files and backups. Give new fields a default and keep old names, enum values and types:\n" + never.joinToString("\n") + "\n\n")
        }
        if (problems.isNotEmpty()) fail(problems)
        if (changed.isNotEmpty()) {
            if (update) {
                snapshotFile.parentFile.mkdirs()
                snapshotFile.writeText(pretty.encodeToString(JsonObject.serializer(), JsonObject(now)) + "\n")
            } else fail(
                "Saved formats changed in a way older apps still read:\n" + changed.joinToString("\n") +
                    "\nRecord it: ./gradlew :app:testDebugUnitTest --tests '*BackupFormatsTest*' -PupdateBackupSchemas=true",
            )
        }
    }

    /** Area to { version, formats: { name: shape } } for today's code. */
    private fun current(): Map<String, JsonElement> = Backup.areas().filterKeys { it != "content" }.toSortedMap().mapValues { (_, version) -> version }.mapValues { (area, version) ->
        JsonObject(mapOf(
            "version" to JsonPrimitive(version),
            "formats" to JsonObject(BackupFormats.all.filter { it.area == area }.associate { f -> f.name to shape(f) }),
        ))
    }

    private fun shape(f: BackupFormats.Format): JsonElement {
        f.layout?.let { return JsonObject(mapOf("layout" to JsonPrimitive(it))) }
        val d = checkNotNull(f.serializer).descriptor
        val types = sortedMapOf<String, JsonElement>()
        collect(d, types)
        return JsonObject(mapOf("root" to JsonPrimitive(typeName(d)), "types" to JsonObject(types)))
    }

    private fun typeName(d: SerialDescriptor): String = when (d.kind) {
        StructureKind.LIST -> "List<${typeName(d.getElementDescriptor(0))}>"
        StructureKind.MAP -> "Map<${typeName(d.getElementDescriptor(0))},${typeName(d.getElementDescriptor(1))}>"
        else -> d.serialName.removeSuffix("?")
    } + if (d.isNullable) "?" else ""

    private fun collect(d: SerialDescriptor, out: MutableMap<String, JsonElement>) {
        val name = d.serialName.removeSuffix("?")
        when (d.kind) {
            StructureKind.LIST, StructureKind.MAP -> (0 until d.elementsCount).forEach { collect(d.getElementDescriptor(it), out) }
            StructureKind.CLASS, StructureKind.OBJECT -> {
                if (name in out) return
                out[name] = JsonObject((0 until d.elementsCount).associate { i ->
                    d.getElementName(i) to JsonObject(mapOf(
                        "type" to JsonPrimitive(typeName(d.getElementDescriptor(i))),
                        "optional" to JsonPrimitive(d.isElementOptional(i)),
                    ))
                }.toSortedMap())
                (0 until d.elementsCount).forEach { collect(d.getElementDescriptor(it), out) }
            }
            SerialKind.ENUM -> out[name] = JsonObject(mapOf("enum" to JsonArray((0 until d.elementsCount).map { JsonPrimitive(d.getElementName(it)) })))
            PolymorphicKind.SEALED -> {
                if (name in out) return
                val subs = d.getElementDescriptor(1)
                out[name] = JsonObject(mapOf("sealed" to JsonArray((0 until subs.elementsCount).map { JsonPrimitive(subs.getElementName(it)) }.sortedBy { it.content })))
                (0 until subs.elementsCount).forEach { collect(subs.getElementDescriptor(it), out) }
            }
            PolymorphicKind.OPEN, SerialKind.CONTEXTUAL -> out[name] = JsonObject(mapOf("open" to JsonPrimitive(true)))
            else -> Unit // primitives
        }
    }

    /** Sorts the differences between two shapes into who can no longer read what. */
    private class Compare(val tolerant: Boolean) {
        val oldCantRead = ArrayList<String>()
        val newCantRead = ArrayList<String>()
        val other = ArrayList<String>()

        fun format(name: String, a: JsonObject, b: JsonObject) {
            if (a["layout"] != b["layout"]) { oldCantRead += "$name: layout ${a["layout"]} -> ${b["layout"]}"; newCantRead += "$name: layout changed"; return }
            if (a["root"] != b["root"]) { oldCantRead += "$name: ${a["root"]} -> ${b["root"]}"; newCantRead += "$name: ${a["root"]} -> ${b["root"]}"; return }
            val ta = a["types"]?.jsonObject.orEmpty()
            val tb = b["types"]?.jsonObject.orEmpty()
            (ta.keys + tb.keys).forEach { t ->
                val x = ta[t]?.jsonObject
                val y = tb[t]?.jsonObject
                when {
                    x == null -> other += "new type $t"
                    y == null -> other += "type $t no longer used"
                    "enum" in x || "enum" in y -> list(t, x["enum"], y["enum"], "value")
                    "sealed" in x || "sealed" in y -> list(t, x["sealed"], y["sealed"], "subtype")
                    else -> fields(t, x, y)
                }
            }
        }

        private fun list(t: String, a: JsonElement?, b: JsonElement?, what: String) {
            val old = a?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty().toSet()
            val new = b?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty().toSet()
            (new - old).forEach { if (tolerant || t in GROWING) other += "$t: new $what $it" else oldCantRead += "$t: new $what $it" }
            (old - new).forEach { newCantRead += "$t: $what $it removed" }
        }

        private fun fields(t: String, a: JsonObject, b: JsonObject) {
            (a.keys + b.keys).forEach { f ->
                val x = a[f]?.jsonObject
                val y = b[f]?.jsonObject
                val xOpt = x?.get("optional")?.jsonPrimitive?.boolean == true
                val yOpt = y?.get("optional")?.jsonPrimitive?.boolean == true
                when {
                    x == null -> if (yOpt) other += "$t.$f added" else newCantRead += "$t.$f added without a default"
                    y == null -> if (xOpt) oldCantRead += "$t.$f removed (older apps would quietly use their default)" else oldCantRead += "$t.$f removed"
                    x["type"] != y["type"] -> { oldCantRead += "$t.$f: ${x["type"]} -> ${y["type"]}"; newCantRead += "$t.$f: ${x["type"]} -> ${y["type"]}" }
                    xOpt && !yOpt -> newCantRead += "$t.$f lost its default"
                    !xOpt && yOpt -> oldCantRead += "$t.$f got a default (it may be left out of files now)"
                }
            }
        }
    }

    @Test
    fun compareSortsChanges() {
        fun cls(vararg fields: Pair<String, Boolean>) = JsonObject(mapOf("types" to JsonObject(mapOf("T" to JsonObject(fields.associate { (n, opt) ->
            n to JsonObject(mapOf("type" to JsonPrimitive("kotlin.Int"), "optional" to JsonPrimitive(opt)))
        }))), "root" to JsonPrimitive("T")))
        Compare(false).apply { format("f", cls("a" to false), cls("a" to false, "b" to true)); assertEquals(listOf("T.b added"), other); assertTrue(oldCantRead.isEmpty() && newCantRead.isEmpty()) }
        Compare(false).apply { format("f", cls("a" to false), cls("a" to false, "b" to false)); assertEquals(1, newCantRead.size) }
        Compare(false).apply { format("f", cls("a" to false, "b" to false), cls("a" to false)); assertEquals(1, oldCantRead.size) }
        fun enum(vararg v: String) = JsonObject(mapOf("root" to JsonPrimitive("E"), "types" to JsonObject(mapOf("E" to JsonObject(mapOf("enum" to JsonArray(v.map(::JsonPrimitive))))))))
        Compare(false).apply { format("f", enum("A"), enum("A", "B")); assertEquals(1, oldCantRead.size) }
        Compare(true).apply { format("f", enum("A"), enum("A", "B")); assertTrue(oldCantRead.isEmpty()) }
        Compare(true).apply { format("f", enum("A", "B"), enum("A")); assertEquals(1, newCantRead.size) }
    }

    companion object {
        /**
         * Areas that look unreadable to this test but whose reader takes the version before too, by the version that
         * came with that. Each needs a test with older files: huaweiband has WatchStoreTest and the samples of BackupSamplesTest.
         */
        val MIGRATED = mapOf("huaweiband" to 2)

        val GROWING = setOf("app.fittrack.plugin.Metric", "app.fittrack.plugin.ActivityType")

        /**
         * A file of [f] with every field filled in, made from its description, for sample backups.
         * One item per subtype where a list holds a sealed type, so every kind gets written.
         */
        fun sampleOf(f: BackupFormats.Format): String {
            f.layout?.let { layout ->
                // Lines of older versions had fewer columns, so each column counts.
                val columns = layout.removePrefix("csv:").split(',')
                val numbers = mapOf("time" to 1767225600, "kind" to 1, "steps" to 812, "distanceM" to 640, "heartRate" to 98, "restingHeartRate" to 55, "oxygen" to 97, "stress" to 30, "bodyBattery" to 70, "respiration" to 14)
                return listOf(0, 60).joinToString("") { later -> columns.joinToString(",", postfix = "\n") { c -> (numbers.getValue(c) + if (c == "time") later else 0).toString() } }
            }
            val s = checkNotNull(f.serializer)
            if (f.lines) {
                val d = s.descriptor
                val subs = if (d.kind == PolymorphicKind.SEALED) d.getElementDescriptor(1).let { e -> (0 until e.elementsCount).map { e.getElementDescriptor(it) } } else listOf(d)
                return subs.joinToString("\n", postfix = "\n") { sub -> roundTrip(f, s, Sample().value(if (d.kind == PolymorphicKind.SEALED) d else sub, sub)) }
            }
            return roundTrip(f, s, Sample().value(s.descriptor))
        }

        @Suppress("UNCHECKED_CAST")
        private fun roundTrip(f: BackupFormats.Format, s: KSerializer<*>, e: JsonElement): String {
            val any = runCatching { f.json.decodeFromJsonElement(s, e) }
                .getOrElse { throw AssertionError("Sample for \"${f.name}\" doesn't read back: ${it.message}\n$e", it) }
            return f.json.encodeToString(s as KSerializer<Any?>, any)
        }
    }

    /** Builds JSON for a description, with plain but valid values. */
    private class Sample {
        private val stack = ArrayList<String>()

        fun value(d: SerialDescriptor, pick: SerialDescriptor? = null): JsonElement {
            val name = d.serialName.removeSuffix("?")
            if (name.startsWith("kotlinx.serialization.json.")) return when {
                name.endsWith("JsonArray") -> JsonArray(listOf(JsonPrimitive("sample")))
                name.endsWith("JsonPrimitive") || name.endsWith("JsonLiteral") -> JsonPrimitive("sample")
                name.endsWith("JsonNull") -> JsonNull
                else -> JsonObject(mapOf("sample" to JsonPrimitive("sample")))
            }
            return when (d.kind) {
                PrimitiveKind.STRING -> JsonPrimitive(when {
                    "LocalDate" in name -> "2026-01-05"
                    "LocalTime" in name -> "07:30"
                    "Instant" in name -> "2026-01-05T07:30:00Z"
                    else -> "sample"
                })
                PrimitiveKind.INT, PrimitiveKind.LONG, PrimitiveKind.SHORT, PrimitiveKind.BYTE -> JsonPrimitive(1)
                PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> JsonPrimitive(1.5)
                PrimitiveKind.BOOLEAN -> JsonPrimitive(true)
                PrimitiveKind.CHAR -> JsonPrimitive("a")
                SerialKind.ENUM -> JsonPrimitive(d.getElementName(0))
                StructureKind.LIST -> {
                    val e = d.getElementDescriptor(0)
                    if (name in stack) JsonArray(emptyList())
                    else if (e.kind == PolymorphicKind.SEALED) {
                        val subs = e.getElementDescriptor(1)
                        JsonArray((0 until subs.elementsCount).map { value(e, subs.getElementDescriptor(it)) })
                    } else JsonArray(listOf(value(e)))
                }
                StructureKind.MAP -> {
                    val k = d.getElementDescriptor(0)
                    val key = when (k.kind) { SerialKind.ENUM -> k.getElementName(0); PrimitiveKind.STRING -> "key"; else -> "1" }
                    JsonObject(mapOf(key to value(d.getElementDescriptor(1))))
                }
                StructureKind.OBJECT -> JsonObject(emptyMap())
                StructureKind.CLASS -> {
                    if (name in stack) return if (d.isNullable) JsonNull else JsonObject(emptyMap())
                    stack += name
                    val o = JsonObject((0 until d.elementsCount).associate { i -> d.getElementName(i) to value(d.getElementDescriptor(i)) })
                    stack.removeAt(stack.lastIndex)
                    o
                }
                PolymorphicKind.SEALED -> {
                    val subs = d.getElementDescriptor(1)
                    val sub = pick ?: subs.getElementDescriptor(0)
                    val body = value(sub).jsonObject
                    JsonObject(mapOf("type" to JsonPrimitive(sub.serialName)) + body)
                }
                else -> JsonNull
            }
        }
    }
}
