package com.bookreader.app.library

import com.bookreader.app.ui.ToggleRow
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.SettingRow
import com.bookreader.app.ui.Type

@Composable
fun BookDetailsScreen(book: Book, wrongFile: Boolean, onRead: () -> Unit, onFind: () -> Unit, onRemove: () -> Unit, onBack: () -> Unit, own: List<String> = emptyList(), onGenre: (String) -> Unit = {}, onName: (String, String?) -> Unit = { _, _ -> }, onFinished: (Boolean) -> Unit = {}) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GlyphButton(Glyph.BACK, stringResource(R.string.back), Modifier.padding(start = 6.dp, top = 12.dp), onClick = onBack)
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Cover(book, Modifier.width(190.dp), 8.dp)
            Text(book.title, Modifier.padding(top = 20.dp).semantics { heading() }, style = Type.title, textAlign = TextAlign.Center)
            if (book.author != null) Text(book.author, Modifier.padding(top = 6.dp), style = Type.small, color = Palette.quiet, textAlign = TextAlign.Center)
            Text(book.progressWords(), Modifier.padding(top = 6.dp, bottom = 18.dp), style = Type.small, color = Palette.quiet)
            if (book.missing) {
                Text(stringResource(R.string.file_missing_detail), Modifier.padding(bottom = 16.dp), textAlign = TextAlign.Center)
                PrimaryButton(stringResource(R.string.find_file), Modifier.fillMaxWidth(), onFind)
                if (wrongFile) Text(stringResource(R.string.wrong_file), Modifier.padding(top = 12.dp), color = Palette.accent, textAlign = TextAlign.Center)
            } else {
                PrimaryButton(stringResource(if (book.openedAt == null) R.string.start_reading else R.string.continue_reading), Modifier.fillMaxWidth(), onRead)
            }
            SettingRow(stringResource(R.string.genre), Modifier.padding(top = 18.dp), value = shelfName(book.shelf), glyph = Glyph.BOOKS) { choosing = true }
            SettingRow(stringResource(R.string.name_author), glyph = Glyph.NOTE) { naming = true }
            ToggleRow(stringResource(R.string.finished), book.finishedAt != null, onChange = onFinished)
            SettingRow(
                stringResource(R.string.file), glyph = Glyph.FILE,
                value = "${book.format}, ${Formatter.formatShortFileSize(LocalContext.current, book.size)}",
            )
            SettingRow(stringResource(R.string.remove_book), glyph = Glyph.TRASH, end = null) { asking = true }
        }
    }
    if (choosing) GenreDialog(book, own, onGenre) { choosing = false }
    if (naming) NameDialog(book, onName) { naming = false }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.remove_title)) },
            text = { Text(stringResource(if (book.ownCopy) R.string.remove_own else R.string.remove_folder)) },
            confirmButton = { TextButton({ asking = false; onRemove() }) { Text(stringResource(R.string.remove)) } },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
