package app.fittrack.app.docs

import app.fittrack.shared.docs.Block
import app.fittrack.shared.docs.Inline
import app.fittrack.shared.docs.Markdown
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocSearchTest {
    private val page = DocPage.parse(
        "guide.md",
        """
        # Guide

        1. [Calorías](#calorías)

        ## Calorías

        El gasto de **energía** por día.

        | Ajuste | Qué hace |
        | --- | --- |
        | Peso | Tu báscula |
        | FTP | Tu potencia |

        ## Copia

        Guarda las calorías en un archivo.
        """.trimIndent(),
    )

    private fun find(q: String) = DocSearch.find(listOf(page), q)

    @Test fun ignoresAccentsAndCapitalsAndListsHeadingsFirst() {
        val hits = find("CALORIAS")
        assertEquals(listOf("Calorías", "Guarda las calorías en un archivo."), hits.map { it.text })
        assertTrue(hits[0].isHeading)
        assertEquals("Copia", hits[1].section)
        assertEquals("Guide", hits[1].page.title)
        assertTrue(page.blocks[hits[1].index] is Block.Paragraph)
    }

    @Test fun everyWordHasToBeThereOrInTheHeading() {
        assertEquals(listOf("El gasto de energía por día."), find("calorias energia").map { it.text })
        assertEquals(emptyList<DocHit>(), find("energia archivo"))
        assertEquals(emptyList<DocHit>(), find("e"))
        assertEquals(emptyList<DocHit>(), find("  "))
    }

    @Test fun aTableGivesTheRowThatMatches() = assertEquals(listOf("Peso · Tu báscula"), find("bascula").map { it.text })

    @Test fun snippetKeepsTheMatchAndMarksIt() {
        val text = "word ".repeat(100) + "Báscula " + "tail ".repeat(100)
        val s = DocSearch.snippet(text, DocSearch.words("bascula"))
        assertTrue(s, s.startsWith("…") && s.endsWith("…") && s.length < 170)
        assertEquals("Báscula", s.substring(DocSearch.matches(s, listOf("bascula")).single()))
    }

    /** Whoever opens a guide sees the quick start before any other link, in every language. */
    @Test fun quickStartIsTheFirstLinkOfTheGuide() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { it.resolve("docs/user-guide.md").exists() }.resolve("docs")
        for (folder in listOf(root, root.resolve("es-419"), root.resolve("de"))) {
            val texts = Markdown.parse(folder.resolve("user-guide.md").readText()).mapNotNull { (it as? Block.Paragraph)?.text ?: (it as? Block.Item)?.text }
            val links = texts.flatMap(Inline::parse).mapNotNull { it.link }
            assertEquals(folder.path, "quick-start.md", links.first())
            // The table of contents opens with it too.
            assertEquals(folder.path, "quick-start.md", links[links.indexOfFirst { it.startsWith("#1-") } - 1])
        }
    }
}
