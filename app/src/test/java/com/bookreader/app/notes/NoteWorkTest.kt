package com.bookreader.app.notes

import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteWorkTest {
    private fun note(id: Long, quote: String? = "q$id", text: String = "", seen: Long = 0, gap: Int = 1, tags: String = "") =
        Note(id, 1, "p", 0.1, "Chapter $id", quote, text, tags, createdAt = id, reviewedOn = seen, reviewGap = gap)

    @Test
    fun `review takes five a day and lets each rest`() {
        val notes = (1L..8L).map { note(it) } + note(9, quote = null, text = "page note") + note(10, seen = 98, gap = 4)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), toReview(notes, 100).map { it.id })
        val two = notes.map { if (it.id < 3) it.copy(reviewedOn = 100, reviewGap = nextGap(it, false)) else it }
        assertEquals("two are done, three are left", listOf(3L, 4L, 5L), toReview(two, 100).map { it.id })
        assertFalse(toReview(two, 101).any { it.id < 3 })
        assertEquals(365, nextGap(note(1, gap = 300), true))
        assertEquals(emptyList<Note>(), toReview(emptyList(), 100))
    }

    @Test
    fun `a streak survives until the day is over`() {
        fun read(vararg days: Long) = days.map { ReadingDay(1, it, 60_000) }
        assertEquals(3, streak(read(98, 99, 100), 100))
        assertEquals(2, streak(read(98, 99), 100))
        assertEquals(0, streak(read(97, 98), 100))
        assertEquals(1, streak(read(97, 98, 100), 100))
        assertEquals("a day opened but not read does not count", 0, streak(listOf(ReadingDay(1, 100, 0)), 100))
        assertEquals("two books on one day are one day", 1, streak(read(100) + ReadingDay(2, 100, 5), 100))
    }

    @Test
    fun `export writes every format and can leave thoughts out`() {
        val book = listOf(NotedBook("Emma", "Jane Austen", listOf(note(1, "He said \"no\", twice", "Rude", tags = "men love"), note(2, null, "Only mine"), note(3, "=SUM(A1)"))))
        val markdown = export(book, ExportFormat.MARKDOWN, true)
        assertTrue(markdown, markdown.startsWith("# Emma\nJane Austen\n\n> He said \"no\", twice\n\nRude\n\n*Chapter 1* #men #love\n"))
        assertFalse(export(book, ExportFormat.MARKDOWN, false).run { contains("Rude") || contains("mine") || contains("#men") })
        val csv = export(book, ExportFormat.CSV, true).split("\r\n")
        assertEquals("\"Emma\",\"Jane Austen\",\"Chapter 1\",\"He said \"\"no\"\", twice\",\"Rude\",\"men love\",\"yellow\"", csv[1])
        assertTrue("a quote never becomes a formula", csv[3].contains("\"'=SUM(A1)\""))
        assertTrue(export(book, ExportFormat.TEXT, true).contains("\u201CHe said \"no\", twice\u201D\nRude\nChapter 1"))
    }
}

class ListTest {
    /** Types Enter where | stands and shows the result with | at the cursor. */
    private fun enter(text: String): String {
        val at = text.indexOf('|')
        val before = text.removeRange(at, at + 1)
        val after = before.substring(0, at) + "\n" + before.substring(at)
        return continueList(before, after, at + 1)?.let { (t, c) -> t.substring(0, c) + "|" + t.substring(c) } ?: "unchanged"
    }

    @org.junit.Test
    fun `lists carry on and end like in a word processor`() {
        fun same(expected: String, typed: String) = org.junit.Assert.assertEquals(expected, enter(typed))
        same("1. Fear\n2. |", "1. Fear|")
        same("Ideas:\n9) one\n10) |", "Ideas:\n9) one|")
        same("- a\n- |", "- a|")
        same("  • deep\n  • |", "  • deep|")
        same("1. Fear\n|", "1. Fear\n2. |")
        same("1. a\n2. |\n3. c", "1. a|\n3. c")
        same("unchanged", "just words|")
        same("unchanged", "1.5 million|")
        same("unchanged", "2024. A year|".replace("2024. A year", "-dash|"))
    }

    @org.junit.Test
    fun `only a single Enter is touched`() {
        org.junit.Assert.assertNull(continueList("1. a", "1. ab", 5))
        org.junit.Assert.assertNull(continueList("1. a", "1. a\n\n", 5))
        org.junit.Assert.assertNull(continueList("1. a", "x1. a\n", 6))
    }
}
