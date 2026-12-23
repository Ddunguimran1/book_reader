package com.bookreader.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookreader.app.R
import com.bookreader.app.data.BookFont
import com.bookreader.app.data.Look
import com.bookreader.app.ui.BottomSheet
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.LabelledSlider
import com.bookreader.app.ui.PageTheme
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PlainSlider
import com.bookreader.app.ui.SegmentedChoice
import com.bookreader.app.ui.SettingRow
import com.bookreader.app.ui.Swatches
import com.bookreader.app.ui.ToggleRow
import com.bookreader.app.ui.Type
import java.util.Locale
import kotlin.math.roundToInt

val BookFont.label
    get() = when (this) {
        BookFont.LITERATA -> R.string.font_literata
        BookFont.NEWSREADER -> R.string.font_newsreader
        BookFont.INSTRUMENT_SERIF -> R.string.font_instrument
        BookFont.FIGTREE -> R.string.font_figtree
        BookFont.OPEN_DYSLEXIC -> R.string.font_dyslexic
    }

val PageTheme.label
    get() = when (this) {
        PageTheme.LIGHT -> R.string.light
        PageTheme.SEPIA -> R.string.sepia
        PageTheme.SAGE -> R.string.sage
        PageTheme.ROSE -> R.string.rose
        PageTheme.GREY -> R.string.grey
        PageTheme.DARK -> R.string.dark
        PageTheme.NIGHT_BLUE -> R.string.night_blue
        PageTheme.BLACK -> R.string.black
    }

@Composable
fun LookSheet(vm: ReaderViewModel) {
    val look by vm.look.collectAsStateWithLifecycle()
    BottomSheet(stringResource(R.string.look), { vm.show(Panel.NONE) }) {
        LookChoices(look ?: return@BottomSheet, vm::changeLook)
        SettingRow(stringResource(R.string.more_options)) { vm.show(Panel.MORE) }
    }
}

@Composable
fun MoreSheet(vm: ReaderViewModel) {
    val look by vm.look.collectAsStateWithLifecycle()
    val own by vm.onlyThisBook.collectAsStateWithLifecycle()
    BottomSheet(stringResource(R.string.more_options), { vm.back() }) {
        MoreChoices(look ?: return@BottomSheet, vm::changeLook)
        ToggleRow(stringResource(R.string.only_this_book), own, stringResource(R.string.only_this_book_detail), vm::setOnlyThisBook)
    }
}

@Composable
fun LookChoices(look: Look, onChange: (Look) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Text("A", style = Type.body.copy(fontSize = 15.sp))
        PlainSlider(stringResource(R.string.text_size), look.size.toFloat(), 15f..28f, Modifier.weight(1f), steps = 12) { onChange(look.copy(size = it.roundToInt())) }
        Text("A", style = Type.body.copy(fontSize = 27.sp, lineHeight = 30.sp))
    }
    Swatches(PageTheme.entries, look.theme, 4, { Triple(it.label, it.background, it.ink) }) { onChange(look.copy(theme = it)) }
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
        var open by remember { mutableStateOf(false) }
        Text(stringResource(R.string.font), Modifier.weight(1f))
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.control).clickable(role = Role.DropdownList) { open = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Text(stringResource(look.font.label))
                Glyph(Glyph.SORT, null, size = 16.dp, tint = Palette.quiet)
            }
            DropdownMenu(open, { open = false }) {
                BookFont.entries.forEach { font ->
                    DropdownMenuItem({ Text(stringResource(font.label)) }, { open = false; onChange(look.copy(font = font)) }, trailingIcon = { if (font == look.font) Glyph(Glyph.CHECK, null, size = 18.dp) })
                }
            }
        }
    }
    SegmentedChoice(listOf(false to stringResource(R.string.turn_pages), true to stringResource(R.string.scroll)), look.scroll, Modifier.padding(vertical = 8.dp)) { onChange(look.copy(scroll = it)) }
}

@Composable
fun MoreChoices(look: Look, onChange: (Look) -> Unit) {
    fun Float.tenth() = (this * 10).roundToInt() / 10f
    fun Float.shown() = String.format(Locale.getDefault(), "%.1f", this)
    LabelledSlider(stringResource(R.string.margins), look.margins, 0.5f..2f, look.margins.shown(), steps = 14) { onChange(look.copy(margins = it.tenth())) }
    LabelledSlider(stringResource(R.string.line_spacing), look.lineSpacing, 1.2f..2f, look.lineSpacing.shown(), steps = 7) { onChange(look.copy(lineSpacing = it.tenth())) }
    LabelledSlider(stringResource(R.string.paragraph_spacing), look.paragraphSpacing, 0f..1f, look.paragraphSpacing.shown(), steps = 9) { onChange(look.copy(paragraphSpacing = it.tenth())) }
    val follows = stringResource(R.string.follows_phone)
    // The far left hands brightness back to the phone.
    LabelledSlider(stringResource(R.string.brightness), look.brightness ?: 0f, 0f..1f, look.brightness?.let { "${(it * 100).roundToInt()}%" } ?: follows) {
        onChange(look.copy(brightness = it.takeIf { level -> level >= 0.02f }))
    }
    ToggleRow(stringResource(R.string.justify), look.justify) { onChange(look.copy(justify = it)) }
    ToggleRow(stringResource(R.string.split_words), look.splitWords) { onChange(look.copy(splitWords = it)) }
}
