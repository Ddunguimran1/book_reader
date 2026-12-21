package com.bookreader.app.you

import com.bookreader.app.data.ReadingDay
import java.time.LocalDate

enum class Period { WEEK, MONTH, YEAR }

/** One bar: a day, or a whole month when looking at a year. */
data class Bar(val from: LocalDate, val millis: Long)

data class ReadingTime(val bars: List<Bar>, val total: Long, val perDay: Long, val byBook: List<Pair<Long, Long>>)

/** The last 7 days, 30 days or 12 months, today included. */
fun readingTime(days: List<ReadingDay>, period: Period, today: LocalDate): ReadingTime {
    val starts = when (period) {
        Period.WEEK -> (6L downTo 0).map(today::minusDays)
        Period.MONTH -> (29L downTo 0).map(today::minusDays)
        Period.YEAR -> (11L downTo 0).map { today.withDayOfMonth(1).minusMonths(it) }
    }
    val first = starts[0].toEpochDay()
    val last = today.toEpochDay()
    val within = days.filter { it.day in first..last && it.millis > 0 }
    val totals = within.groupBy { LocalDate.ofEpochDay(it.day).let { day -> if (period == Period.YEAR) day.withDayOfMonth(1) else day } }
        .mapValues { (_, read) -> read.sumOf { it.millis } }
    val total = within.sumOf { it.millis }
    // Someone who began this week should not see their average spread over days before they had the app.
    val began = maxOf(first, days.filter { it.millis > 0 }.minOfOrNull { it.day } ?: last)
    return ReadingTime(
        starts.map { Bar(it, totals[it] ?: 0) }, total, total / (last - began + 1).coerceAtLeast(1),
        within.groupBy { it.bookId }.map { (book, read) -> book to read.sumOf { it.millis } }.sortedByDescending { it.second },
    )
}
