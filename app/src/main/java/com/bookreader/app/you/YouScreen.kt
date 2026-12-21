package com.bookreader.app.you

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.AppSettings
import com.bookreader.app.reader.LookChoices
import com.bookreader.app.reader.MoreChoices
import com.bookreader.app.reader.label
import com.bookreader.app.ui.AppTheme
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Heading
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.SegmentedChoice
import com.bookreader.app.ui.SettingRow
import com.bookreader.app.ui.Swatches
import com.bookreader.app.ui.ToggleRow
import com.bookreader.app.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val AppTheme.label
    get() = when (this) {
        AppTheme.MIDNIGHT -> R.string.midnight
        AppTheme.BLACK -> R.string.black
        AppTheme.OCEAN -> R.string.ocean
        AppTheme.FOREST -> R.string.forest
        AppTheme.PAPER -> R.string.paper
        AppTheme.SAND -> R.string.sand
    }

@Composable
fun YouScreen(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onLook: () -> Unit, onLicences: () -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.you), Modifier.padding(top = 15.dp, bottom = 12.dp).semantics { heading() }, style = Type.title)
        Heading(stringResource(R.string.opens_on), Modifier.padding(vertical = 8.dp))
        SegmentedChoice(listOf(false to stringResource(R.string.carousel), true to stringResource(R.string.grid)), settings.opensOnGrid) { on -> onChange { it.copy(opensOnGrid = on) } }
        Heading(stringResource(R.string.theme), Modifier.padding(top = 24.dp, bottom = 4.dp))
        Swatches(AppTheme.entries, settings.theme, 3, { Triple(it.label, it.bg, it.ink) }) { theme -> onChange { it.copy(theme = theme) } }
        Heading(stringResource(R.string.reading), Modifier.padding(top = 16.dp))
        SettingRow(stringResource(R.string.reading_look), value = stringResource(settings.look.font.label), onClick = onLook)
        ToggleRow(stringResource(R.string.volume_keys), settings.volumeKeys) { on -> onChange { it.copy(volumeKeys = on) } }
        ToggleRow(stringResource(R.string.keep_awake), settings.keepScreenOn, stringResource(R.string.keep_awake_detail)) { on -> onChange { it.copy(keepScreenOn = on) } }
        ToggleRow(stringResource(R.string.animate_turns), settings.animateTurns) { on -> onChange { it.copy(animateTurns = on) } }
        SettingRow(stringResource(R.string.licences), Modifier.padding(top = 24.dp, bottom = 24.dp), onClick = onLicences)
    }

@Composable
fun GeneralLookScreen(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(stringResource(R.string.reading_look), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.reading_look_detail), Modifier.padding(bottom = 12.dp), color = Palette.quiet)
        LookChoices(settings.look) { look -> onChange { it.copy(look = look) } }
        MoreChoices(settings.look) { look -> onChange { it.copy(look = look) } }
    }
}

@Composable
fun LicencesScreen(onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val assets = LocalContext.current.assets
    val fonts by produceState("") {
        value = withContext(Dispatchers.IO) {
            listOf("Literata", "InstrumentSerif", "Figtree").joinToString("\n\n\n") { assets.open("fonts/OFL-$it.txt").bufferedReader().use { file -> file.readText() } }
        }
    }
    BackHeader(stringResource(R.string.licences), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.licences_readium))
        Text(fonts, Modifier.padding(vertical = 24.dp), style = Type.tiny, color = Palette.quiet)
    }
}
