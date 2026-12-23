package com.bookreader.app.you

import com.bookreader.app.data.Book
import com.bookreader.app.data.BookFormat
import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay
import org.junit.Assert.assertEquals
import org.junit.Test

class AwardsTest {
    private fun book(id: Long, title: String, finished: Boolean) =
        Book(id, title, null, BookFormat.EPUB, "u$id", true, "f$id", 1, 1, null, 1, finishedAt = if (finished) 5 else null)

    @Test
    fun `the longest run of days counts, not only the current one`() {
        fun days(vararg d: Long) = d.map { ReadingDay(1, it, 60_000) }
        assertEquals(0, bestStreak(emptyList()))
        assertEquals(3, bestStreak(days(1, 2, 3, 7, 8)))
        assertEquals("two books on one day is still one day", 2, bestStreak(days(4, 4, 5) + ReadingDay(1, 9, 0)))
    }

    @Test
    fun `awards follow what was read`() {
        val books = listOf(book(1, "Dracula", true), book(2, "Rich Dad Poor Dad", true), book(3, "Sapiens", true), book(4, "Emma", false))
        val days = (1L..7L).map { ReadingDay(1, it, 30 * 60_000) }
        val got = awards(books, days, List(2) { Note(it.toLong(), 1, "p", 0.1, "c", "q", createdAt = 1) }).filter { it.earned }.map { it.award }
        assertEquals(
            listOf(Award(Measure.BOOKS, 1), Award(Measure.STREAK, 3), Award(Measure.STREAK, 7), Award(Measure.HOURS, 1), Award(Measure.NOTES, 1), Award(Measure.GENRES, 3)),
            got,
        )
        assertEquals(Award(Measure.BOOKS, 5), awardFor(5))
        assertEquals(null, awardFor(6))
    }
}
