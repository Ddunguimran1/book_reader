package com.bookreader.app.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.notes.WritingField
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.Type

/** One row of covers for each genre. Its name opens the genre with a carousel of its own. */
@Composable
fun Shelves(books: List<Book>, onOpen: (Book) -> Unit, onDetails: (Book) -> Unit, onShelf: (String) -> Unit, onSort: () -> Unit) {
    val shelves = remember(books) { books.shelves() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(shelves, key = { it.first ?: "" }) { (shelf, here) ->
            Column(Modifier.padding(bottom = 14.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { if (shelf == null) onSort() else onShelf(shelf) }.heightIn(min = 48.dp).padding(horizontal = 20.dp),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) {
                    Text(shelfName(shelf), Modifier.weight(1f).semantics { heading() }, style = Type.heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (shelf == null) stringResource(R.string.sort_them) else pluralStringResource(R.plurals.n_books, here.size, here.size), style = Type.small, color = if (shelf == null) Palette.accent else Palette.quiet)
                    Glyph(Glyph.FORWARD, null, size = 16.dp, tint = Palette.quiet)
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(here, key = { it.id }) { book ->
                        val words = book.progressWords()
                        Column(
                            Modifier.width(96.dp).combinedClickable(role = Role.Button, onLongClickLabel = stringResource(R.string.details_of, book.title), onLongClick = { onDetails(book) }) { onOpen(book) }
                                .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(book.title, book.author, words).joinToString() },
                        ) {
                            Cover(book, Modifier.fillMaxWidth())
                            Text(words, Modifier.padding(top = 5.dp), style = Type.tiny, color = Palette.quiet, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Every genre as something to tap, the reader's own ones too. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreChips(chosen: String?, own: List<String>, modifier: Modifier = Modifier, onChoose: (String) -> Unit) = Column(modifier) {
    var typing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        (Genre.entries.map { it.name } + own).forEach { shelf ->
            val on = shelf == chosen
            Box(
                Modifier.clip(RoundedCornerShape(24.dp)).background(if (on) Palette.accent else Palette.control)
                    .selectable(on, role = Role.RadioButton) { onChoose(shelf) }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
                Alignment.Center,
            ) { Text(shelfName(shelf), style = Type.small, color = if (on) Palette.onAccent else Palette.ink) }
        }
        if (!typing) Box(
            Modifier.clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button) { typing = true }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
            Alignment.Center,
        ) { Text(stringResource(R.string.own_genre), style = Type.small, color = Palette.accent) }
    }
    if (typing) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        WritingField(stringResource(R.string.genre_name), name, Modifier.weight(1f)) { name = it.take(40) }
        QuietButton(stringResource(R.string.add)) { name.trim().takeIf { it.isNotEmpty() }?.let { typing = false; name = ""; onChoose(it) } }
    }
}

/** Books without a genre, one at a time: a tap places it and brings the next. */
@Composable
fun SortScreen(books: List<Book>, onChoose: (Book, String) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    var skipped by rememberSaveable { mutableStateOf(listOf<Long>()) }
    BackHeader(stringResource(R.string.sort_books), onBack)
    val left = books.filter { it.shelf == null && it.id !in skipped }
    val book = left.firstOrNull()
    if (book == null) {
        Column(Modifier.fillMaxSize().padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(stringResource(R.string.all_sorted), Modifier.padding(bottom = 20.dp), style = Type.title, textAlign = TextAlign.Center)
            PrimaryButton(stringResource(R.string.done), Modifier.fillMaxWidth(), onBack)
        }
    } else Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(pluralStringResource(R.plurals.left_to_sort, left.size, left.size), style = Type.small, color = Palette.quiet)
        Cover(book, Modifier.padding(vertical = 14.dp).width(130.dp), 8.dp)
        Text(book.title, style = Type.heading, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (book.author != null) Text(book.author, Modifier.padding(top = 4.dp), style = Type.small, color = Palette.quiet)
        GenreChips(null, books.ownGenres(), Modifier.padding(vertical = 18.dp)) { onChoose(book, it) }
        QuietButton(stringResource(R.string.skip), Modifier.fillMaxWidth().padding(bottom = 24.dp)) { skipped = skipped + book.id }
    }
}

fun List<Book>.ownGenres(): List<String> = mapNotNull { it.genre }.distinct().filter { name -> Genre.entries.none { it.name == name } }.sorted()

@Composable
fun GenreDialog(book: Book, own: List<String>, onChoose: (String) -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(stringResource(R.string.genre)) },
    text = { GenreChips(book.shelf, own, Modifier.verticalScroll(rememberScrollState())) { onChoose(it); onClose() } },
    confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
)

@Composable
fun NameDialog(book: Book, onSave: (String, String?) -> Unit, onClose: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.author.orEmpty()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.name_author)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WritingField(stringResource(R.string.sort_title), title) { title = it }
                WritingField(stringResource(R.string.sort_author), author) { author = it }
            }
        },
        // An empty title would leave nothing to find the book by, so the old one stays.
        confirmButton = { TextButton({ onSave(title.trim().ifEmpty { book.title }, author.trim().ifEmpty { null }); onClose() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
