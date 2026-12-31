package app.fittrack.content

/** A plugin that is part of the app and keeps things people can add, change and share as content files. */
interface BringsContent {
    /** The kinds of items it reads from packs. Asked again after a change of language. */
    val contentKinds: List<ContentKind>
}

/** One section of a content pack, as its plugin names it. */
class ContentKind(
    val section: ContentSection<*>,
    /** Its heading, in the plural. */
    val title: String,
    /** One of the names a plugin file can use too. Left out, it is the plugin's own icon. */
    val icon: String? = null,
)
