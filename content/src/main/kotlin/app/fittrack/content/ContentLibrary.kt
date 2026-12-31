package app.fittrack.content

import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.plugin.writeSafely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException

/** One entry of catalog.json, the list of packs that ship with the app (written by tools/build_content_catalog.py). */
@Serializable
data class CatalogEntry(
    val id: String,
    val version: Int,
    val file: String,
    val sha256: String,
    val contents: Map<String, Int> = emptyMap(),
    /** A file from external-packs/, installed on first start and the user's from then on. False: part of the app. */
    val external: Boolean = false,
)

@Serializable
data class Catalog(val format: String, val formatVersion: Int, val packs: List<CatalogEntry>)

/** A pack on this phone. */
class InstalledPack internal constructor(
    val id: String,
    val version: Int,
    /** Part of the app (the language packs): can be turned off, not deleted. */
    val bundled: Boolean,
    /** Turned off packs leave every list, but what already uses them (routines, plans) keeps working. */
    val enabled: Boolean,
    val installedMs: Long,
    /** Installed on first start and not replaced by the user since. */
    val byDefault: Boolean = false,
    /** Does not work with this version of the app, so it is off whatever the user chose, see [ContentLibrary.block]. */
    val blocked: Boolean = false,
    load: () -> ContentPack,
) {
    val pack: ContentPack by lazy(load)
}

/**
 * Every content pack on the phone. Nearly all are files: the default ones (external-packs/ in the
 * repository: exercises, foods, workouts...) are installed on first start, the rest is added by the
 * user, and all of them can be replaced, turned off or deleted. Only language packs are part of the app.
 *
 * Packs only ever add to what the lists show. The user's own foods, exercises, routines, workouts
 * and history stay in the files they were always in and are never touched from here.
 *
 * On disk (inside filesDir, so whole-app backups carry it):
 *  - `content/state.json`      which packs are off, which single items were removed, which files are installed
 *  - `content/packs/<id>.json` the installed pack files
 *
 * With no state.json, as after updating from a version without packs or restoring an old backup,
 * all default files are installed again.
 */
object ContentLibrary {
    /** An immutable snapshot of what is installed. */
    class State internal constructor(
        val packs: List<InstalledPack>,
        /** Bundled packs replaced by a newer installed file, still used to look items up by id. */
        internal val superseded: List<InstalledPack>,
        internal val hidden: Set<String>,
        /** Files on the phone that this version of the app cannot use, see [block]. */
        val blocked: Set<String> = emptySet(),
    )

    @Serializable
    private data class FileEntry(
        val id: String,
        val version: Int,
        val installedMs: Long,
        /** Added by the user, so app updates never replace it. */
        val own: Boolean = false,
    )

    @Serializable
    private data class Saved(
        val formatVersion: Int = 1,
        val off: Set<String> = emptySet(),
        /** "section:itemId" of single items the user removed from their lists. */
        val hidden: Set<String> = emptySet(),
        val files: List<FileEntry> = emptyList(),
        /** Files installed by default (id to version), so one the user deleted stays deleted. */
        val defaults: Map<String, Int> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private const val ROOT = "/app/fittrack/content/"

    /** Default files that no longer come with the app. They leave the phone too, unless the user made them their own. */
    val retired: Set<String> = setOf("rides-bullwatt")

    private fun resource(path: String): String =
        checkNotNull(ContentLibrary::class.java.getResourceAsStream(ROOT + path)) { "missing $path" }.bufferedReader().use { it.readText() }

    val catalog: Catalog by lazy { json.decodeFromString(Catalog.serializer(), resource("catalog.json")) }
    private val bundledPacks = HashMap<String, Lazy<ContentPack>>()
    private fun bundled(e: CatalogEntry): Lazy<ContentPack> =
        synchronized(bundledPacks) { bundledPacks.getOrPut(e.id) { lazy { ContentPack.parse(resource(e.file)) } } }

    /** The packs that are part of the app, whether on or off. */
    fun bundledPacks(): List<ContentPack> = catalog.packs.filter { !it.external }.map { bundled(it).value }

    private var dir: File? = null
    private var saved = Saved()
    private var blocked: Set<String> = emptySet()
    private val _state by lazy { MutableStateFlow(build()) }

    /** Changes whenever a pack or item is added, removed or switched, so screens can refresh. */
    val state: StateFlow<State> get() = _state.asStateFlow()

    /** Throws a [ContentException] for a file that must not be installed. */
    private var mayInstall: (ContentPack) -> Unit = {}

    /**
     * Loads what is installed under [filesDir]. Call once at startup, before plugins attach.
     * [mayInstall] is asked about every file before it is installed, however it got here.
     * [blocked] are the files an earlier check found not to work with this version.
     */
    @Synchronized
    fun start(filesDir: File, mayInstall: (ContentPack) -> Unit = this.mayInstall, blocked: Set<String> = emptySet()) {
        this.mayInstall = mayInstall
        this.blocked = blocked
        dir = File(filesDir, "content")
        saved = runCatching { json.decodeFromString(Saved.serializer(), File(dir, "state.json").readText()) }.getOrDefault(Saved())
        runCatching { removeRetired() }
        runCatching { installDefaults() } // when the phone is full they are still read from the app, and tried again next time
        _state.value = build()
    }

    private fun packFile(id: String) = File(File(checkNotNull(dir) { "ContentLibrary.start was not called" }, "packs"), "$id.json")

    private fun build(): State {
        val files = saved.files.filter { packFile(it.id).exists() }.associateBy { it.id }
        val superseded = ArrayList<InstalledPack>()
        val packs = ArrayList<InstalledPack>()
        fun fromFile(f: FileEntry, bundled: Boolean) = InstalledPack(f.id, f.version, bundled, f.id !in saved.off && f.id !in blocked, f.installedMs, f.id in saved.defaults && !f.own, f.id in blocked) {
            // For a file damaged after installing: the original if the app has one, else empty, rather than breaking the lists.
            runCatching { ContentPack.parse(packFile(f.id).readText()) }.getOrElse { catalog.packs.firstOrNull { it.id == f.id }?.let { bundled(it).value } ?: ContentPack(id = f.id, version = f.version, name = f.id) }
        }
        catalog.packs.forEach { e ->
            val source = bundled(e)
            val file = files[e.id]
            val fromApp = InstalledPack(e.id, e.version, !e.external, e.id !in saved.off, 0, byDefault = e.external) { source.value }
            if (e.external) {
                if (file != null) packs += fromFile(file, bundled = false) else if (e.id !in saved.defaults) packs += fromApp
                // Routines and plans keep finding items of a default file that was changed or deleted.
                if (packs.lastOrNull() !== fromApp) superseded += fromApp
            } else {
                val newer = file?.takeIf { (it.own || it.version > e.version) && it.id !in blocked }
                if (newer != null) { packs += fromFile(newer, bundled = true); superseded += fromApp } else packs += fromApp
            }
        }
        val inApp = catalog.packs.mapTo(HashSet()) { it.id }
        files.values.filter { it.id !in inApp }.forEach { packs += fromFile(it, bundled = false) }
        return State(packs, superseded, saved.hidden, blocked)
    }

    /**
     * Version of each default file as it was last installed under [filesDir], or null when the app never
     * ran there. Can be asked before [start], which installs the new ones.
     */
    fun defaultsUnder(filesDir: File): Map<String, Int>? {
        val f = File(filesDir, "content/state.json").takeIf { it.exists() } ?: return null
        return runCatching { json.decodeFromString(Saved.serializer(), f.readText()).defaults }.getOrDefault(emptyMap())
    }

    /**
     * Says which files on the phone do not work with this version of the app. They stay installed but
     * off, and the user's own choice comes back once they work again. A file that replaces a pack inside
     * the app makes way for that pack. Installing a file again, which checks it, or deleting it ends it.
     */
    @Synchronized
    fun block(ids: Set<String>) {
        if (ids == blocked) return
        blocked = ids
        _state.value = build()
    }

    private fun update(next: Saved) {
        val d = checkNotNull(dir) { "ContentLibrary.start was not called" }
        d.mkdirs()
        writeSafely(File(d, "state.json"), json.encodeToString(Saved.serializer(), next))
        saved = next
        _state.value = build()
    }

    private fun writeSafely(f: File, text: String) =
        try { f.writeSafely(text) } catch (e: IOException) { throw ContentException(tr("Could not save the content on this phone.")) }

    /** What installing [pack] would mean, for the preview. */
    enum class Standing { NEW, UPDATE, SAME, OLDER }

    fun standing(pack: ContentPack): Standing {
        val have = state.value.packs.firstOrNull { it.id == pack.id } ?: return Standing.NEW
        return when {
            pack.version > have.version -> Standing.UPDATE
            pack.version < have.version -> Standing.OLDER
            // Edited without raising the version: still a change.
            pack != have.pack -> Standing.UPDATE
            else -> Standing.SAME
        }
    }

    /**
     * Adds a pack (or replaces an older version of it) and turns it on. Items the user had removed
     * from their lists come back, since they asked for this pack again.
     */
    @Synchronized
    fun install(pack: ContentPack, nowMs: Long = System.currentTimeMillis()) {
        mayInstall(pack)
        val shipped = catalog.packs.firstOrNull { it.id == pack.id }
        val next = shown(pack)
        val old = standing(pack) == Standing.OLDER
        if (!old) blocked = blocked - pack.id
        when {
            old -> throw ContentException(tr("You already have a newer version of this pack."))
            // The copy inside the app is as good, so there is no file to keep.
            shipped != null && !shipped.external && pack == bundled(shipped).value -> update(next.copy(files = saved.files.filter { it.id != pack.id }))
            // The default file as it is: put back, not made the user's own.
            shipped != null && shipped.external && pack == bundled(shipped).value -> restore(shipped, next, nowMs)
            else -> {
                writeSafely(packFile(pack.id), ContentPack.encode(pack))
                update(next.copy(files = saved.files.filter { it.id != pack.id } + FileEntry(pack.id, pack.version, nowMs, own = true)))
            }
        }
    }

    /**
     * Installs the default files, each version once. One the user deleted stays deleted, one they
     * replaced stays theirs, and packs they turned off or items they removed stay that way.
     */
    private fun installDefaults(nowMs: Long = System.currentTimeMillis()) {
        var next = saved
        catalog.packs.filter { it.external }.forEach { e ->
            val before = saved.defaults[e.id]
            if (before != null && before >= e.version) return@forEach
            val have = saved.files.firstOrNull { it.id == e.id && packFile(e.id).exists() }
            val files = when {
                before != null && (have == null || have.own) -> next.files
                // As new or newer, so it was added by hand.
                have != null && have.version >= e.version -> next.files.map { if (it.id == e.id) it.copy(own = true) else it }
                else -> {
                    writeSafely(packFile(e.id), resource(e.file))
                    next.files.filter { it.id != e.id } + FileEntry(e.id, e.version, nowMs)
                }
            }
            next = next.copy(files = files, defaults = next.defaults + (e.id to e.version))
        }
        if (next != saved) update(next)
    }

    private fun removeRetired() {
        val gone = retired.filter { id -> saved.files.none { it.id == id && it.own } }.toSet()
        if (saved.files.none { it.id in gone } && saved.defaults.keys.none { it in gone }) return
        update(saved.copy(files = saved.files.filter { it.id !in gone }, off = saved.off - gone, defaults = saved.defaults - gone))
        gone.forEach { packFile(it).delete() }
    }

    /** Every file the user added or changed, whether it is on, off or blocked. A damaged one comes back without content. */
    @Synchronized
    fun files(): List<ContentPack> = saved.files.filter { it.own || catalog.packs.none { e -> e.id == it.id } }.mapNotNull { f ->
        val file = packFile(f.id).takeIf { it.exists() } ?: return@mapNotNull null
        runCatching { ContentPack.parse(file.readText()) }.getOrElse { ContentPack(id = f.id, version = f.version, name = f.id) }
    }

    /** A pack as it is inside the app. */
    fun original(e: CatalogEntry): ContentPack = bundled(e).value

    /** Whether [id] is one of the files installed on first start, so the original can be put back. */
    fun isDefault(id: String): Boolean = catalog.packs.any { it.id == id && it.external }

    /** Default files the user deleted or replaced with their own version. */
    val restorable: List<ContentPack>
        get() = catalog.packs.filter { e -> e.external && state.value.packs.none { it.id == e.id && it.byDefault } }.map { bundled(it).value }

    /** Puts a default file back as it came with the app, instead of the user's version if there is one. */
    @Synchronized
    fun restore(id: String) {
        val e = catalog.packs.first { it.id == id && it.external }
        restore(e, shown(bundled(e).value), System.currentTimeMillis())
    }

    /** With [pack] on and none of its items removed. */
    private fun shown(pack: ContentPack): Saved {
        val keys = pack.content.flatMap { (s, items) -> items.mapNotNull { o -> itemId(s, o)?.let { key(s, it) } } }.toSet()
        return saved.copy(off = saved.off - pack.id, hidden = saved.hidden - keys)
    }

    private fun restore(e: CatalogEntry, base: Saved, nowMs: Long) {
        writeSafely(packFile(e.id), resource(e.file))
        update(base.copy(files = base.files.filter { it.id != e.id } + FileEntry(e.id, e.version, nowMs), defaults = base.defaults + (e.id to e.version)))
    }

    /** Turns a pack on or off. */
    @Synchronized
    fun setEnabled(id: String, on: Boolean) = update(saved.copy(off = if (on) saved.off - id else saved.off + id))

    /** Deletes an installed pack file. A pack that is part of the app goes back to the version inside the app. */
    @Synchronized
    fun delete(id: String) {
        blocked = blocked - id
        update(saved.copy(files = saved.files.filter { it.id != id }, off = saved.off - id))
        packFile(id).delete()
    }

    /** Takes one item off its list (it came from a pack, so there is no own copy to delete). */
    @Synchronized
    fun removeItem(section: String, id: String) = update(saved.copy(hidden = saved.hidden + key(section, id)))

    internal fun key(section: String, id: String) = "$section:$id"

    /** Activities are known by their English name, everything else has an id. */
    private fun itemId(section: String, o: JsonObject): String? = o.string(if (section == Sections.ACTIVITIES) "name" else "id")
}

/**
 * One kind of item (foods, ride workouts...) read from every pack. The owning plugin supplies how to
 * [decode] an item; items it cannot read are skipped, so one bad entry never hides the rest.
 */
class ContentSection<T : Any>(
    val name: String,
    private val idOf: (T) -> String,
    private val decode: (JsonObject, InstalledPack) -> T?,
) {
    private class Snapshot<T>(val state: ContentLibrary.State, val language: String, val items: List<T>, loadInstalled: () -> List<T>) {
        val installed: List<T> by lazy(loadInstalled)
        var everything: Map<String, T>? = null
    }

    @Volatile private var cache: Snapshot<T>? = null

    /** Items of one pack this plugin can use. */
    fun read(pack: InstalledPack): List<T> = pack.pack.content[name].orEmpty().mapNotNull { o -> runCatching { decode(o, pack) }.getOrNull() }

    /** Same, for a pack that is not installed yet (the preview before adding a file). */
    fun read(pack: ContentPack): List<T> = read(InstalledPack(pack.id, pack.version, bundled = false, enabled = true, installedMs = System.currentTimeMillis()) { pack })

    private fun snapshot(): Snapshot<T> {
        val s = ContentLibrary.state.value
        val lang = I18n.activeTag
        cache?.let { if (it.state === s && it.language == lang) return it }
        val items = s.packs.filter { it.enabled }.flatMap(::read)
            .filter { ContentLibrary.key(name, idOf(it)) !in s.hidden }
            .distinctBy(idOf)
        return Snapshot(s, lang, items) { s.packs.flatMap(::read).distinctBy(idOf) }.also { cache = it }
    }

    /** What the lists show: items of every pack that is on, in pack order. The first of two equal ids wins. */
    val items: List<T> get() = snapshot().items

    /** Items of every pack on the phone, also of packs that are off. */
    val installed: List<T> get() = snapshot().installed

    /** An item by id, also from packs that are off or items taken off the list, so saved routines and plans keep working. */
    fun find(id: String): T? {
        val s = snapshot()
        s.items.firstOrNull { idOf(it) == id }?.let { return it }
        val all = s.everything ?: (s.state.packs + s.state.superseded).flatMap(::read).asReversed().associateBy(idOf).also { s.everything = it }
        return all[id]
    }

    /**
     * For lists where one set applies at a time, such as heart rate zones: what the user's own files
     * hold, else what came with the app, also when that file was turned off, so there is always one.
     */
    fun inUse(where: (T) -> Boolean = { true }): List<T> {
        val s = ContentLibrary.state.value
        val on = s.packs.filter { it.enabled }
        return sequenceOf(on.filter { !it.byDefault }, on, s.superseded, s.packs)
            .map { packs -> packs.flatMap(::read).filter(where).distinctBy(idOf) }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    /** For settings known by a fixed id: the user's own version of [id] first, then the one that came with the app. */
    fun inUse(id: String): T? = inUse { idOf(it) == id }.firstOrNull()

    /** The pack an item comes from, or null for something the user made. */
    fun packOf(id: String): InstalledPack? = origin(id)?.first

    /** Pack and original JSON of an item, or null for something the user made. */
    private fun origin(id: String): Pair<InstalledPack, JsonObject>? {
        val s = ContentLibrary.state.value
        return (s.packs.filter { it.enabled } + s.packs.filter { !it.enabled } + s.superseded).firstNotNullOfOrNull { p ->
            p.pack.content[name].orEmpty().firstOrNull { o -> runCatching { decode(o, p)?.let(idOf) }.getOrNull() == id }?.let { p to it }
        }
    }

    /**
     * Puts an item in a file to share and returns the id it has there. [own] is the user's version;
     * pass null for one that came from a pack, which is then copied as written, with its translations
     * and license.
     */
    fun addTo(file: ShareFile, id: String, own: JsonObject?): String {
        if (own != null) return file.add(name, own)
        val (pack, item) = origin(id) ?: throw ContentException(tr("This item cannot be shared."))
        return file.add(name, item, pack)
    }
}

private val lenient = Json { ignoreUnknownKeys = true }

/**
 * A section whose items are a plain serializable class. [finish] translates its texts and may drop
 * an item by returning null; checks that belong to the class itself go in its `init`.
 */
fun <T : Any> typedSection(
    name: String, serializer: KSerializer<T>, idOf: (T) -> String, finish: (T, ContentPack) -> T? = { t, _ -> t },
) = ContentSection(name, idOf) { o, p -> lenient.decodeFromJsonElement(serializer, o).takeIf { idOf(it).isNotBlank() }?.let { finish(it, p.pack) } }
