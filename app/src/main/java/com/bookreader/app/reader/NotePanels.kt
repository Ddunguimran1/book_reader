package com.bookreader.app.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookreader.app.R
import com.bookreader.app.data.NoteColor
import com.bookreader.app.notes.ColorDots
import com.bookreader.app.notes.NoteCard
import com.bookreader.app.notes.WritingField
import com.bookreader.app.ui.BottomSheet
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.Type
import com.bookreader.app.ui.keepTouches
import kotlinx.coroutines.launch
import org.readium.r2.shared.publication.Locator

/** Where the reader is, in words they will recognise later: the chapter, the page of a PDF, or how far in. */
@Composable
private fun placeName(place: Place?, pdf: Boolean): String = when {
    pdf -> stringResource(R.string.page_n, (place?.position?.toIntOrNull() ?: 0) + 1)
    else -> place?.chapter ?: stringResource(R.string.percent_place, ((place?.percent ?: 0.0) * 100).toInt())
}

/** Shown while words are selected. A colour marks them at once. */
@Composable
fun SelectionBar(vm: ReaderViewModel, modifier: Modifier, picked: suspend () -> Locator?, context: Context, letGo: () -> Unit) {
    val scope = rememberCoroutineScope()
    val place by vm.place.collectAsStateWithLifecycle()
    val name = placeName(place, false)
    fun use(what: (Locator, String) -> Unit) = scope.launch {
        val at = picked()
        val words = at?.text?.highlight?.trim()
        // First, because letting go takes this bar and its coroutines away.
        if (at != null && !words.isNullOrEmpty()) what(at, words)
        letGo()
    }
    Column(
        modifier.widthIn(max = 560.dp).fillMaxWidth().keepTouches().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(Palette.raised).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ColorDots(null) { color -> use { at, words -> vm.mark(at.toJSON().toString(), words, name, color, write = false) } }
        Row(Modifier.fillMaxWidth()) {
            val tool: @Composable (Glyph, Int, (Locator, String) -> Unit) -> Unit = { glyph, label, action ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { use(action) }.heightIn(min = 56.dp).padding(4.dp),
                    Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Glyph(glyph, null)
                    Text(stringResource(label), style = Type.tiny)
                }
            }
            tool(Glyph.NOTE, R.string.note) { at, words -> vm.mark(at.toJSON().toString(), words, name, NoteColor.YELLOW, write = true) }
            tool(Glyph.SEARCH, R.string.look_up) { _, words ->
                // Dictionaries and translators on the phone offer themselves for this; the app itself stays offline.
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, words).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true), null))
            }
            tool(Glyph.COPY, R.string.copy) { _, words -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, words)) }
            tool(Glyph.SHARE, R.string.share) { _, words ->
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null))
            }
        }
    }
}

/** This book's notes, pulled up from the bottom of the page. */
@Composable
fun BookNotesSheet(vm: ReaderViewModel, pdf: Boolean) {
    val notes by vm.notes.collectAsStateWithLifecycle()
    val place by vm.place.collectAsStateWithLifecycle()
    val here = placeName(place, pdf)
    BottomSheet(if (notes.isEmpty()) stringResource(R.string.notes) else pluralStringResource(R.plurals.n_notes, notes.size, notes.size), { vm.back() }) {
        QuietButton(stringResource(R.string.note_on_page), Modifier.fillMaxWidth().padding(vertical = 10.dp)) { vm.mark(null, null, here, NoteColor.YELLOW, write = true) }
        if (notes.isEmpty()) Text(stringResource(if (pdf) R.string.no_notes_pdf else R.string.no_notes_book), Modifier.padding(vertical = 10.dp), color = Palette.quiet)
        notes.forEach { note -> NoteCard(note, { vm.jump(note.position, note.percent) }, onEdit = { vm.edit(note) }, onTick = { line -> vm.tick(note, line) }) }
    }
}

@Composable
fun NoteSheet(vm: ReaderViewModel) {
    val note = vm.editing.collectAsStateWithLifecycle().value ?: return
    BottomSheet(stringResource(R.string.note), { vm.back() }) {
        note.quote?.let { Text(it, Modifier.padding(vertical = 6.dp), style = Type.quote, color = Palette.quiet, maxLines = 4, overflow = TextOverflow.Ellipsis) }
        // The typed words live here, so the keyboard never waits for anything else.
        var text by remember(note.createdAt) { mutableStateOf(note.text) }
        var tags by remember(note.createdAt) { mutableStateOf(note.tags) }
        WritingField(stringResource(R.string.your_thought), text, Modifier.padding(vertical = 6.dp), 3) { typed ->
            text = typed
            vm.change { it.copy(text = typed) }
        }
        WritingField(stringResource(R.string.tags), tags) { typed ->
            tags = typed.replace("#", "").replace(',', ' ')
            vm.change { it.copy(tags = tags.trim().split(Regex("\\s+")).joinToString(" ")) }
        }
        if (note.quote != null) ColorDots(note.color, Modifier.padding(vertical = 8.dp)) { color -> vm.change { it.copy(color = color) } }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(10.dp)) {
            QuietButton(stringResource(R.string.delete), Modifier.weight(1f)) { vm.deleteNote(note) }
            PrimaryButton(stringResource(R.string.save_note), Modifier.weight(2f)) { vm.back() }
        }
    }
}

@Composable
fun FootnoteSheet(content: String, onClose: () -> Unit) = BottomSheet(stringResource(R.string.footnote), onClose) {
    Text(remember(content) { AnnotatedString.fromHtml(content) }, Modifier.padding(vertical = 8.dp), style = Type.quote)
}
