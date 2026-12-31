package app.fittrack.content

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.security.MessageDigest
import java.text.Normalizer

/** The text under [key] as it is, also a number written out; null when there is none. */
fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull


/** Reading helpers for the section decoders. */
fun JsonObject.str(key: String, max: Int = 200): String? = string(key)?.trim()?.takeIf { it.isNotEmpty() }?.take(max)
fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
fun JsonObject.whole(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
/** A number, also one an AI wrote as text ("3", "2.5"). */
fun JsonObject.looseNumber(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
fun JsonObject.strings(key: String): List<String> = (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

/** Drops nulls, so shared files stay short. */
fun jsonOf(vararg pairs: Pair<String, JsonElement?>): JsonObject = JsonObject(pairs.mapNotNull { (k, v) -> v?.let { k to it } }.toMap())

/**
 * Builds a `.fittrack` file from items people picked to share.
 *
 * Something the user made gets an id worked out from its content. Sharing it twice gives the same
 * file, an edited version arrives as a separate item, and nothing the other person already has is
 * overwritten. Items from a bundled pack keep their id, so the other phone sees it already has them.
 */
class ShareFile {
    private val content = LinkedHashMap<String, MutableList<JsonObject>>()
    private val sources = LinkedHashSet<ContentPack>()
    private val translations = LinkedHashMap<String, MutableMap<String, String>>()

    /** Adds an item and returns the id it has in the file. [from] is the pack it came from, if any. */
    fun add(section: String, item: JsonObject, from: InstalledPack? = null): String {
        val old = checkNotNull(item.string("id"))
        val id = if (from != null) old else {
            val body = JsonObject(item.filterKeys { it != "id" })
            "s-" + hash(section + canonical(body))
        }
        // The license and credits of borrowed content travel with it.
        from?.pack?.takeIf { it.license.isNotBlank() }?.let { sources += it }
        from?.pack?.translations?.forEach { (lang, table) ->
            texts(item).forEach { t -> table[t]?.let { translations.getOrPut(lang) { LinkedHashMap() }[t] = it } }
        }
        val list = content.getOrPut(section) { mutableListOf() }
        if (list.none { it.string("id") == id }) list += JsonObject(mapOf("id" to JsonPrimitive(id)) + item.filterKeys { it != "id" })
        return id
    }

    fun build(name: String, description: String = ""): ContentPack = ContentPack(
        id = "share-" + hash(content.entries.joinToString { it.key + it.value.joinToString { o -> canonical(o) } }),
        name = name.ifBlank { "KinAttic" }.take(120),
        description = description.take(600),
        author = sources.map { it.author }.distinct().joinToString("; "),
        license = sources.map { it.license }.distinct().joinToString("; "),
        licenseUrl = sources.map { it.licenseUrl }.distinct().joinToString("; "),
        attribution = sources.map { it.attribution }.distinct().joinToString("; "),
        content = content,
        translations = translations,
    )

    companion object {
        private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

        private fun texts(e: JsonElement): List<String> = when (e) {
            is JsonObject -> e.values.flatMap(::texts)
            is JsonArray -> e.flatMap(::texts)
            is JsonPrimitive -> if (e.isString) listOf(e.content) else emptyList()
        }

        /** The same text for the same content, whatever order the keys were in. */
        private fun canonical(e: JsonElement): String = when (e) {
            is JsonObject -> e.toSortedMap().entries.joinToString(",", "{", "}") { "\"${it.key}\":${canonical(it.value)}" }
            is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
            else -> e.toString()
        }

        /** "Push day.fittrack": a name that is safe in every file system. */
        fun fileName(name: String): String {
            val plain = Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            val safe = plain.replace(Regex("[^A-Za-z0-9 _-]+"), " ").replace(Regex(" +"), " ").trim().take(50).trim()
            return safe.ifEmpty { "workout" } + "." + ContentPack.EXTENSION
        }
    }
}
