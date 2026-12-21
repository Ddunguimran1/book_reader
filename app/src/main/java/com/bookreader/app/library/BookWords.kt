package com.bookreader.app.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookSort
import java.text.Collator
import java.text.Normalizer
import kotlin.math.roundToInt

val Book.shownPercent get() = (percent * 100).roundToInt().coerceIn(0, 100)

@Composable
fun Book.progressWords(): String = when {
    missing -> stringResource(R.string.file_missing)
    openedAt == null -> stringResource(R.string.not_started)
    shownPercent == 100 -> stringResource(R.string.finished)
    else -> stringResource(R.string.percent_read, shownPercent)
}

private val MARKS = Regex("\\p{M}+")
internal fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** Every word typed must appear in the title or author; case and accents do not matter. */
fun List<Book>.matching(query: String): List<Book> {
    val words = fold(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return filter { book -> fold("${book.title} ${book.author.orEmpty()}").let { text -> words.all { it in text } } }
}

/** What is being read now, latest first; then new books; then finished ones. */
fun List<Book>.forCarousel(): List<Book> = sortedFor(BookSort.RECENT).sortedBy {
    when {
        it.openedAt == null -> 1
        it.shownPercent < 100 -> 0
        else -> 2
    }
}

fun List<Book>.sortedFor(sort: BookSort): List<Book> {
    val alphabet = Collator.getInstance().apply { strength = Collator.SECONDARY }
    val byTitle = Comparator<Book> { a, b -> alphabet.compare(a.title, b.title) }
    return when (sort) {
        BookSort.RECENT -> sortedWith(compareByDescending<Book> { it.openedAt ?: Long.MIN_VALUE }.thenByDescending { it.addedAt })
        BookSort.TITLE -> sortedWith(byTitle)
        BookSort.AUTHOR -> sortedWith(compareBy<Book> { it.author == null }.then { a, b -> alphabet.compare(a.author.orEmpty(), b.author.orEmpty()) }.then(byTitle))
        BookSort.ADDED -> sortedByDescending { it.addedAt }
    }
}
