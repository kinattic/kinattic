package app.fittrack.shared.docs

/**
 * Just enough Markdown for the user guide (the .md files in docs) and the guides plugins bring: headings, paragraphs, lists, tables,
 * quotes, code blocks, rules and `<img>` lines. Inline text keeps its `**bold**`, `*italic*`,
 * `` `code` `` and `[links](target)`; [Inline.parse] splits it for drawing.
 */
sealed interface Block {
    data class Heading(val level: Int, val text: String, val anchor: String) : Block
    data class Paragraph(val text: String) : Block
    data class Quote(val text: String) : Block
    /** One list item; [depth] 0 is the outer list, [number] is set for numbered items. */
    data class Item(val depth: Int, val number: String?, val text: String) : Block
    data class Table(val header: List<String>, val rows: List<List<String>>) : Block
    data class Code(val text: String) : Block
    data class Images(val images: List<Image>) : Block
    data object Rule : Block
}

data class Image(val src: String, val alt: String)

object Markdown {
    private val img = Regex("""<img\s+[^>]*?src="([^"]+)"[^>]*?>""")
    private val alt = Regex("""alt="([^"]*)"""")
    private val bullet = Regex("""^(\s*)([-*]|\d+\.)\s+(.*)$""")

    fun parse(md: String): List<Block> {
        val out = mutableListOf<Block>()
        val lines = md.replace("\r\n", "\n").lines()
        var i = 0
        val para = StringBuilder()
        fun flush() { if (para.isNotBlank()) out += Block.Paragraph(para.toString().trim()); para.clear() }
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trim()
            when {
                t.isEmpty() -> flush()
                t.startsWith("```") -> {
                    flush()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) { code.appendLine(lines[i]); i++ }
                    out += Block.Code(code.toString().trimEnd())
                }
                t.startsWith("#") -> {
                    flush()
                    val level = t.takeWhile { it == '#' }.length
                    val text = t.drop(level).trim()
                    out += Block.Heading(level, text, anchor(text))
                }
                t == "---" || t == "***" -> { flush(); out += Block.Rule }
                t.startsWith("<img") || (t.startsWith("<p") && i + 1 < lines.size && lines[i + 1].trim().startsWith("<img")) -> {
                    flush()
                    val found = mutableListOf<Image>()
                    // A run of image lines, as README's <p> block, is one row of pictures.
                    while (i < lines.size && (lines[i].trim().startsWith("<img") || lines[i].trim().startsWith("<p") || lines[i].trim() == "</p>")) {
                        img.findAll(lines[i]).forEach { m -> found += Image(m.groupValues[1], alt.find(m.value)?.groupValues?.get(1).orEmpty()) }
                        i++
                    }
                    if (found.isNotEmpty()) out += Block.Images(found)
                    continue
                }
                t.startsWith(">") -> {
                    flush()
                    val q = StringBuilder()
                    while (i < lines.size && lines[i].trim().startsWith(">")) { q.append(lines[i].trim().removePrefix(">").trim()).append(' '); i++ }
                    out += Block.Quote(q.toString().trim())
                    continue
                }
                t.startsWith("|") -> {
                    flush()
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) { rows += cells(lines[i].trim()); i++ }
                    val body = rows.drop(1).filterNot { r -> r.all { c -> c.isNotEmpty() && c.all { it == '-' || it == ':' || it == ' ' } } }
                    out += Block.Table(rows.first(), body)
                    continue
                }
                bullet.matches(line) && para.isEmpty() -> {
                    val m = bullet.find(line)!!
                    val indent = m.groupValues[1].length
                    val marker = m.groupValues[2]
                    val text = StringBuilder(m.groupValues[3])
                    // Lines indented under the item belong to it, unless they start an item of their own.
                    while (i + 1 < lines.size) {
                        val next = lines[i + 1]
                        if (next.isBlank() || bullet.matches(next) || next.length - next.trimStart().length <= indent) break
                        text.append(' ').append(next.trim()); i++
                    }
                    out += Block.Item(indent / 2, marker.takeIf { it.endsWith(".") }, text.toString())
                }
                else -> para.append(t).append(' ')
            }
            i++
        }
        flush()
        return out
    }

    private fun cells(row: String): List<String> {
        val inner = row.trim().removePrefix("|").removeSuffix("|")
        // A | inside `code` stays in its cell.
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var code = false
        for (c in inner) {
            if (c == '`') code = !code
            if (c == '|' && !code) { cells += cur.toString().trim(); cur.clear() } else cur.append(c)
        }
        cells += cur.toString().trim()
        return cells
    }

    /** GitHub's heading anchors: lower case, punctuation dropped, spaces to dashes. */
    fun anchor(heading: String): String =
        Inline.plain(heading).lowercase().filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.replace(' ', '-')
}

/** A stretch of inline text with its style; [link] is set for links. */
data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val link: String? = null)

object Inline {
    private val token = Regex("""\[([^\]]+)]\(([^)]+)\)|`([^`]+)`|\*\*(.+?)\*\*|(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])""")

    fun parse(text: String, bold: Boolean = false, italic: Boolean = false, link: String? = null): List<Span> {
        val out = mutableListOf<Span>()
        var at = 0
        for (m in token.findAll(text)) {
            if (m.range.first > at) out += Span(text.substring(at, m.range.first), bold, italic, link = link)
            val g = m.groups
            when {
                g[1] != null -> out += parse(g[1]!!.value, bold, italic, g[2]!!.value)
                g[3] != null -> out += Span(g[3]!!.value, bold, italic, code = true, link = link)
                g[4] != null -> out += parse(g[4]!!.value, true, italic, link)
                g[5] != null -> out += parse(g[5]!!.value, bold, true, link)
            }
            at = m.range.last + 1
        }
        if (at < text.length) out += Span(text.substring(at), bold, italic, link = link)
        return out
    }

    fun plain(text: String): String = parse(text).joinToString("") { it.text }
}
