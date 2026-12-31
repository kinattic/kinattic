package app.fittrack.pluginkit

import app.fittrack.plugin.I18n
import app.fittrack.shared.docs.Block
import app.fittrack.shared.docs.Inline
import app.fittrack.shared.docs.Markdown

/**
 * The user guide a plugin brings: Markdown lines by language tag, "en" always. The app shows it as a part
 * of its own guide while the plugin is on. docs/plugin-api.md says what authors can use.
 */
object PluginGuide {
    const val ENGLISH = "en"
    const val MAX_LETTERS = 20_000
    private const val MIN_LETTERS = 80

    /** The app's documents a guide can link to. */
    val documents = setOf("user-guide.md", "quick-start.md", "calories.md", "content-packs.md", "plugin-api.md")

    /** A plugin's name is a heading of this level in the app's guide; the guide's own headings (2 and lower) go below it. */
    private const val NAME_LEVEL = 3

    /** Where the guide of a plugin starts in the app's guide. */
    fun anchor(packId: String) = "plugin-$packId"

    /** The guide in the app's language, else in English, as blocks to put into the app's guide under the plugin's [name]. */
    fun blocks(packId: String, name: String, guide: Map<String, List<String>>, tag: String = I18n.activeTag): List<Block> {
        val lines = guide[tag] ?: guide[ENGLISH] ?: return emptyList()
        // Anchors only have to differ within one guide, so here each gets the plugin's in front.
        val text = lines.joinToString("\n").replace("](#", "](#${anchor(packId)}-")
        return listOf(Block.Heading(NAME_LEVEL, name, anchor(packId))) + Markdown.parse(text).map { b ->
            if (b is Block.Heading) b.copy(level = b.level + NAME_LEVEL - 1, anchor = "${anchor(packId)}-${b.anchor}") else b
        }
    }

    /** What keeps a guide from being shown, for its author. */
    fun problems(guide: Map<String, List<String>>?): List<String> = buildList {
        if (guide?.get(ENGLISH) == null) add("\"guide\" needs the lines in English, under \"$ENGLISH\"")
        guide.orEmpty().forEach { (tag, lines) ->
            val text = lines.joinToString("\n")
            if (text.trim().length < MIN_LETTERS) add("$tag: say in at least $MIN_LETTERS characters what it does and how to use it")
            if (text.length > MAX_LETTERS) add("$tag: longer than $MAX_LETTERS characters")
            val blocks = Markdown.parse(text)
            val headings = blocks.filterIsInstance<Block.Heading>()
            if (headings.any { it.level !in 2..3 }) add("$tag: headings start with ## or ###; the app puts the plugin's name above them")
            if (blocks.any { it is Block.Images }) add("$tag: a guide has no pictures")
            val anchors = headings.map { it.anchor }.toSet()
            blocks.flatMap(::texts).flatMap(Inline::parse).mapNotNull { it.link }.distinct().forEach { link ->
                val fine = if (link.startsWith("#")) link.drop(1) in anchors else link.startsWith("https://") || link.substringBefore('#') in documents
                if (!fine) add("$tag: the link \"$link\" leads nowhere; use https://, a heading of this guide (#...) or ${documents.joinToString()}")
            }
        }
    }

    private fun texts(b: Block): List<String> = when (b) {
        is Block.Heading -> listOf(b.text)
        is Block.Paragraph -> listOf(b.text)
        is Block.Quote -> listOf(b.text)
        is Block.Item -> listOf(b.text)
        is Block.Table -> b.header + b.rows.flatten()
        is Block.Code, is Block.Images, Block.Rule -> emptyList()
    }
}
