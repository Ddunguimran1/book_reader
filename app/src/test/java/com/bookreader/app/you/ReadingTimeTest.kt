package com.bookreader.app.you

import com.bookreader.app.data.ReadingDay
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingTimeTest {
    private val today = LocalDate.of(2026, 3, 1)
    private fun read(book: Long, daysAgo: Long, minutes: Long) = ReadingDay(book, today.toEpochDay() - daysAgo, minutes * 60_000)

    @Test
    fun `a week holds seven days and ranks the books`() {
        val time = readingTime(listOf(read(1, 0, 10), read(2, 6, 60), read(1, 7, 500)), Period.WEEK, today)
        assertEquals(listOf(60L, 0, 0, 0, 0, 0, 10), time.bars.map { it.millis / 60_000 })
        assertEquals(listOf(2L, 1L), time.byBook.map { it.first })
        assertEquals("70 minutes over 7 days", 10L, time.perDay / 60_000)
    }

    @Test
    fun `a year is twelve months even across a short February`() {
        val time = readingTime(listOf(read(1, 1, 5), read(1, 0, 3), read(1, 364, 9), read(1, 400, 9)), Period.YEAR, LocalDate.of(2026, 3, 1))
        assertEquals(12, time.bars.size)
        assertEquals(listOf(5L, 3L), time.bars.takeLast(2).map { it.millis / 60_000 })
        assertEquals("the same month a year ago is outside", 8L, time.total / 60_000)
    }

    @Test
    fun `someone who began yesterday gets a fair average`() {
        assertEquals(20L, readingTime(listOf(read(1, 1, 30), read(1, 0, 10)), Period.MONTH, today).perDay / 60_000)
        assertEquals(0L, readingTime(emptyList(), Period.WEEK, today).perDay)
    }
}
