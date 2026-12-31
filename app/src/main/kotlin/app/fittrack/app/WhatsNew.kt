package app.fittrack.app

import android.content.res.AssetManager
import android.util.Log
import app.fittrack.plugin.I18n
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** What changed in the app, for the user: the files of the repo's whats-new/ folder (its README has the format). */
object WhatsNew {
    enum class Kind(val key: String) { NEW("new"), FIXED("fixed") }

    /**
     * [id] is the file's name without its ending. [release] is the version code the change came out in, only known for
     * those from before the app remembered which ones it has shown. [texts] is by language tag.
     */
    data class Note(val id: String, val kind: Kind, val release: Int?, val texts: Map<String, String>) {
        /** In the app's language, else in another variety of it, else in English. */
        val text: String
            get() {
                val tag = I18n.activeTag
                return texts[tag] ?: texts.entries.firstOrNull { it.key.substringBefore('-') == tag.substringBefore('-') }?.value ?: texts.getValue("en")
            }
    }

    private const val FOLDER = "whats-new"

    /** Every change this version knows of, the newest first. One that can't be read is left out. */
    fun all(assets: AssetManager): List<Note> = assets.list(FOLDER).orEmpty().filter { it.endsWith(".json") }.sortedDescending().mapNotNull { file ->
        runCatching { parse(file.removeSuffix(".json"), assets.open("$FOLDER/$file").bufferedReader().use { it.readText() }) }
            .onFailure { Log.w("update", "could not read $file", it) }.getOrNull()
    }

    fun parse(id: String, text: String): Note {
        val o: JsonObject = Json.parseToJsonElement(text).jsonObject
        val kind = (o["kind"] as? JsonPrimitive)?.contentOrNull
        val texts = o.filterKeys { it != "kind" && it != "release" }.mapValues { (it.value as JsonPrimitive).content }
        require("en" in texts) { "no English text" }
        return Note(id, Kind.entries.first { it.key == kind }, (o["release"] as? JsonPrimitive)?.intOrNull, texts)
    }

    /**
     * Those the user has not been shown. [seen] is null when the version before, with the code [from], did not
     * write that down; then the changes it already had are told by their release.
     */
    fun since(notes: List<Note>, seen: Set<String>?, from: Long): List<Note> =
        notes.filter { if (seen != null) it.id !in seen else it.release == null || it.release > from }
}
