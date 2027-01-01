package app.fittrack.app.docs

import app.fittrack.shared.docs.Block
import app.fittrack.shared.docs.Image
import app.fittrack.shared.docs.Inline
import app.fittrack.shared.docs.Markdown
import app.fittrack.shared.docs.Span
import app.fittrack.content.ContentPack
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PluginGuide
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private val docs = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }.resolve("docs")

    @Test fun parsesTheShapesTheGuideUses() {
        val b = Markdown.parse(
            """
            # Title

            ## 4. Cycling (indoor and outdoor)

            Some **bold** and a [link](#x)
            continued.

            - One
              more
              - Inner
            1. First

            | A | B |
            | --- | --- |
            | `a|b` | c |

            <img src="images/a.png" width="250" alt="A"> <img src="images/b.png" alt="B">

            > Note
            """.trimIndent(),
        )
        assertEquals(Block.Heading(2, "4. Cycling (indoor and outdoor)", "4-cycling-indoor-and-outdoor"), b[1])
        assertEquals(Block.Paragraph("Some **bold** and a [link](#x) continued."), b[2])
        assertEquals(Block.Item(0, null, "One more"), b[3])
        assertEquals(Block.Item(1, null, "Inner"), b[4])
        assertEquals(Block.Item(0, "1.", "First"), b[5])
        assertEquals(Block.Table(listOf("A", "B"), listOf(listOf("`a|b`", "c"))), b[6])
        assertEquals(Block.Images(listOf(Image("images/a.png", "A"), Image("images/b.png", "B"))), b[7])
        assertEquals(Block.Quote("Note"), b[8])
        assertEquals(
            listOf(Span("Some "), Span("bold", bold = true), Span(" and a "), Span("link", link = "#x")),
            Inline.parse("Some **bold** and a [link](#x)"),
        )
    }

    /** Every link and picture in the docs shown in the app leads somewhere. */
    @Test fun guideLinksAndPicturesResolve() {
        val shown = listOf("user-guide.md", "quick-start.md", "calories.md", "content-packs.md", "plugin-api.md", "licenses.md", "license-texts.md")
        val anchors = shown.associateWith { name -> Markdown.parse(docs.resolve(name).readText()).filterIsInstance<Block.Heading>().map { it.anchor }.toSet() }
        val broken = mutableListOf<String>()
        for (name in shown) {
            val blocks = Markdown.parse(docs.resolve(name).readText())
            blocks.filterIsInstance<Block.Images>().flatMap { it.images }.forEach { if (!docs.resolve(it.src).exists()) broken += "$name: picture ${it.src}" }
            val texts = blocks.flatMap { b ->
                when (b) {
                    is Block.Paragraph -> listOf(b.text); is Block.Item -> listOf(b.text); is Block.Quote -> listOf(b.text)
                    is Block.Heading -> listOf(b.text); is Block.Table -> b.header + b.rows.flatten(); else -> emptyList()
                }
            }
            for (link in texts.flatMap { t -> Inline.parse(t).mapNotNull { it.link } }) {
                if (link.startsWith("http")) continue
                val file = link.substringBefore('#').ifEmpty { name }
                val anchor = link.substringAfter('#', "")
                if (file in shown) { if (anchor.isNotEmpty() && anchor !in anchors.getValue(file)) broken += "$name: $link" }
                else if (!docs.resolve(java.net.URLDecoder.decode(file, "UTF-8")).exists()) broken += "$name: $link"
            }
        }
        assertTrue(broken.joinToString("\n"), broken.isEmpty())
    }

    /** The guides plugins bring join the last chapter and the contents, and link to places the app's documents have. */
    @Test fun pluginGuidesJoinTheUserGuide() {
        val packs = docs.resolveSibling("plugins/examples").listFiles { f -> f.extension == "fittrack" }!!.map { ContentPack.parse(it.readText()) }
        for ((tag, folder) in mapOf("en" to docs, "es-419" to docs.resolve("es-419"), "de" to docs.resolve("de"))) {
            val parts = packs.mapNotNull { p ->
                (InstalledPlugins.sports.read(p).firstOrNull()?.spec?.guide ?: InstalledPlugins.devices.read(p).firstOrNull()?.spec?.guide)?.let {
                    assertTrue("${p.id} in $tag", tag in it)
                    PluginGuide.blocks(p.id, p.name, it, tag)
                }
            }
            assertEquals(setOf("plugin-soccer", "plugin-zwift-click-v2", "plugin-garmin-watch", "plugin-amazfit-watch", "plugin-xiaomi-watch", "plugin-huawei-band",
                "plugin-example-tennis", "plugin-example-thermometer", "plugin-example-scale", "plugin-example-paired-sensor"), parts.map { (it.first() as Block.Heading).anchor }.toSet())
            val plain = DocPage.parse("user-guide.md", folder.resolve("user-guide.md").readText())
            assertTrue("no plugin's own text in the app's guide", plain.blocks.filterIsInstance<Block.Heading>().none { "Zwift" in it.text })
            assertTrue((plain.blocks.last { it is Block.Heading && it.level == 2 } as Block.Heading).text.startsWith("20. "))
            val whole = plain.withPluginGuides(parts)
            assertEquals(plain.blocks.size + parts.size + parts.sumOf { it.size }, whole.blocks.size)
            val at = whole.blocks.indexOfFirst { it is Block.Item && it.text == "[Zwift Click v2](#plugin-zwift-click-v2)" }
            assertTrue("in the contents", at in 1 until whole.blocks.indexOfFirst { it is Block.Heading })
            assertTrue(DocSearch.find(listOf(whole), "FTP 10 W").any { it.index >= plain.blocks.size })
            val anchors = (PluginGuide.documents - "user-guide.md").associateWith { n -> Markdown.parse(folder.resolve(n).readText()).filterIsInstance<Block.Heading>().map { it.anchor } } +
                ("user-guide.md" to whole.blocks.filterIsInstance<Block.Heading>().map { it.anchor })
            parts.flatten().flatMap { b -> if (b is Block.Table) b.rows.flatten() else listOf((b as? Block.Paragraph)?.text ?: (b as? Block.Item)?.text.orEmpty()) }
                .flatMap(Inline::parse).mapNotNull { it.link }.filter { !it.startsWith("https") }.forEach { link ->
                    assertTrue("$tag: $link", link.substringAfter('#') in anchors.getValue(link.substringBefore('#').ifEmpty { "user-guide.md" }))
                }
        }
        assertEquals(1, DocPage.parse("x", "## A").withPluginGuides(emptyList()).blocks.size)
    }

    /**
     * The translated guides in docs/<tag>/ (carried by the language packs): every link and
     * picture leads somewhere, relative to their own folder. A picture may fall back to the
     * English one in docs/images, as in the app.
     */
    @Test fun translatedGuidesLinksAndPicturesResolve() {
        val root = docs.canonicalFile
        val folders = root.listFiles { f -> f.isDirectory && f.resolve("user-guide.md").exists() }.orEmpty()
        assertTrue("no translated guides found", folders.size >= 2)
        fun anchorsOf(f: java.io.File) = Markdown.parse(f.readText()).filterIsInstance<Block.Heading>().map { it.anchor }.toSet()
        val broken = mutableListOf<String>()
        for (folder in folders) for (name in listOf("user-guide.md", "quick-start.md", "calories.md", "content-packs.md", "plugin-api.md")) {
            val doc = folder.resolve(name)
            if (!doc.exists()) { broken += "${folder.name}: $name missing"; continue }
            val blocks = Markdown.parse(doc.readText())
            blocks.filterIsInstance<Block.Images>().flatMap { it.images }.forEach {
                if (!folder.resolve(it.src).exists() && !root.resolve(it.src.removePrefix("../")).exists()) broken += "${folder.name}/$name: picture ${it.src}"
            }
            val texts = blocks.flatMap { b ->
                when (b) {
                    is Block.Paragraph -> listOf(b.text); is Block.Item -> listOf(b.text); is Block.Quote -> listOf(b.text)
                    is Block.Heading -> listOf(b.text); is Block.Table -> b.header + b.rows.flatten(); else -> emptyList()
                }
            }
            for (link in texts.flatMap { t -> Inline.parse(t).mapNotNull { it.link } }) {
                if (link.startsWith("http")) continue
                val path = java.net.URLDecoder.decode(link.substringBefore('#'), "UTF-8")
                val target = if (path.isEmpty()) doc else folder.resolve(path).canonicalFile
                val anchor = link.substringAfter('#', "")
                when {
                    !target.exists() -> broken += "${folder.name}/$name: $link"
                    anchor.isNotEmpty() && target.name.endsWith(".md") && anchor !in anchorsOf(target) -> broken += "${folder.name}/$name: $link"
                }
            }
        }
        assertTrue(broken.joinToString("\n"), broken.isEmpty())
    }
}
