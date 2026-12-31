package app.fittrack.app.docs

import app.fittrack.shared.docs.Block
import app.fittrack.shared.docs.Inline
import app.fittrack.shared.docs.Markdown
import java.text.Normalizer

/** One document ready to read or search: its title, and its [blocks] without the title. */
class DocPage(val name: String, val title: String?, val blocks: List<Block>) {
    companion object {
        fun parse(name: String, md: String): DocPage {
            val (titles, body) = Markdown.parse(md).partition { it is Block.Heading && it.level == 1 }
            return DocPage(name, (titles.firstOrNull() as? Block.Heading)?.text, body)
        }
    }
}

/** A place where the searched words were found: block number [index] of [page], under the heading [section]. */
data class DocHit(val page: DocPage, val index: Int, val section: String?, val text: String, val isHeading: Boolean)

/** Finds words in the documents. Upper case and accents don't matter, and every word has to be there. */
object DocSearch {
    /** Shorter searches would match nearly every line. */
    private const val MIN_LETTERS = 2

    fun words(query: String): List<String> =
        if (query.trim().length < MIN_LETTERS) emptyList() else fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct()

    /** Headings first, then the text, each in the order of [pages]. A word may also stand in the section's heading. */
    fun find(pages: List<DocPage>, query: String): List<DocHit> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        return pages.flatMap { page -> hits(page, words) }.sortedByDescending { it.isHeading }
    }

    private fun hits(page: DocPage, words: List<String>): List<DocHit> {
        var section: String? = null
        return page.blocks.flatMapIndexed { i, block ->
            if (block is Block.Heading) section = Inline.plain(block.text)
            val heading = section?.let(::fold).orEmpty()
            texts(block).filter { text ->
                val folded = fold(text)
                words.any { it in folded } && words.all { it in folded || it in heading }
            }.map { DocHit(page, i, section, it, block is Block.Heading) }
        }
    }

    /** What a reader sees of a block; a table gives one text per row. */
    private fun texts(block: Block): List<String> = when (block) {
        is Block.Heading -> listOf(Inline.plain(block.text))
        is Block.Paragraph -> listOf(Inline.plain(block.text))
        is Block.Quote -> listOf(Inline.plain(block.text))
        // A line of the table of contents only repeats the heading it links to.
        is Block.Item -> if (Inline.parse(block.text).all { it.link?.startsWith("#") == true }) emptyList() else listOf(Inline.plain(block.text))
        is Block.Table -> block.rows.map { row -> row.filter { it.isNotEmpty() }.joinToString(" · ") { Inline.plain(it) } }
        is Block.Code -> listOf(block.text)
        is Block.Images, Block.Rule -> emptyList()
    }

    /** Where [words] stand in [text], for marking them. */
    fun matches(text: String, words: List<String>): List<IntRange> {
        if (words.isEmpty()) return emptyList()
        val folded = fold(text)
        return words.flatMap { w -> generateSequence(folded.indexOf(w).takeIf { it >= 0 }) { at -> folded.indexOf(w, at + w.length).takeIf { it >= 0 } }.map { it until it + w.length } }
    }

    /** The part of a long [text] around the first match, about [length] letters, cut between words. */
    fun snippet(text: String, words: List<String>, length: Int = 160): String {
        if (text.length <= length) return text
        val first = matches(text, words).minOfOrNull { it.first } ?: 0
        val from = (first - length / 3).coerceIn(0, text.length - length).let { if (it == 0) 0 else (text.indexOf(' ', it) + 1).coerceIn(0, first) }
        val to = (from + length).coerceAtMost(text.length).let { if (it == text.length) it else text.lastIndexOf(' ', it).takeIf { e -> e > first } ?: it }
        return (if (from > 0) "…" else "") + text.substring(from, to).trim() + (if (to < text.length) "…" else "")
    }

    /** Lower case without accents, letter by letter, so places in the result are places in [text]. */
    internal fun fold(text: String): String = buildString(text.length) {
        for (c in text) append(if (c.code < 128) c.lowercaseChar() else Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first().lowercaseChar())
    }
}
