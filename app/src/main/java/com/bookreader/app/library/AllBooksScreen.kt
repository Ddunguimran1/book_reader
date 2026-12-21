package com.bookreader.app.library

import com.bookreader.app.ui.SegmentedChoice
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookSort
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.SearchField
import com.bookreader.app.ui.Type

private val SORTS = listOf(
    BookSort.RECENT to R.string.sort_recent, BookSort.TITLE to R.string.sort_title, BookSort.AUTHOR to R.string.sort_author, BookSort.ADDED to R.string.sort_added,
)

@Composable
fun AllBooksScreen(
    books: List<Book>, sort: BookSort, onSort: (BookSort) -> Unit, onRead: (Book) -> Unit, onDetails: (Book) -> Unit, onSearch: () -> Unit, onAdd: () -> Unit,
    title: String = stringResource(R.string.all_books),
    /** Null where there is only one way to look at them. */
    byGenre: Boolean? = null, onByGenre: (Boolean) -> Unit = {}, shelves: @Composable () -> Unit = {},
) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.padding(start = 20.dp, end = 10.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.title)
        GlyphButton(Glyph.SEARCH, stringResource(R.string.search_library), onClick = onSearch)
        GlyphButton(Glyph.PLUS, stringResource(R.string.add_books), onClick = onAdd)
    }
    if (byGenre != null) SegmentedChoice(listOf(false to stringResource(R.string.grid), true to stringResource(R.string.genres)), byGenre, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp), onByGenre)
    if (byGenre == true) {
        Box(Modifier.padding(top = 10.dp)) { shelves() }
        return@Column
    }
    Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
        var open by remember { mutableStateOf(false) }
        val name = stringResource(SORTS.first { it.first == sort }.second)
        val spoken = stringResource(R.string.sort_by, name)
        Row(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Palette.control).clickable(role = Role.DropdownList) { open = true }
                .semantics { contentDescription = spoken }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(name, style = Type.small)
            Glyph(Glyph.SORT, null, size = 16.dp)
        }
        DropdownMenu(open, { open = false }) {
            SORTS.forEach { (value, label) ->
                DropdownMenuItem({ Text(stringResource(label)) }, { open = false; onSort(value) }, trailingIcon = { if (value == sort) Glyph(Glyph.CHECK, null, size = 18.dp) })
            }
        }
    }
    val sorted = remember(books, sort) { books.sortedFor(sort) }
    LazyVerticalGrid(
        GridCells.Adaptive(96.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(sorted, key = { it.id }) { book ->
            val words = book.progressWords()
            val details = stringResource(R.string.details_of, book.title)
            Column {
                Box(
                    Modifier.combinedClickable(role = Role.Button, onLongClickLabel = details, onLongClick = { onDetails(book) }) { if (book.missing) onDetails(book) else onRead(book) }
                        .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(book.title, book.author, words).joinToString() },
                ) { Cover(book, Modifier.fillMaxWidth()) }
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    // May run into the button's empty edge rather than wrap.
                    Text(words, Modifier.weight(1f).clearAndSetSemantics {}, style = Type.tiny, color = Palette.quiet, softWrap = false, overflow = TextOverflow.Visible)
                    if (!book.missing) GlyphButton(Glyph.MORE, details, tint = Palette.quiet) { onDetails(book) }
                }
            }
        }
    }
}

@Composable
fun LibrarySearchScreen(books: List<Book>, onBook: (Book) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.padding(start = 6.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton(Glyph.BACK, stringResource(R.string.back), onClick = onBack)
        SearchField(stringResource(R.string.search_library), query, Modifier.weight(1f).focusRequester(focus)) { query = it }
    }
    val found = remember(books, query) { books.matching(query) }
    if (found.isEmpty()) {
        Text(stringResource(if (query.isBlank()) R.string.type_to_search else R.string.no_match), Modifier.padding(20.dp), color = Palette.quiet)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp)) {
        items(found, key = { it.id }) { book -> BookRow(book) { onBook(book) } }
    }
}

@Composable
private fun BookRow(book: Book, onClick: () -> Unit) = Column {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Cover(book, Modifier.width(54.dp), 4.dp)
        Column(Modifier.weight(1f)) {
            Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(book.author, book.progressWords()).joinToString(" · "), style = Type.small, color = Palette.quiet)
        }
    }
    HorizontalDivider(color = Palette.line)
}
