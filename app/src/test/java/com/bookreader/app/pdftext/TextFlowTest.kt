package com.bookreader.app.pdftext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFlowTest {
    private var y = 0f
    private fun line(text: String, x: Float = 50f, right: Float = 350f, size: Float = 10f, down: Float = 14f): Line { y += down; return Line(text, x, y, right, size) }
    private fun page(vararg lines: Line) = PageText(lines.toList()).also { y = 0f }
    private fun plain(sections: List<Section>) = sections.joinToString("|") { it.html.replace(Regex("<a id=\"p\\d+\"></a>"), "").replace("\n", "") }

    @Test
    fun `lines become paragraphs again`() {
        val text = plain(flow(listOf(page(
            line("The law of the case was un-"), line("derstood by all who heard"), line("it that day.", right = 120f),
            line("A new paragraph starts here with", x = 65f), line("an indent and goes on."),
        )), emptyList()))
        assertEquals("<p>The law of the case was understood by all who heard it that day.</p><p>A new paragraph starts here with an indent and goes on.</p>", text)
    }

    @Test
    fun `a sentence runs on over the page and headers and numbers go`() {
        val pages = (1..4).map { page(line("THE BOOK OF LAWS"), line("sentence ${"abcd"[it - 1]} goes on and"), line("through the middle ${"efgh"[it - 1]} of the page"), line("and never stops ${"ijkl"[it - 1]} at the foot"), line("${it + 10}", x = 200f, right = 210f)) }
        val text = plain(flow(pages, emptyList()))
        assertFalse(text, text.contains("BOOK OF LAWS") || text.contains("11"))
        assertEquals("one paragraph through all four pages", 1, Regex("<p>").findAll(text).count())
        assertTrue(text.contains("and never stops i at the foot sentence b goes on"))
    }

    @Test
    fun `large lines are chapters when the file lists none`() {
        val filler = arrayOf("Plain words fill the page here and", "they go on for a good while so that", "nobody doubts the usual size.")
        fun chapter(name: String) = page(line(name, size = 20f), line("The Beginning of It", size = 16f, down = 30f), line(filler[0], down = 40f), line(filler[1]), line(filler[2]))
        val sections = flow(listOf(chapter("LAW 1"), chapter("LAW 2")), emptyList())
        assertEquals(listOf("LAW 1: The Beginning of It", "LAW 2: The Beginning of It"), sections.map { it.title })
        assertTrue(sections[0].html.startsWith("<h2><a id=\"p0\"></a>LAW 1</h2>"))
    }

    @Test
    fun `the file's own chapters win and every page can be found again`() {
        val pages = (0..5).map { page(line("Words on page number $it that end here."), line("And a second line, just to be sure.")) }
        val sections = flow(pages, listOf("One" to 0, "Two" to 3))
        assertEquals(listOf("One", "Two"), sections.map { it.title })
        assertEquals((0..5).toList(), Regex("id=\"p(\\d+)\"").findAll(sections.joinToString("") { it.html }).map { it.groupValues[1].toInt() }.toList())
    }

    @Test
    fun `drop capitals lists pictures and odd letters`() {
        val text = plain(flow(listOf(
            page(line("O", size = 30f), line("nce upon a time there was a <king> & a"), line("queen who had these things in the house:"), line("• a crown that was made of solid gold"), line("• a sword\u0002 that nobody could ever lift")),
            PageText(emptyList(), picture = true),
        ), emptyList()))
        assertTrue(text, text.startsWith("<p>Once upon a time there was a &lt;king&gt; &amp; a queen"))
        assertEquals(2, Regex("<p>•").findAll(text).count())
        assertTrue(text.contains("<img src=\"1.jpg\""))
        assertFalse(text.contains('\u0002'))
    }

    @Test
    fun `nothing at all is not a crash`() {
        assertEquals(0, flow(emptyList(), emptyList()).size)
        assertEquals(1, flow(listOf(PageText(emptyList())), emptyList()).size)
    }

    @Test
    fun `a quotation in the margin follows the paragraph it stood beside`() {
        val body = (1..6).map { Line("words that fill the line of the page $it", 150f, 100f + it * 14, 400f, 10f) } + Line("until it ends.", 150f, 198f, 220f, 10f)
        val margin = listOf(Line("A wise re-", 60f, 128f, 130f, 8f), Line("mark.", 60f, 138f, 100f, 8f))
        val text = plain(flow(listOf(PageText(body.take(2) + margin + body.drop(2))), emptyList()))
        assertTrue(text, text.endsWith("page 6 until it ends.</p><blockquote><p>A wise remark.</p></blockquote>"))
    }
}
