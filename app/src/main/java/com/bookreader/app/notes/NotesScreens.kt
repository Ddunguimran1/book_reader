package com.bookreader.app.notes

import com.bookreader.app.ui.SegmentedChoice
import com.bookreader.app.library.shelfName
import com.bookreader.app.library.shelf
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.data.Note
import com.bookreader.app.data.NoteColor
import com.bookreader.app.library.Cover
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Heading
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.ToggleRow
import com.bookreader.app.ui.Type

/** [books] holds removed books too, because their notes stay. */
@Composable
fun NotesScreen(notes: List<Note>, books: List<Book>, today: Long, onReview: () -> Unit, onBook: (Long) -> Unit, onExport: () -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.notes), Modifier.weight(1f).semantics { heading() }, style = Type.title)
        if (notes.isNotEmpty()) GlyphButton(Glyph.SHARE, stringResource(R.string.export_notes), onClick = onExport)
    }
    if (notes.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(stringResource(R.string.no_notes_yet), style = Type.heading)
            Text(stringResource(R.string.no_notes_yet_detail), color = Palette.quiet)
        }
        return@Column
    }
    val review = toReview(notes, today)
    val byBook = notes.groupBy { it.bookId }.entries.sortedByDescending { (_, own) -> own.maxOf { it.createdAt } }
    var byGenre by rememberSaveable { mutableStateOf(false) }
    // The same shelves as the library, those with the most notes first and books nobody has placed last.
    val shelves = if (!byGenre) listOf(null to byBook) else byBook.groupBy { (id) -> books.firstOrNull { it.id == id }?.shelf }.toList()
        .sortedWith(compareBy<Pair<String?, List<Map.Entry<Long, List<Note>>>>> { it.first == null }.thenByDescending { (_, here) -> here.sumOf { it.value.size } })
    LazyColumn(Modifier.padding(horizontal = 20.dp)) {
        if (review.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(20.dp)).background(Palette.raised).padding(18.dp), Arrangement.spacedBy(10.dp)) {
                Heading(stringResource(R.string.todays_review))
                Text(pluralStringResource(R.plurals.look_back, review.size, review.size), style = Type.small, color = Palette.quiet)
                Text(review[0].quote.orEmpty(), style = Type.quote, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(books.firstOrNull { it.id == review[0].bookId }?.title.orEmpty(), style = Type.small, color = Palette.quiet)
                PrimaryButton(stringResource(R.string.start), Modifier.fillMaxWidth(), onReview)
            }
        }
        item {
            Row(Modifier.padding(top = 16.dp, bottom = 6.dp)) {
                Heading(stringResource(R.string.by_book_or_genre), Modifier.weight(1f))
                Text(stringResource(R.string.in_all, notes.size), style = Type.small, color = Palette.quiet)
            }
            SegmentedChoice(listOf(false to stringResource(R.string.books), true to stringResource(R.string.genres)), byGenre, Modifier.padding(bottom = 4.dp)) { byGenre = it }
        }
        shelves.forEach { (shelf, here) ->
        if (byGenre) item(key = "shelf ${shelf.orEmpty()}") { Text(shelfName(shelf), Modifier.padding(top = 18.dp).semantics { heading() }, style = Type.heading) }
        items(here, { it.key }) { (id, own) ->
            val book = books.firstOrNull { it.id == id } ?: return@items
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { onBook(id) }.heightIn(min = 76.dp).padding(vertical = 8.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Cover(book, Modifier.width(40.dp), 4.dp)
                Column(Modifier.weight(1f)) {
                    Text(book.title, style = Type.strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.last_one, whenWords(own.maxOf { it.createdAt }).replaceFirstChar(Char::lowercase)), style = Type.small, color = Palette.quiet)
                }
                Text(own.size.toString(), color = Palette.quiet)
                Glyph(Glyph.FORWARD, null, size = 18.dp, tint = Palette.quiet)
            }
            HorizontalDivider(color = Palette.line)
        }
        }
    }
}

/** [onOpen] is null when the book is no longer in the library: its notes can still be read. */
@Composable
fun BookNotesScreen(book: Book, notes: List<Note>, onOpen: ((Note) -> Unit)?, onTick: (Note, Int) -> Unit = { _, _ -> }, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    // Null shows all; otherwise "NOTES" or the name of a colour.
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    BackHeader(book.title, onBack)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) {
        Filter(stringResource(R.string.all_n, notes.size), only == null) { only = null }
        if (notes.any { it.text.isNotBlank() }) Filter(stringResource(R.string.with_notes), only == "NOTES") { only = "NOTES" }
        NoteColor.entries.filter { color -> notes.any { it.quote != null && it.color == color } }
            .forEach { color -> Filter(stringResource(color.label), only == color.name) { only = color.name } }
    }
    val shown = when (only) {
        null -> notes
        "NOTES" -> notes.filter { it.text.isNotBlank() }
        else -> notes.filter { it.quote != null && it.color.name == only }
    }
    if (onOpen == null) Text(stringResource(R.string.book_gone), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = Type.small, color = Palette.quiet)
    LazyColumn(Modifier.padding(horizontal = 20.dp)) {
        items(shown, { it.id }) { note -> NoteCard(note, onOpen?.let { { it(note) } }, onTick = { line -> onTick(note, line) }) }
    }
}

@Composable
private fun Filter(label: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(24.dp)).background(if (on) Palette.accent else Palette.control).selectable(on, role = Role.RadioButton, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 18.dp),
    Alignment.Center,
) { Text(label, style = Type.small, color = if (on) Palette.onAccent else Palette.ink) }

/** Always shows the first of what is left today, so leaving and coming back carries on. */
@Composable
fun ReviewScreen(notes: List<Note>, books: List<Book>, today: Long, onSeen: (Note, gap: Int) -> Unit, onOpen: (Note) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val left = toReview(notes, today)
    BackHeader(stringResource(R.string.daily_review), onBack)
    val note = left.firstOrNull()
    if (note == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(stringResource(R.string.review_done), style = Type.heading)
            Text(stringResource(R.string.review_done_detail), color = Palette.quiet)
            PrimaryButton(stringResource(R.string.done), onClick = onBack)
        }
        return@Column
    }
    val done = notes.count { it.reviewedOn == today }
    val book = books.firstOrNull { it.id == note.bookId }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.n_of_n, done + 1, done + left.size), style = Type.small, color = Palette.quiet)
        Text(note.quote.orEmpty(), style = Type.heading)
        if (note.text.isNotBlank()) NoteText(note.text)
        Column {
            Text(book?.title.orEmpty(), style = Type.strong)
            Text(stringResource(R.string.you_marked, whenWords(note.createdAt).replaceFirstChar(Char::lowercase)), style = Type.small, color = Palette.quiet)
        }
        if (book != null && !book.removed) QuietButton(stringResource(R.string.open_in_book)) { onOpen(note) }
    }
    Row(Modifier.padding(20.dp), Arrangement.spacedBy(10.dp)) {
        QuietButton(stringResource(R.string.less_often), Modifier.weight(1f)) { onSeen(note, nextGap(note, true)) }
        PrimaryButton(stringResource(R.string.next), Modifier.weight(1f)) { onSeen(note, nextGap(note, false)) }
    }
}

@Composable
fun ExportScreen(notes: List<Note>, books: List<Book>, onSave: (Uri, String) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    var only by rememberSaveable { mutableStateOf<Long?>(null) }
    var format by rememberSaveable { mutableStateOf(ExportFormat.MARKDOWN) }
    var thoughts by rememberSaveable { mutableStateOf(true) }
    val noted = notes.groupBy { it.bookId }.mapNotNull { (id, own) -> books.firstOrNull { it.id == id }?.let { it to own } }.sortedBy { it.first.title.lowercase() }
    val chosen = noted.filter { (book, _) -> only == null || only == book.id }
    val count = chosen.sumOf { (_, own) -> own.count { thoughts || it.quote != null } }
    val save = rememberLauncherForActivityResult(CreateDocument(format.type)) { to ->
        if (to != null) onSave(to, export(chosen.map { (book, own) -> NotedBook(book.title, book.author, own) }, format, thoughts))
    }
    BackHeader(stringResource(R.string.export_notes), onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Column(Modifier.selectableGroup()) {
            Choice(stringResource(R.string.all_books), null, only == null) { only = null }
            noted.forEach { (book, own) -> Choice(book.title, pluralStringResource(R.plurals.n_notes, own.size, own.size), only == book.id) { only = book.id } }
        }
        Heading(stringResource(R.string.save_as), Modifier.padding(top = 20.dp))
        Column(Modifier.selectableGroup()) {
            Choice(stringResource(R.string.markdown), stringResource(R.string.markdown_detail), format == ExportFormat.MARKDOWN) { format = ExportFormat.MARKDOWN }
            Choice(stringResource(R.string.plain_text), stringResource(R.string.plain_text_detail), format == ExportFormat.TEXT) { format = ExportFormat.TEXT }
            Choice(stringResource(R.string.csv), stringResource(R.string.csv_detail), format == ExportFormat.CSV) { format = ExportFormat.CSV }
        }
        ToggleRow(stringResource(R.string.include_thoughts), thoughts) { thoughts = it }
    }
    if (count > 0) PrimaryButton(pluralStringResource(R.plurals.export_n, count, count), Modifier.fillMaxWidth().padding(20.dp)) {
        save.launch("${chosen.singleOrNull()?.first?.title ?: "Notes"}.${format.ending}")
    }
}

@Composable
private fun Choice(title: String, detail: String?, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = Type.tiny, color = Palette.quiet)
    }
    if (on) Glyph(Glyph.CHECK, null, tint = Palette.accent)
}
