package app.fittrack.content

import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI

/** A place on the internet the free searches of a plugin look in, as its settings show it. */
data class SearchSource(
    /** Empty for one that is being added. */
    val id: String,
    val name: String,
    /** One of [SearchSources.kinds]: how to ask it and read its answers. */
    val kind: String,
    val address: String,
    /** Off until the person turns it on, e.g. a collection without a license. */
    val startsOff: Boolean = false,
)

/** A way to ask a source, for the choice when one is added. */
class SourceKind(
    val id: String,
    val label: String,
    /** What to type as the address. */
    val hint: String,
    /** An address of this kind, to start from. */
    val example: String,
    /** Its server wants a key. Where to get one, or null when it takes none. */
    val keyPage: String? = null,
)

/**
 * The places one plugin searches: those of the content files that are on, and the ones the person added or
 * changed in the plugin's settings. Theirs are content files too (one each, see [packId]), so they are in every
 * backup and can be shared. Which ones are switched off, and keys, are settings of the plugin: the same
 * collection can be on for rides and off for runs, and a key never leaves with a shared file.
 */
abstract class SearchSources(
    private val section: ContentSection<*>,
    private val settings: PluginSettings,
) {
    abstract val kinds: List<SourceKind>

    /** The items of [pack] this plugin can search. */
    protected abstract fun read(pack: InstalledPack): List<SearchSource>

    /** [source] as it is written in a file. */
    protected abstract fun write(source: SearchSource): JsonObject

    /** The address as it is saved, from what was typed or pasted; null when it can't be one of [kind]. */
    abstract fun address(kind: String, typed: String): String?

    /** Asks [source] something simple and says what came back. Throws, with words for the person, when it fails. */
    abstract suspend fun tryOut(source: SearchSource, key: String?): String

    private val _changes = MutableStateFlow(0)
    /** Another value whenever something was switched or saved here. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun packId(id: String): String =
        if (id.startsWith(PREFIX)) id else PREFIX + id.lowercase().replace(Regex("[^a-z0-9._-]"), "-").take(60)

    private fun packs() = ContentLibrary.state.value.packs.filter { it.enabled }

    /** Every source there is, on or off. The person's version of one takes its place in the list. */
    val all: List<SearchSource>
        get() {
            val mine = packs().filter { it.id.startsWith(PREFIX) }.flatMap(::read).associateBy { it.id }
            val others = packs().filter { !it.id.startsWith(PREFIX) }.flatMap(::read)
                .filter { ContentLibrary.key(section.name, it.id) !in ContentLibrary.state.value.hidden }
            return (others.map { mine[it.id] ?: it } + mine.values).distinctBy { it.id }
        }

    /** Where to look now. */
    val inUse: List<SearchSource> get() = all.filter(::isOn)

    private fun ids(key: String): Set<String> = settings.getString(key).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet()
    private fun putIds(key: String, ids: Set<String>) = settings.putString(key, ids.joinToString("\n").ifEmpty { null })
    private fun off(): Set<String> = ids(KEY_OFF)
    private fun isOn(s: SearchSource): Boolean = s.id !in off() && (!s.startsOff || s.id in ids(KEY_ON))
    fun isOn(id: String): Boolean = all.firstOrNull { it.id == id }?.let(::isOn) ?: (id !in off())
    fun switch(id: String, on: Boolean) {
        putIds(KEY_OFF, if (on) off() - id else off() + id)
        putIds(KEY_ON, if (on) ids(KEY_ON) + id else ids(KEY_ON) - id)
        _changes.value++
    }

    fun keyOf(id: String): String? = settings.getString(KEY_KEY + id)?.takeIf { it.isNotBlank() }

    /** The person made this one or changed it, so it can be deleted or put back. */
    fun isMine(id: String): Boolean = ContentLibrary.state.value.packs.any { it.id == packId(id) }

    /** It also comes from another file: deleting the person's version brings that one back. */
    fun hasOriginal(id: String): Boolean = packs().any { p -> !p.id.startsWith(PREFIX) && read(p).any { it.id == id } }

    /** Adds [source], or saves the person's version of it. */
    fun save(source: SearchSource, key: String?, nowMs: Long = System.currentTimeMillis()): String {
        val id = source.id.ifEmpty { PREFIX + nowMs.toString(36) }
        val pack = packId(id)
        val before = ContentLibrary.state.value.packs.firstOrNull { it.id == pack }
        ContentLibrary.install(
            ContentPack(
                id = pack, version = (before?.version ?: 0) + 1, name = source.name.trim(), description = source.address,
                content = mapOf(section.name to listOf(write(source.copy(id = id, name = source.name.trim())))),
            ),
            nowMs,
        )
        settings.putString(KEY_KEY + id, key?.trim()?.takeIf { it.isNotEmpty() })
        _changes.value++
        return id
    }

    /** Takes the person's version away. One that came with a file is as it was there again. */
    fun delete(id: String) {
        ContentLibrary.delete(packId(id))
        settings.putString(KEY_KEY + id, null)
        putIds(KEY_OFF, off() - id)
        putIds(KEY_ON, ids(KEY_ON) - id)
        _changes.value++
    }

    /** A file with [source] for other people, without the key. */
    fun share(source: SearchSource): ContentPack = ShareFile().also { it.add(section.name, write(source)) }.build(source.name)

    companion object {
        /** Ids of the files with the person's own sources. The restore report names them by it, so it never changes. */
        const val PREFIX = "my-source-"
        private const val KEY_OFF = "search.off"
        /** Sources that start off ([SearchSource.startsOff]) and were turned on. */
        private const val KEY_ON = "search.on"
        private const val KEY_KEY = "search.key."

        /** What a search says when there is nowhere left to look. */
        fun noneOn(): String = tr("Every search source is off. Turn one on in the settings of this tab.")
    }
}

/**
 * A source with a web address, the form [Sections.FOOD_SOURCES] and [Sections.EXERCISE_SOURCES] have in files.
 * One of a kind this version doesn't know, or without a safe address, is skipped.
 */
@Serializable
data class WebSource(val id: String, val name: String, val kind: String, val address: String) {
    companion object {
        fun section(name: String, kinds: Set<String>) = typedSection(name, serializer(), WebSource::id) { s, pack ->
            s.takeIf { it.kind in kinds && clean(it.address) == it.address }?.copy(name = pack.text(s.name))
        }

        /**
         * A typed or pasted [address] in the form it is asked: https only, since Android refuses anything else, without
         * a slash at the end. The page GitHub shows for a file becomes the file itself. Null when it is no web address.
         */
        fun clean(address: String): String? {
            val typed = address.trim().trimEnd('/')
            val full = if ("://" in typed) typed.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://") else "https://$typed"
            val file = Regex("https://github\\.com/([^/]+/[^/]+)/(?:blob|raw)/(.+)").matchEntire(full)
                ?.let { "https://raw.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}" } ?: full
            val uri = runCatching { URI(file) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            return file.takeIf { uri.scheme.equals("https", ignoreCase = true) && uri.userInfo == null && '.' in host.trim('.') && file.length <= 500 }
        }
    }
}

/** [SearchSources] for a section of [WebSource]s. */
abstract class WebSources(private val section: ContentSection<WebSource>, settings: PluginSettings) : SearchSources(section, settings) {
    override fun read(pack: InstalledPack) = section.read(pack).map { SearchSource(it.id, it.name, it.kind, it.address) }
    override fun write(source: SearchSource) = jsonOf(
        "id" to JsonPrimitive(source.id), "name" to JsonPrimitive(source.name),
        "kind" to JsonPrimitive(source.kind), "address" to JsonPrimitive(source.address),
    )
    override fun address(kind: String, typed: String) = WebSource.clean(typed)
}
