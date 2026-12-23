package com.bookreader.app.notes

import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.os.SystemClock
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
fun NoteCard(note: Note, onOpen: (() -> Unit)?, onEdit: (() -> Unit)? = null, onTick: ((line: Int) -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Palette.control).height(IntrinsicSize.Min),
) {
    Box(Modifier.width(5.dp).fillMaxHeight().background(note.color.paint))
    Column(Modifier.weight(1f).then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier).heightIn(min = 56.dp).padding(14.dp), Arrangement.spacedBy(6.dp)) {
        note.quote?.let { Text(it, style = Type.quote, maxLines = 8, overflow = TextOverflow.Ellipsis) }
        if (note.text.isNotBlank()) NoteText(note.text, onTick)
        if (note.tags.isNotBlank()) Text(note.tags.split(' ').joinToString(" ") { "#$it" }, style = Type.small, color = Palette.accent)
        Text("${note.place} · ${whenWords(note.createdAt)}", style = Type.tiny, color = Palette.quiet)
    }
    if (onEdit != null) GlyphButton(Glyph.NOTE, stringResource(R.string.edit_note), Modifier.padding(4.dp), tint = Palette.quiet, onClick = onEdit)
}

/** Turns a written note into lines to read; checklist boxes can be ticked when [onTick] is given. */
@Composable
fun NoteText(text: String, onTick: ((line: Int) -> Unit)? = null) = Column {
    val quiet = Palette.quiet
    text.split('\n').dropLastWhile { it.isBlank() }.forEachIndexed { i, line ->
        val shown = formattedLine(line, editing = false, quiet)
        if (onTick != null && lineStyle(line) == LineStyle.CHECK) Row(
            Modifier.fillMaxWidth().toggleable(isTicked(line), role = Role.Checkbox) { onTick(i) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text(shown) }
        else Text(shown)
    }
}

@Composable
private fun Tool(label: String, name: String, look: TextStyle = Type.strong, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
    Alignment.Center,
) { Text(label, style = look, color = if (enabled) Palette.ink else Palette.quiet.copy(alpha = 0.4f)) }

/**
 * A box to type in. With more than one line it is a small word processor: a bar for bold, italic, headings,
 * lists, checklists, undo and redo, and lists that carry on when Enter is pressed.
 */
@Composable
fun WritingField(label: String, value: String, modifier: Modifier = Modifier, lines: Int = 1, onChange: (String) -> Unit) = Column(modifier.fillMaxWidth()) {
    // Kept with its cursor, so marks and list numbers can be put around and in front of it.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    val undo = remember { mutableStateListOf<TextFieldValue>() }
    val redo = remember { mutableStateListOf<TextFieldValue>() }
    var lastStep by remember { mutableLongStateOf(0L) }
    fun put(next: TextFieldValue, step: Boolean = false) {
        // A burst of typing is undone in one go; a button press is a step of its own.
        if (next.text != field.text && (step || SystemClock.uptimeMillis() - lastStep > 1000)) {
            undo += field
            if (undo.size > 200) undo.removeAt(0)
            redo.clear()
            lastStep = if (step) 0 else SystemClock.uptimeMillis()
        }
        field = next
        if (next.text != value) onChange(next.text)
    }
    fun Typed.asField() = TextFieldValue(text, TextRange(start, end))
    val now = Typed(field.text, field.selection.min, field.selection.max)
    if (lines > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp)) {
        Tool("B", stringResource(R.string.bold), Type.strong.copy(fontWeight = FontWeight.Black)) { put(now.toggleAround("**").asField(), true) }
        Tool("I", stringResource(R.string.italic), Type.strong.copy(fontStyle = FontStyle.Italic)) { put(now.toggleAround("_").asField(), true) }
        Tool("H", stringResource(R.string.heading)) { put(now.toggleLines(LineStyle.HEADING).asField(), true) }
        Tool("•", stringResource(R.string.bullets)) { put(now.toggleLines(LineStyle.BULLET).asField(), true) }
        Tool("1.", stringResource(R.string.numbers)) { put(now.toggleLines(LineStyle.NUMBER).asField(), true) }
        Tool("☐", stringResource(R.string.checklist)) { put(now.toggleLines(LineStyle.CHECK).asField(), true) }
        Tool("↶", stringResource(R.string.undo), enabled = undo.isNotEmpty()) {
            redo += field
            field = undo.removeAt(undo.lastIndex)
            lastStep = 0
            onChange(field.text)
        }
        Tool("↷", stringResource(R.string.redo), enabled = redo.isNotEmpty()) {
            undo += field
            field = redo.removeAt(redo.lastIndex)
            lastStep = 0
            onChange(field.text)
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.control).padding(14.dp)) {
        if (value.isEmpty()) Text(label, color = Palette.quiet)
        val quiet = Palette.quiet
        BasicTextField(
            field,
            { typed ->
                val lined = if (lines == 1) null else continueList(field.text, typed.text, typed.selection.end)
                    // A line added or taken away renumbers the lists after it.
                    ?: Typed(typed.text, typed.selection.min, typed.selection.max).takeIf { typed.text.count { it == '\n' } != field.text.count { it == '\n' } }?.renumber()
                put(lined?.asField() ?: typed)
            },
            Modifier.fillMaxWidth().semantics { contentDescription = label },
            textStyle = Type.body.copy(color = Palette.ink), cursorBrush = SolidColor(Palette.accent), minLines = lines, singleLine = lines == 1,
            visualTransformation = if (lines == 1) VisualTransformation.None else VisualTransformation { TransformedText(formatted(it.text, quiet), OffsetMapping.Identity) },
        )
    }
}
