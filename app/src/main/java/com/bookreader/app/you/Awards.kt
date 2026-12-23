package com.bookreader.app.you

import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay
import com.bookreader.app.library.shelf

/** What an award counts. [words] is a plural: "First book", "5 books". */
enum class Measure(val words: Int) {
    BOOKS(R.plurals.award_books), STREAK(R.plurals.award_streak), HOURS(R.plurals.award_hours), NOTES(R.plurals.award_notes), GENRES(R.plurals.award_genres),
}

data class Award(val measure: Measure, val goal: Int)

val AWARDS = listOf(
    Measure.BOOKS to listOf(1, 5, 10, 25, 50, 100),
    Measure.STREAK to listOf(3, 7, 30, 100),
    Measure.HOURS to listOf(1, 10, 50, 100, 500),
    Measure.NOTES to listOf(1, 25, 100),
    Measure.GENRES to listOf(3, 6),
).flatMap { (measure, goals) -> goals.map { Award(measure, it) } }

class Progress(val award: Award, val now: Int) {
    val earned get() = now >= award.goal
}

/** The most days read one after another, ever. */
fun bestStreak(days: List<ReadingDay>): Int {
    val read = days.filter { it.millis > 0 }.map { it.day }.distinct().sorted()
    var best = 0
    var run = 0
    read.forEachIndexed { i, day -> run = if (i > 0 && read[i - 1] == day - 1) run + 1 else 1; best = maxOf(best, run) }
    return best
}

fun awards(books: List<Book>, days: List<ReadingDay>, notes: List<Note>): List<Progress> {
    val finished = books.filter { it.finishedAt != null }
    val counts = mapOf(
        Measure.BOOKS to finished.size,
        Measure.STREAK to bestStreak(days),
        Measure.HOURS to (days.sumOf { it.millis } / 3_600_000).toInt(),
        Measure.NOTES to notes.size,
        Measure.GENRES to finished.mapNotNull { it.shelf }.distinct().size,
    )
    return AWARDS.map { Progress(it, counts.getValue(it.measure)) }
}

/** The award a book earns by being the [count]th finished, if that is a goal. */
fun awardFor(count: Int): Award? = AWARDS.firstOrNull { it.measure == Measure.BOOKS && it.goal == count }
