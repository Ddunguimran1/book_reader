package com.bookreader.app.notes

import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay

const val REVIEW_SIZE = 5
private const val LONGEST_GAP = 365

/** What is left of today's review: marked words whose waiting time is over, the longest unseen first. */
fun toReview(notes: List<Note>, today: Long): List<Note> {
    val seen = notes.count { it.reviewedOn == today }
    return notes.filter { it.quote != null && it.reviewedOn != today && today - it.reviewedOn >= it.reviewGap }
        .sortedWith(compareBy({ it.reviewedOn }, { it.createdAt })).take((REVIEW_SIZE - seen).coerceAtLeast(0))
}

/** Each look back waits longer than the last; "less often" much longer. */
fun nextGap(note: Note, lessOften: Boolean) = (note.reviewGap * if (lessOften) 6 else 2).coerceAtMost(LONGEST_GAP)

/** Days in a row up to today. Today not being read yet does not break it. */
fun streak(days: List<ReadingDay>, today: Long): Int {
    val read = days.filter { it.millis > 0 }.mapTo(HashSet()) { it.day }
    var day = if (today in read) today else today - 1
    var count = 0
    while (day-- in read) count++
    return count
}

enum class ExportFormat(val ending: String, val type: String) { MARKDOWN("md", "text/markdown"), TEXT("txt", "text/plain"), CSV("csv", "text/csv") }

class NotedBook(val title: String, val author: String?, val notes: List<Note>)

private fun Note.tagWords() = tags.split(' ').filter { it.isNotBlank() }

fun export(books: List<NotedBook>, format: ExportFormat, thoughts: Boolean): String = when (format) {
    ExportFormat.MARKDOWN -> books.joinToString("\n") { book ->
        val head = "# ${book.title}\n" + (book.author?.let { "$it\n" } ?: "")
        head + shown(book, thoughts).joinToString("") { note ->
            buildString {
                append('\n')
                note.quote?.let { append(it.trim().lines().joinToString("\n") { line -> "> $line" }).append("\n\n") }
                if (thoughts && note.text.isNotBlank()) append(note.text.trim()).append("\n\n")
                append('*').append(note.place).append('*')
                if (thoughts) note.tagWords().forEach { append(" #").append(it) }
                append('\n')
            }
        }
    }
    ExportFormat.TEXT -> books.joinToString("\n\n") { book ->
        listOfNotNull(book.title, book.author).joinToString("\n") + "\n" + shown(book, thoughts).joinToString("") { note ->
            "\n" + listOfNotNull(note.quote?.trim()?.let { "\u201C$it\u201D" }, note.text.trim().takeIf { thoughts && it.isNotEmpty() }, note.place).joinToString("\n") + "\n"
        }
    }
    ExportFormat.CSV -> (listOf(listOf("Book", "Author", "Place", "Highlight", "Note", "Tags", "Colour")) + books.flatMap { book ->
        shown(book, thoughts).map { listOf(book.title, book.author.orEmpty(), it.place, it.quote.orEmpty(), if (thoughts) it.text else "", if (thoughts) it.tags else "", it.color.name.lowercase()) }
    }).joinToString("\r\n", prefix = "\uFEFF", postfix = "\r\n") { row -> row.joinToString(",", transform = ::cell) }
}

/** Without the reader's thoughts, a note about a page has nothing to show. */
private fun shown(book: NotedBook, thoughts: Boolean) = book.notes.filter { thoughts || it.quote != null }

/** A leading = + - or @ would run as a formula in a spreadsheet, and the words come from books. */
private fun cell(text: String): String = "\"" + (if (text.firstOrNull() in listOf('=', '+', '-', '@')) "'$text" else text).replace("\"", "\"\"") + "\""

private val LIST_ITEM = Regex("""^(\s*)(?:(\d{1,3})([.)])|([-•*]))\s(.*)$""")

/**
 * After Enter in a list item, starts the next item: "1. a" gives "2. ", "- a" gives "- ".
 * Enter on an empty item ends the list instead. Returns the new text and cursor, or null when nothing changes.
 */
fun continueList(before: String, after: String, cursor: Int): Pair<String, Int>? {
    if (after.length != before.length + 1 || cursor !in 1..after.length || after[cursor - 1] != '\n') return null
    if (after.removeRange(cursor - 1, cursor) != before) return null
    val start = before.lastIndexOf('\n', cursor - 2) + 1
    val item = LIST_ITEM.find(before.substring(start, cursor - 1)) ?: return null
    val (indent, number, mark, bullet, words) = item.destructured
    if (words.isBlank()) return before.removeRange(start, cursor - 1) to start
    val next = indent + if (bullet.isNotEmpty()) "$bullet " else "${number.toInt() + 1}$mark "
    return after.substring(0, cursor) + next + after.substring(cursor) to cursor + next.length
}
