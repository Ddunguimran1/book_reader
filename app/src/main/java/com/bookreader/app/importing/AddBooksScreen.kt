package com.bookreader.app.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookFormat
import com.bookreader.app.library.Cover
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.Heading
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.SettingRow
import com.bookreader.app.ui.Type

@Composable
fun FirstOpenScreen(onFolder: () -> Unit, onFiles: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.Center,
) {
    Box(Modifier.fillMaxWidth().height(260.dp), Alignment.Center) {
        listOf(Triple("Walden", -13f, -90), Triple("Dracula", 13f, 90), Triple("Moby-Dick", 0f, 0)).forEach { (title, turn, x) ->
            val sample = Book(title = title, author = null, format = BookFormat.EPUB, uri = "", ownCopy = true, fingerprint = "sample $title", size = 0, addedAt = 0)
            Cover(sample, Modifier.padding(start = maxOf(0, 2 * x).dp, end = maxOf(0, -2 * x).dp).width(120.dp).rotate(turn))
        }
    }
    Text(stringResource(R.string.first_book), Modifier.semantics { heading() }, style = Type.hero)
    Text(stringResource(R.string.first_book_detail), Modifier.padding(top = 12.dp, bottom = 28.dp), color = Palette.quiet)
    PrimaryButton(stringResource(R.string.choose_folder), Modifier.fillMaxWidth(), onFolder)
    Spacer(Modifier.height(10.dp))
    QuietButton(stringResource(R.string.choose_files), Modifier.fillMaxWidth(), onFiles)
    Text(stringResource(R.string.formats), Modifier.fillMaxWidth().padding(vertical = 22.dp), style = Type.tiny, color = Palette.quiet, textAlign = TextAlign.Center)
}

/** [looking] is true while folders are still being compared with the library, false once done, null before anything was chosen. */
@Composable
fun AddBooksScreen(items: List<ImportItem>, looking: Boolean?, onFolder: () -> Unit, onFiles: () -> Unit, onLibrary: () -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(stringResource(R.string.add_books), onBack)
    LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp)) {
        item { SettingRow(stringResource(R.string.a_folder), detail = stringResource(R.string.a_folder_detail), glyph = Glyph.FOLDER, onClick = onFolder) }
        item { SettingRow(stringResource(R.string.files), detail = stringResource(R.string.files_detail), glyph = Glyph.FILE, onClick = onFiles) }
        if (looking == true || looking != null && items.isNotEmpty()) {
            item { Heading(stringResource(if (items.isEmpty()) R.string.looking else R.string.adding), Modifier.padding(top = 28.dp, bottom = 8.dp)) }
        } else if (looking == false) {
            item { Text(stringResource(R.string.nothing_new), Modifier.padding(top = 28.dp), color = Palette.quiet) }
        }
        if (looking != null) items(items) { ItemRow(it) }
    }
    if (looking == false) PrimaryButton(stringResource(R.string.go_to_library), Modifier.fillMaxWidth().padding(20.dp), onLibrary)
}

@Composable
private fun ItemRow(item: ImportItem) = Column {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(vertical = 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(
                    when (item.state) {
                        ImportState.WAITING -> R.string.waiting
                        ImportState.WORKING -> R.string.working
                        ImportState.DONE -> R.string.added
                        ImportState.SKIPPED -> item.reason!!.words
                    },
                ),
                style = Type.tiny, color = Palette.quiet,
            )
        }
        if (item.state == ImportState.WORKING) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
        if (item.state == ImportState.DONE) Glyph(Glyph.CHECK, null, tint = Palette.accent)
    }
    HorizontalDivider(color = Palette.line)
}

internal val SkipReason.words
    get() = when (this) {
        SkipReason.DAMAGED -> R.string.skip_damaged
        SkipReason.PROTECTED -> R.string.skip_protected
        SkipReason.PASSWORD -> R.string.skip_password
        SkipReason.UNSUPPORTED -> R.string.skip_unsupported
        SkipReason.DUPLICATE -> R.string.skip_duplicate
        SkipReason.NO_SPACE -> R.string.skip_no_space
        SkipReason.UNREADABLE -> R.string.skip_unreadable
    }
