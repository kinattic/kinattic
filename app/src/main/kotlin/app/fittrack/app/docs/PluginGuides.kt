package app.fittrack.app.docs

import app.fittrack.shared.docs.Block

/** One plugin's part of the user guide, see [app.fittrack.pluginkit.PluginGuide.blocks]. */
typealias GuidePart = List<Block>

/**
 * The user guide with the [parts] the installed plugins bring, at the end of its last chapter, which is
 * theirs, and listed under that chapter in the table of contents. Search and links see one document.
 */
fun DocPage.withPluginGuides(parts: List<GuidePart>): DocPage {
    val guides = parts.filter { it.isNotEmpty() }
    val chapter = blocks.lastOrNull { it is Block.Heading && it.level == 2 } as? Block.Heading
    if (guides.isEmpty() || chapter == null) return this
    val entries = guides.map { g -> (g.first() as Block.Heading).let { Block.Item(1, null, "[${it.text}](#${it.anchor})") } }
    val contents = blocks.indexOfFirst { it is Block.Item && it.text.endsWith("](#${chapter.anchor})") }
    return DocPage(name, title, blocks.take(contents + 1) + (if (contents >= 0) entries else emptyList()) + blocks.drop(contents + 1) + guides.flatten())
}
