package com.bookreader.app.notes

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Note
import com.bookreader.app.data.NoteColor
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.Type

val NoteColor.paint
    get() = when (this) {
        NoteColor.YELLOW -> Color(0xFFF2C94C)
        NoteColor.GREEN -> Color(0xFF6FCF97)
        NoteColor.BLUE -> Color(0xFF6FA8F5)
        NoteColor.PINK -> Color(0xFFF08AB4)
    }

val NoteColor.label
    get() = when (this) {
        NoteColor.YELLOW -> R.string.yellow
        NoteColor.GREEN -> R.string.green
        NoteColor.BLUE -> R.string.blue
        NoteColor.PINK -> R.string.pink
    }

fun whenWords(at: Long): String = DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()

/** The four colours. [chosen] is null when tapping one marks at once. */
@Composable
fun ColorDots(chosen: NoteColor?, modifier: Modifier = Modifier, onChoose: (NoteColor) -> Unit) = Row(modifier, Arrangement.spacedBy(6.dp)) {
    NoteColor.entries.forEach { color ->
        val name = stringResource(color.label)
        Box(
            Modifier.size(48.dp).clip(CircleShape).selectable(color == chosen, role = Role.RadioButton) { onChoose(color) }.semantics { contentDescription = name },
            Alignment.Center,
        ) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(color.paint).then(if (color == chosen) Modifier.border(3.dp, Palette.ink, CircleShape) else Modifier))
        }
    }
}

@Composable
fun NoteCard(note: Note, onOpen: (() -> Unit)?, onEdit: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Palette.control).height(IntrinsicSize.Min),
) {
    Box(Modifier.width(5.dp).fillMaxHeight().background(note.color.paint))
    Column(Modifier.weight(1f).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier).heightIn(min = 56.dp).padding(14.dp), Arrangement.spacedBy(6.dp)) {
        note.quote?.let { Text(it, style = Type.quote, maxLines = 8, overflow = TextOverflow.Ellipsis) }
        if (note.text.isNotBlank()) Text(note.text)
        if (note.tags.isNotBlank()) Text(note.tags.split(' ').joinToString(" ") { "#$it" }, style = Type.small, color = Palette.accent)
        Text("${note.place} · ${whenWords(note.createdAt)}", style = Type.tiny, color = Palette.quiet)
    }
    if (onEdit != null) GlyphButton(Glyph.NOTE, stringResource(R.string.edit_note), Modifier.padding(4.dp), tint = Palette.quiet, onClick = onEdit)
}

@Composable
fun WritingField(label: String, value: String, modifier: Modifier = Modifier, lines: Int = 1, onChange: (String) -> Unit) = Box(
    modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.control).padding(14.dp),
) {
    if (value.isEmpty()) Text(label, color = Palette.quiet)
    // Kept with its cursor, so a new list number can be put in front of it.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    BasicTextField(
        field,
        { typed ->
            field = (if (lines > 1) continueList(field.text, typed.text, typed.selection.end) else null)?.let { (text, at) -> TextFieldValue(text, TextRange(at)) } ?: typed
            if (field.text != value) onChange(field.text)
        },
        Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = Type.body.copy(color = Palette.ink), cursorBrush = SolidColor(Palette.accent), minLines = lines, singleLine = lines == 1,
    )
}
