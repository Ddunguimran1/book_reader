package com.bookreader.app.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bookreader.app.R

/** Colours of the app around the page. Stored by name, so names must not change. */
enum class AppTheme(
    val bg: Color, val raised: Color, val control: Color, val chosen: Color, val ink: Color, val quiet: Color, val line: Color, val accent: Color, val onAccent: Color,
    val light: Boolean = false,
) {
    MIDNIGHT(Color(0xFF101012), Color(0xFF1B1B1F), Color(0xFF2A2A30), Color(0xFF4A4A52), Color(0xFFF3EDE4), Color(0xFFACA79F), Color(0xFF36363D), Color(0xFFFF8A75), Color(0xFF240A05)),
    BLACK(Color(0xFF000000), Color(0xFF121212), Color(0xFF212121), Color(0xFF424242), Color(0xFFEDEDED), Color(0xFFA6A6A6), Color(0xFF2E2E2E), Color(0xFFE8E8E8), Color(0xFF111111)),
    OCEAN(Color(0xFF0B1622), Color(0xFF13212F), Color(0xFF1E3042), Color(0xFF38506A), Color(0xFFE6EEF5), Color(0xFF9DB0C1), Color(0xFF29405A), Color(0xFF7CC4F5), Color(0xFF04202F)),
    FOREST(Color(0xFF0F1712), Color(0xFF18231C), Color(0xFF243329), Color(0xFF3F5646), Color(0xFFEAF0E6), Color(0xFFA3B3A5), Color(0xFF304437), Color(0xFFA9D18E), Color(0xFF12240B)),
    PAPER(Color(0xFFFAF8F4), Color(0xFFFFFFFF), Color(0xFFEBE7E0), Color(0xFFFFFFFF), Color(0xFF1F1D1A), Color(0xFF65605A), Color(0xFFDDD8CF), Color(0xFFB23A22), Color(0xFFFFFFFF), light = true),
    SAND(Color(0xFFF0E4CD), Color(0xFFF8EFDD), Color(0xFFE2D3B6), Color(0xFFFBF4E6), Color(0xFF35260F), Color(0xFF66543A), Color(0xFFD3C2A2), Color(0xFF7D4A12), Color(0xFFFFFFFF), light = true),
    LATTE(Color(0xFFF4EEE6), Color(0xFFFBF8F3), Color(0xFFE7DED2), Color(0xFFFFFFFF), Color(0xFF2A2118), Color(0xFF66584A), Color(0xFFDCD1C3), Color(0xFF8A4B1C), Color(0xFFFFFFFF), light = true),
    BLUSH(Color(0xFFF8EFEE), Color(0xFFFFF9F8), Color(0xFFEEDDDC), Color(0xFFFFFFFF), Color(0xFF2E1B1E), Color(0xFF6B4F53), Color(0xFFE3CFCF), Color(0xFFA3324E), Color(0xFFFFFFFF), light = true),
    MEADOW(Color(0xFFEEF2EA), Color(0xFFF8FAF5), Color(0xFFDFE6D8), Color(0xFFFFFFFF), Color(0xFF1C2619), Color(0xFF52604C), Color(0xFFD2DBCA), Color(0xFF3E6B2F), Color(0xFFFFFFFF), light = true),
    DUSK(Color(0xFF15121C), Color(0xFF1F1A29), Color(0xFF2C2538), Color(0xFF4A4060), Color(0xFFEFE9F6), Color(0xFFADA4BC), Color(0xFF382F47), Color(0xFFC7A6FF), Color(0xFF1E0F38)),
    MOCHA(Color(0xFF17120F), Color(0xFF221B17), Color(0xFF302620), Color(0xFF51433A), Color(0xFFF2E9E1), Color(0xFFB3A598), Color(0xFF3B3029), Color(0xFFE0A872), Color(0xFF2B1606)),
    SLATE(Color(0xFF12161B), Color(0xFF1B2128), Color(0xFF28303A), Color(0xFF46525F), Color(0xFFE8EDF2), Color(0xFFA4AFBB), Color(0xFF323C47), Color(0xFF9EC1E8), Color(0xFF0C1D30)),
}

/** The colours in use now. Anything drawn with them is drawn again when the theme changes. */
object Palette {
    var theme by mutableStateOf(AppTheme.MIDNIGHT)
    val bg get() = theme.bg
    val raised get() = theme.raised
    val control get() = theme.control
    val chosen get() = theme.chosen
    val ink get() = theme.ink
    val quiet get() = theme.quiet
    val line get() = theme.line
    val accent get() = theme.accent
    val onAccent get() = theme.onAccent
}

/** Colours of the page itself, separate from the app around it. Stored by name, so names must not change. */
enum class PageTheme(val background: Color, val ink: Color) {
    LIGHT(Color(0xFFFBFAF7), Color(0xFF1F1D1A)),
    SEPIA(Color(0xFFECDCC0), Color(0xFF3D2C17)),
    SAGE(Color(0xFFDCE8D5), Color(0xFF22301F)),
    ROSE(Color(0xFFF6E3E1), Color(0xFF3B2225)),
    GREY(Color(0xFF3A3A3D), Color(0xFFE3E0DA)),
    DARK(Color(0xFF141416), Color(0xFFD9D4CB)),
    NIGHT_BLUE(Color(0xFF101C2B), Color(0xFFC9D6E2)),
    BLACK(Color(0xFF000000), Color(0xFFC4C0B8));

    val light get() = background.luminance() > 0.5f
}

@OptIn(ExperimentalTextApi::class)
private fun sans(weight: FontWeight) =
    Font(R.font.instrument_sans, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

object Fonts {
    val ui = FontFamily(sans(FontWeight.Normal), sans(FontWeight.Medium), sans(FontWeight.SemiBold))
    val title = FontFamily(Font(R.font.instrument_serif))
    val book = FontFamily(Font(R.font.literata))
}

object Type {
    // Large serif type is set a little tight and small sans type a little open, as print does.
    val body = TextStyle(fontFamily = Fonts.ui, fontSize = 16.sp, lineHeight = 23.sp, letterSpacing = 0.sp)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = body.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp)
    val tiny = body.copy(fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.25.sp, fontWeight = FontWeight.Medium)
    val hero = TextStyle(fontFamily = Fonts.title, fontSize = 48.sp, lineHeight = 50.sp, letterSpacing = (-0.6).sp)
    val title = hero.copy(fontSize = 40.sp, lineHeight = 43.sp, letterSpacing = (-0.4).sp)
    val heading = hero.copy(fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp)
    val quote = TextStyle(fontFamily = Fonts.book, fontSize = 17.sp, lineHeight = 26.sp)
}

@Composable
fun BookReaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = (if (Palette.theme.light) lightColorScheme() else darkColorScheme()).copy(
            primary = Palette.accent, onPrimary = Palette.onAccent,
            secondary = Palette.accent, onSecondary = Palette.onAccent,
            background = Palette.bg, onBackground = Palette.ink,
            surface = Palette.bg, onSurface = Palette.ink,
            surfaceVariant = Palette.control, onSurfaceVariant = Palette.quiet,
            surfaceContainer = Palette.raised, surfaceContainerHigh = Palette.raised,
            surfaceContainerHighest = Palette.control, surfaceContainerLow = Palette.raised,
            outline = Palette.quiet, outlineVariant = Palette.line,
        ),
        typography = Typography(bodyLarge = Type.body, bodyMedium = Type.small, labelLarge = Type.strong, headlineSmall = Type.heading),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Palette.ink,
            LocalTextStyle provides Type.body,
            LocalIndication provides ripple(),
            content = content,
        )
    }
}

/** A row-by-row choice of colours, each shown as a small sample of itself. */
@Composable
fun <T> Swatches(options: List<T>, chosen: T, perRow: Int, look: (T) -> Triple<Int, Color, Color>, accent: ((T) -> Color)? = null, onChoose: (T) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) {
        options.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    val (name, ground, ink) = look(option)
                    val on = option == chosen
                    val shape = RoundedCornerShape(14.dp)
                    Box(
                        Modifier.weight(1f).clip(shape).background(ground).border(if (on) 3.dp else 1.dp, if (on) Palette.accent else Palette.quiet.copy(alpha = 0.5f), shape)
                            .selectable(on, role = Role.RadioButton) { onChoose(option) }.heightIn(min = if (accent != null) 76.dp else 54.dp).padding(4.dp),
                        Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // A dot of the theme's accent, so two themes with near grounds still look apart.
                            if (accent != null) Box(Modifier.padding(bottom = 6.dp).size(14.dp).clip(CircleShape).background(accent(option)))
                            Text(stringResource(name), style = Type.tiny, color = ink, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
