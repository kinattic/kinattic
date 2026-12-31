package app.fittrack.content

import kotlinx.serialization.json.JsonObject

/**
 * Items of one [section] written in an editor of the app (rides, runs, training plans). Each is a
 * content pack of its own with one item in it, under the same id: listed, switched off, shared and
 * deleted in Plugins and content like any installed file, and in every backup.
 *
 * Ids start with [prefix]. The restore report names these packs by it, so a prefix never changes.
 */
class MadeItems(val prefix: String, private val section: String) {
    private fun pack(id: String): InstalledPack? =
        if (id.startsWith(prefix)) ContentLibrary.state.value.packs.firstOrNull { it.id == id && !it.bundled } else null

    fun isMade(id: String): Boolean = pack(id) != null

    /** The item with its texts as they were typed, where the lists show them translated. */
    fun original(id: String): JsonObject? = pack(id)?.pack?.content?.get(section)?.firstOrNull()

    /** Installs the item as a new one, or as the next version of [id]. Returns its id. */
    fun save(id: String?, name: String, description: String, nowMs: Long, item: (id: String) -> JsonObject): String {
        val packId = id ?: (prefix + nowMs.toString(36))
        ContentLibrary.install(
            ContentPack(
                id = packId, version = (pack(packId)?.version ?: 0) + 1, name = name, description = description,
                content = mapOf(section to listOf(item(packId))),
            ),
            nowMs,
        )
        return packId
    }

    /** The item is all its file holds, so the whole file goes. */
    fun delete(id: String) { if (isMade(id)) ContentLibrary.delete(id) }
}
