package com.bookreader.app.you

import androidx.compose.ui.platform.LocalUriHandler
import com.bookreader.app.data.shownTheme
import com.bookreader.app.data.pick
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import com.bookreader.app.ui.LabelledSlider
import com.bookreader.app.reader.warmTint
import java.time.LocalDate
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.notes.streak
import com.bookreader.app.data.TapAction
import com.bookreader.app.data.ReadingDay
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.text.format.DateUtils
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
        AppTheme.LATTE -> R.string.latte
        AppTheme.BLUSH -> R.string.blush
        AppTheme.MEADOW -> R.string.meadow
        AppTheme.DUSK -> R.string.dusk
        AppTheme.MOCHA -> R.string.mocha
        AppTheme.SLATE -> R.string.slate
    }

@Composable
fun ThemeScreen(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(stringResource(R.string.theme), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        ToggleRow(stringResource(R.string.match_phone), settings.matchPhone, stringResource(R.string.match_phone_detail)) { on ->
            onChange { it.copy(matchPhone = on).let { s -> if (on) s.pick(s.theme) else s.copy(theme = s.shownTheme(night = !Palette.theme.light)) } }
        }
        for (light in listOf(true, false)) {
            Heading(stringResource(if (light) R.string.light_themes else R.string.dark_themes), Modifier.padding(top = 22.dp, bottom = 4.dp))
            val chosen = if (!settings.matchPhone) settings.theme else if (light) settings.dayTheme else settings.nightTheme
            Swatches(AppTheme.entries.filter { it.light == light }, chosen, 3, { Triple(it.label, it.bg, it.ink) }, accent = { it.accent }) { to -> onChange { it.pick(to) } }
        }
        Text(stringResource(R.string.theme_detail), Modifier.padding(vertical = 16.dp), style = Type.small, color = Palette.quiet)
    }
}

private const val COFFEE = "https://buymeacoffee.com/Ddunguimran1"

@Composable
fun YouScreen(settings: AppSettings, days: List<ReadingDay>, finished: Int, onChange: ((AppSettings) -> AppSettings) -> Unit, go: (String) -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.you), Modifier.padding(top = 15.dp, bottom = 12.dp).semantics { heading() }, style = Type.title)
        val today = LocalDate.now()
        val week = readingTime(days, Period.WEEK, today)
        val row = streak(days, today.toEpochDay())
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.raised).clickable(role = Role.Button) { go("stats") }.padding(18.dp)) {
            Text(duration(week.total), style = Type.heading)
            val read = stringResource(R.string.last_7_days)
            Text(if (settings.countStreaks && row > 0) read + " · " + pluralStringResource(R.plurals.in_a_row, row, row) else read, Modifier.padding(bottom = 14.dp), style = Type.small, color = Palette.quiet)
            Bars(week.bars)
        }
        SettingRow(stringResource(R.string.finished), Modifier.padding(top = 8.dp), value = finished.toString()) { go("finished") }
        SettingRow(stringResource(R.string.reading_stats)) { go("stats") }
        SettingRow(stringResource(R.string.backup), value = stringResource(if (settings.backupUri == null) R.string.off else R.string.on)) { go("backup") }
        SettingRow(stringResource(R.string.reading_look), value = stringResource(settings.look.font.label)) { go("look") }
        SettingRow(stringResource(R.string.theme), value = stringResource(if (settings.matchPhone) R.string.match_phone else settings.theme.label)) { go("theme") }
        SettingRow(stringResource(R.string.eyes), value = stringResource(if (settings.warmth > 0 || settings.breakEvery > 0) R.string.on else R.string.off)) { go("eyes") }
        SettingRow(stringResource(R.string.widgets)) { go("widgets") }
        SettingRow(stringResource(R.string.taps)) { go("taps") }
        Heading(stringResource(R.string.opens_on), Modifier.padding(top = 20.dp, bottom = 8.dp))
        SegmentedChoice(listOf(false to stringResource(R.string.carousel), true to stringResource(R.string.grid)), settings.opensOnGrid) { on -> onChange { it.copy(opensOnGrid = on) } }
        val links = LocalUriHandler.current
        SettingRow(stringResource(R.string.coffee), Modifier.padding(top = 24.dp), detail = stringResource(R.string.coffee_detail)) { runCatching { links.openUri(COFFEE) } }
        SettingRow(stringResource(R.string.licences), Modifier.padding(bottom = 24.dp)) { go("licences") }
    }

private val TapAction.label
    get() = when (this) {
        TapAction.BACK -> R.string.tap_back
        TapAction.NEXT -> R.string.tap_next
        TapAction.CONTROLS -> R.string.tap_controls
        TapAction.NOTHING -> R.string.tap_nothing
    }

@Composable
fun EyesScreen(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(stringResource(R.string.eyes), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        val page = settings.look.theme
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(page.background)) {
            Text(stringResource(R.string.sample), Modifier.padding(20.dp), style = Type.quote, color = page.ink)
            Box(Modifier.matchParentSize().background(warmTint(settings.warmth, page.light)))
        }
        LabelledSlider(stringResource(R.string.warmth), settings.warmth, 0f..1f, if (settings.warmth == 0f) stringResource(R.string.off) else "${(settings.warmth * 100).roundToInt()}%", steps = 9) { to -> onChange { it.copy(warmth = (to * 10).roundToInt() / 10f) } }
        ToggleRow(stringResource(R.string.warm_evenings), settings.warmEvenings, stringResource(R.string.warm_evenings_detail)) { on -> onChange { it.copy(warmEvenings = on) } }
        Heading(stringResource(R.string.remind_rest), Modifier.padding(top = 24.dp, bottom = 8.dp))
        SegmentedChoice(listOf(0, 20, 40, 60).map { it to if (it == 0) stringResource(R.string.off) else stringResource(R.string.n_min, it) }, settings.breakEvery) { every -> onChange { it.copy(breakEvery = every) } }
        Text(stringResource(R.string.remind_rest_detail), Modifier.padding(vertical = 12.dp), style = Type.small, color = Palette.quiet)
    }
}

@Composable
fun TapsScreen(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(stringResource(R.string.taps), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        val actions = TapAction.entries.map { it to stringResource(it.label) }
        Heading(stringResource(R.string.left_side), Modifier.padding(vertical = 8.dp))
        SegmentedChoice(actions, settings.leftTap) { to -> onChange { it.copy(leftTap = to) } }
        Heading(stringResource(R.string.right_side), Modifier.padding(top = 18.dp, bottom = 8.dp))
        SegmentedChoice(actions, settings.rightTap) { to -> onChange { it.copy(rightTap = to) } }
        Text(stringResource(R.string.middle_detail), Modifier.padding(vertical = 12.dp), style = Type.small, color = Palette.quiet)
        ToggleRow(stringResource(R.string.swipe_notes), settings.swipeUpNotes, stringResource(R.string.swipe_notes_detail)) { on -> onChange { it.copy(swipeUpNotes = on) } }
        ToggleRow(stringResource(R.string.edge_brightness), settings.edgeBrightness) { on -> onChange { it.copy(edgeBrightness = on) } }
        ToggleRow(stringResource(R.string.volume_keys), settings.volumeKeys) { on -> onChange { it.copy(volumeKeys = on) } }
        ToggleRow(stringResource(R.string.keep_awake), settings.keepScreenOn, stringResource(R.string.keep_awake_detail)) { on -> onChange { it.copy(keepScreenOn = on) } }
        ToggleRow(stringResource(R.string.animate_turns), settings.animateTurns) { on -> onChange { it.copy(animateTurns = on) } }
    }
}

/** [message] says how the last save or restore went. */
@Composable
fun BackupScreen(settings: AppSettings, message: String?, onSave: () -> Unit, onRestore: () -> Unit, onStop: () -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(stringResource(R.string.backup), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.backup_detail), Modifier.padding(bottom = 16.dp), color = Palette.quiet)
        if (settings.backupUri != null) Text(
            stringResource(R.string.last_saved, DateUtils.getRelativeTimeSpanString(settings.backedUpAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()),
            Modifier.padding(bottom = 16.dp), style = Type.strong,
        )
        if (message != null) Text(message, Modifier.padding(bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Palette.accent)
        PrimaryButton(stringResource(if (settings.backupUri == null) R.string.save_backup else R.string.save_backup_elsewhere), Modifier.fillMaxWidth(), onSave)
        QuietButton(stringResource(R.string.restore_backup), Modifier.fillMaxWidth().padding(top = 10.dp), onRestore)
        Text(stringResource(R.string.restore_detail), Modifier.padding(vertical = 14.dp), style = Type.small, color = Palette.quiet)
        if (settings.backupUri != null) SettingRow(stringResource(R.string.stop_backup), detail = stringResource(R.string.stop_backup_detail), end = null, onClick = onStop)
    }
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
            listOf("Literata", "Newsreader", "InstrumentSerif", "InstrumentSans", "Figtree").joinToString("\n\n\n") { assets.open("fonts/OFL-$it.txt").bufferedReader().use { file -> file.readText() } }
        }
    }
    BackHeader(stringResource(R.string.licences), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(stringResource(R.string.licences_readium))
        Text(stringResource(R.string.licences_pdf), Modifier.padding(top = 16.dp))
        Text(fonts, Modifier.padding(vertical = 24.dp), style = Type.tiny, color = Palette.quiet)
    }
}
