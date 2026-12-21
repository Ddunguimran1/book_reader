package com.bookreader.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Pill(text, Palette.accent, Palette.onAccent, modifier, onClick)

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Pill(text, Palette.control, Palette.ink, modifier, onClick)

@Composable
private fun Pill(text: String, ground: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.clip(RoundedCornerShape(26.dp)).background(ground).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 10.dp),
    Alignment.Center,
) { Text(text, style = Type.strong, color = ink, textAlign = TextAlign.Center) }

@Composable
fun GlyphButton(glyph: Glyph, label: String, modifier: Modifier = Modifier, ground: Color = Color.Transparent, tint: Color = Palette.ink, onClick: () -> Unit) = Box(
    modifier.size(48.dp).clip(CircleShape).background(ground).clickable(role = Role.Button, onClick = onClick),
    Alignment.Center,
) { Glyph(glyph, label, tint = tint) }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = Type.strong.copy(fontSize = Type.small.fontSize))

/** Title row of a window that has something behind it. */
@Composable
fun BackHeader(title: String, onBack: () -> Unit, end: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    GlyphButton(Glyph.BACK, stringResource(R.string.back), onClick = onBack)
    Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
    end()
}

@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    value: String? = null,
    glyph: Glyph? = null,
    end: Glyph? = Glyph.FORWARD,
    onClick: (() -> Unit)? = null,
) = Column(modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = 58.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        if (glyph != null) Glyph(glyph, null, tint = Palette.quiet)
        Column(Modifier.weight(1f)) {
            Text(title)
            if (detail != null) Text(detail, style = Type.tiny, color = Palette.quiet)
        }
        if (value != null) Text(value, Modifier.widthIn(max = 160.dp), style = Type.small, color = Palette.quiet, textAlign = TextAlign.End)
        if (end != null && onClick != null) Glyph(end, null, size = 18.dp, tint = Palette.quiet)
    }
    HorizontalDivider(color = Palette.line)
}

@Composable
fun ToggleRow(title: String, on: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) = Column(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 58.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (detail != null) Text(detail, style = Type.tiny, color = Palette.quiet)
        }
        Switch(
            on, null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Palette.accent, checkedThumbColor = Palette.onAccent,
                uncheckedTrackColor = Palette.chosen, uncheckedThumbColor = Palette.ink, uncheckedBorderColor = Palette.chosen,
            ),
        )
    }
    HorizontalDivider(color = Palette.line)
}

@Composable
fun <T> SegmentedChoice(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) = Row(
    modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Palette.control).padding(3.dp).selectableGroup(),
) {
    options.forEach { (value, label) ->
        val on = value == chosen
        Box(
            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) Palette.chosen else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { onChoose(value) }.heightIn(min = 48.dp).padding(8.dp),
            Alignment.Center,
        ) { Text(label, style = (if (on) Type.strong else Type.body).copy(fontSize = Type.small.fontSize), textAlign = TextAlign.Center) }
    }
}

@Composable
fun LabelledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String? = null, steps: Int = 0, onDone: () -> Unit = {}, onChange: (Float) -> Unit) = Column {
    if (shown != null) Row(Modifier.padding(top = 6.dp)) {
        Text(label, Modifier.weight(1f), style = Type.small)
        Text(shown, style = Type.small, color = Palette.quiet)
    }
    PlainSlider(label, value, range, steps = steps, onDone = onDone, onChange = onChange)
}

@Composable
fun PlainSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, steps: Int = 0, onDone: () -> Unit = {}, onChange: (Float) -> Unit) = Slider(
    value.coerceIn(range), onChange, modifier.semantics { contentDescription = label },
    valueRange = range, steps = steps, onValueChangeFinished = onDone,
    colors = SliderDefaults.colors(inactiveTrackColor = Palette.control, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
)

@Composable
fun ProgressLine(percent: Double, modifier: Modifier = Modifier) = Box(modifier.height(4.dp).clip(CircleShape).background(Palette.control)) {
    Box(Modifier.fillMaxHeight().fillMaxWidth(percent.toFloat().coerceIn(0f, 1f)).background(Palette.accent))
}

/** A panel over the page. Touching outside closes it. */
@Composable
fun BottomSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().imePadding(), Alignment.BottomCenter) {
    Spacer(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.close), onClick = onClose))
    Column(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().layoutAtMost(0.75f)
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Palette.raised)
            .clickable(remember { MutableInteractionSource() }, null, enabled = false) {}
            .semantics { paneTitle = title }.navigationBarsPadding().padding(horizontal = 20.dp),
    ) {
        val close by rememberUpdatedState(onClose)
        Row(
            Modifier.pointerInput(Unit) {
                var pulled = 0f
                detectVerticalDragGestures({ pulled = 0f }, { if (pulled > 40.dp.toPx()) close() }) { _, by -> pulled += by }
            }.padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.heading)
            GlyphButton(Glyph.CLOSE, stringResource(R.string.close), onClick = onClose)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 18.dp), content = content)
    }
}


@Composable
fun SearchField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(Palette.control).heightIn(min = 48.dp).padding(horizontal = 14.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Glyph(Glyph.SEARCH, null, size = 20.dp, tint = Palette.quiet)
        Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
            if (value.isEmpty()) Text(label, color = Palette.quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
                textStyle = Type.body.copy(color = Palette.ink), cursorBrush = SolidColor(Palette.accent), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
        }
    }
}
