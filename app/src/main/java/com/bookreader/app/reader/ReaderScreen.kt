package com.bookreader.app.reader

import com.bookreader.app.you.FinishedCard
import com.bookreader.app.ui.ProgressLine
import com.bookreader.app.data.BookFormat
import org.readium.r2.navigator.Decoration
import com.bookreader.app.notes.paint
import com.bookreader.app.data.TapAction
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.fragment.compose.AndroidFragment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookreader.app.R
import com.bookreader.app.data.Look
import com.bookreader.app.library.shownPercent
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PlainSlider
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.QuietButton
import com.bookreader.app.ui.SegmentedChoice
import com.bookreader.app.ui.Type
import com.bookreader.app.ui.keepTouches
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(vm: ReaderViewModel, activity: ReaderActivity) {
    val state by vm.state.collectAsStateWithLifecycle()
    val look by vm.look.collectAsStateWithLifecycle()
    val leaving by activity.leaving.collectAsStateWithLifecycle()
    BackHandler { if (!vm.back()) activity.finish() }

    val gestures = Modifier.pageGestures(
        // A page that scrolls keeps its own swipes; there only the strip at the bottom opens the notes.
        swipes = { fromBottom ->
            vm.app.value?.swipeUpNotes != false && vm.panel.value == Panel.NONE && !vm.selecting.value && vm.state.value is ReaderState.Ready &&
                (vm.look.value?.let { if (vm.engine is PdfEngine) it.pagesScroll else it.scroll } != true && (vm.engine as? PdfEngine)?.zoomed != true || fromBottom < 56.dp.toPx())
        },
        slides = { vm.app.value?.edgeBrightness == true && vm.panel.value == Panel.NONE && !vm.selecting.value },
        onSwipeUp = { vm.show(Panel.NOTES) }, onSlide = activity::brighten, onSlideEnd = activity::keepBrightness,
    )
    Box(Modifier.fillMaxSize().background(look?.theme?.background ?: Palette.bg).then(gestures)) {
        when (val now = state) {
            ReaderState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            ReaderState.Failed -> CannotOpen(activity::finish)
            is ReaderState.Ready -> {
                look?.let {
                    when (val open = now.open) {
                        is EpubBook -> EpubPages(vm, activity, open, it)
                        is PdfBook -> {
                            val engine = remember(open) { PdfEngine(open, vm.place.value?.position ?: now.book.position, now.book.percent) }
                            LaunchedEffect(engine) { vm.attach(engine) }
                            val app by vm.app.collectAsStateWithLifecycle()
                            val panel by vm.panel.collectAsStateWithLifecycle()
                            PdfPages(engine, it.pagesScroll, app?.animateTurns != false, panel == Panel.NONE, app?.leftTap ?: TapAction.BACK, app?.rightTap ?: TapAction.NEXT, vm::toggleControls)
                        }
                    }
                }
                ReaderPanels(vm, now, activity::finish)
                val selecting by vm.selecting.collectAsStateWithLifecycle()
                if (selecting) SelectionBar(vm, Modifier.align(Alignment.BottomCenter), activity::picked, activity, activity::letGo)
                val done by vm.finishedNow.collectAsStateWithLifecycle()
                done?.let { count -> FinishedCard(now.book.title, count) { vm.finishedNow.value = null } }
                val footnote by vm.footnote.collectAsStateWithLifecycle()
                footnote?.let { note ->
                    BackHandler { vm.footnote.value = null }
                    FootnoteSheet(note) { vm.footnote.value = null }
                }
            }
        }
    }

    val settings by vm.app.collectAsStateWithLifecycle()
    settings?.let { EyeComfort(it, look?.theme?.light != false) }

    leaving?.let { address ->
        AlertDialog(
            onDismissRequest = { activity.leaving.value = null },
            title = { Text(stringResource(R.string.leave_title)) },
            text = { Text(address) },
            confirmButton = {
                TextButton({
                    activity.leaving.value = null
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (_: ActivityNotFoundException) { // no app can open it, so stay on the page
                    }
                }) { Text(stringResource(R.string.leave_open)) }
            },
            dismissButton = { TextButton({ activity.leaving.value = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun CannotOpen(onBack: () -> Unit) = Column(Modifier.fillMaxSize().background(Palette.bg).padding(28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Text(stringResource(R.string.cannot_open), Modifier.semantics { heading() }, style = Type.title, textAlign = TextAlign.Center)
    Text(stringResource(R.string.cannot_open_detail), Modifier.padding(vertical = 20.dp), color = Palette.quiet, textAlign = TextAlign.Center)
    PrimaryButton(stringResource(R.string.back_to_library), Modifier.fillMaxWidth(), onBack)
}

@OptIn(ExperimentalReadiumApi::class)
@Composable
private fun EpubPages(vm: ReaderViewModel, activity: ReaderActivity, book: EpubBook, look: Look) {
    val place by vm.place.collectAsStateWithLifecycle()
    val minutes by vm.minutesLeft.collectAsStateWithLifecycle()
    var ready by remember(book) { mutableStateOf(false) }
    var pages by remember(book) { mutableStateOf<EpubNavigatorFragment?>(null) }
    LaunchedEffect(book) {
        val at = vm.place.value
        val saved = (vm.state.value as ReaderState.Ready).book
        activity.prepare(book, if (at != null) parseLocator(at.position) else book.resume(saved.position, saved.percent), look)
        ready = true
    }
    // Fixed room around the page, so showing the controls never moves the words.
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
        Box(Modifier.weight(1f).fillMaxWidth().testTag("epub")) {
            if (ready) AndroidFragment<EpubNavigatorFragment>(Modifier.fillMaxSize()) { pages = it; activity.attach(it, book) }
            val shown by activity.pageShown.collectAsStateWithLifecycle()
            if (!shown) CircularProgressIndicator(Modifier.align(Alignment.Center), color = look.theme.ink.copy(alpha = 0.72f))
        }
        val label = stringResource(R.string.show_controls)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = label, role = Role.Button) { vm.toggleControls() }.padding(start = 28.dp, end = 28.dp, bottom = 8.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            val quiet = look.theme.ink.copy(alpha = 0.72f)
            Text(place?.chapter.orEmpty(), Modifier.weight(1f), style = Type.tiny, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (place != null) Text(if (minutes == 0) "" else pluralStringResource(R.plurals.minutes_left, minutes, minutes), style = Type.tiny, color = quiet)
        }
    }
    LaunchedEffect(pages, look) { pages?.submitPreferences(look.toEpubPreferences()) }
    val notes by vm.notes.collectAsStateWithLifecycle()
    LaunchedEffect(pages, notes) {
        pages?.applyDecorations(
            notes.filter { it.quote != null }.mapNotNull { note -> parseLocator(note.position)?.let { Decoration(note.id.toString(), it, Decoration.Style.Highlight(note.color.paint.toArgb())) } },
            HIGHLIGHTS,
        )
    }
}

/** Everything that can lie over the page. */
@Composable
fun ReaderPanels(vm: ReaderViewModel, ready: ReaderState.Ready, onLeave: () -> Unit) {
    val panel by vm.panel.collectAsStateWithLifecycle()
    AnimatedVisibility(panel == Panel.CONTROLS, enter = fadeIn(), exit = fadeOut()) { Controls(vm, ready, onLeave) }
    when (panel) {
        Panel.NONE, Panel.CONTROLS -> {}
        Panel.CONTENTS -> ContentsScreen(vm, ready.open)
        Panel.SEARCH -> BookSearchScreen(vm)
        Panel.LOOK -> LookSheet(vm)
        Panel.MORE -> MoreSheet(vm)
        Panel.NOTES -> {}
        Panel.NOTE -> NoteSheet(vm)
    }
    AnimatedVisibility(panel == Panel.NOTES, enter = slideInVertically { it / 2 } + fadeIn(), exit = fadeOut(tween(90))) { BookNotesSheet(vm, ready.open is PdfBook) }
}

@Composable
private fun Controls(vm: ReaderViewModel, ready: ReaderState.Ready, onLeave: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val place by vm.place.collectAsStateWithLifecycle()
    val marked by vm.isBookmarked.collectAsStateWithLifecycle()
    val minutes by vm.minutesLeft.collectAsStateWithLifecycle()
    val look by vm.look.collectAsStateWithLifecycle()
    val pdf = ready.open as? PdfBook
    val percent = ((place?.percent ?: 0.0) * 100).roundToInt()
    val where = if (pdf != null) stringResource(R.string.page_of, (place?.position?.toIntOrNull() ?: 0) + 1, pdf.pageCount) else place?.chapter ?: ready.book.title

    Row(Modifier.fillMaxWidth().keepTouches().background(Palette.raised).statusBarsPadding().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton(Glyph.BACK, stringResource(R.string.back_to_library), onClick = onLeave)
        Column(Modifier.weight(1f)) {
            Text(ready.book.title, Modifier.semantics { heading() }, style = Type.strong, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ready.book.author?.let { Text(it, style = Type.tiny, color = Palette.quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        val label = stringResource(R.string.bookmark_label, where, percent)
        GlyphButton(if (marked) Glyph.MARKED else Glyph.MARK, stringResource(if (marked) R.string.remove_bookmark else R.string.add_bookmark), tint = if (marked) Palette.accent else Palette.ink) {
            vm.toggleBookmark(if (pdf != null) where else label)
        }
    }

    Column(
        Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().keepTouches().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(Palette.raised).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(where, Modifier.weight(1f), style = Type.small, color = Palette.quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (pdf != null || minutes == 0) stringResource(R.string.percent_read, percent) else pluralStringResource(R.plurals.minutes_left_chapter, minutes, minutes),
                style = Type.small, color = Palette.quiet,
            )
        }
        var held by remember { mutableStateOf(false) }
        var to by remember { mutableFloatStateOf(0f) }
        PlainSlider(
            stringResource(R.string.position), if (held) to else (place?.percent ?: 0.0).toFloat(), 0f..1f,
            onDone = { held = false; vm.jumpToPercent(to.toDouble()) },
        ) { held = true; to = it }
        val from by vm.cameFrom.collectAsStateWithLifecycle()
        from?.takeIf { it.position != place?.position }?.let {
            val percentThen = (it.percent * 100).roundToInt()
            QuietButton(
                if (pdf != null) stringResource(R.string.go_back_page, (it.position.toIntOrNull() ?: 0) + 1) else stringResource(R.string.go_back_percent, percentThen),
                Modifier.fillMaxWidth().padding(bottom = 6.dp), vm::goBack,
            )
        }
        if (ready.book.format == BookFormat.PDF) {
            val making by vm.making.collectAsStateWithLifecycle()
            // Null stands for the text version.
            SegmentedChoice(
                listOf(false to stringResource(R.string.turn_pages), true to stringResource(R.string.scroll), null to stringResource(R.string.as_text)),
                if (pdf == null) null else look?.pagesScroll == true, Modifier.padding(vertical = 6.dp),
            ) { choice -> if (choice == null) vm.showText() else { vm.setPdfScroll(choice); vm.showPages() } }
            making?.let {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Text(
                            when {
                                it.failed -> stringResource(R.string.no_text)
                                it.total == 0 -> stringResource(R.string.reading_words)
                                else -> stringResource(R.string.reading_words_n, it.done + 1, it.total)
                            },
                            style = Type.small, color = Palette.quiet,
                        )
                        if (!it.failed) ProgressLine(if (it.total == 0) 0.0 else it.done / it.total.toDouble(), Modifier.fillMaxWidth())
                    }
                    GlyphButton(Glyph.CLOSE, stringResource(if (it.failed) R.string.close else R.string.stop), onClick = vm::stopMaking)
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val tool: @Composable (Glyph, Int, Panel) -> Unit = { glyph, name, panel ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { vm.show(panel) }.heightIn(min = 56.dp).padding(4.dp),
                    Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Glyph(glyph, null)
                    Text(stringResource(name), style = Type.tiny, textAlign = TextAlign.Center)
                }
            }
            tool(Glyph.LIST, if (pdf != null) R.string.bookmarks else R.string.contents, Panel.CONTENTS)
            if (ready.open.canSearch) tool(Glyph.SEARCH, R.string.search, Panel.SEARCH)
            tool(Glyph.NOTE, R.string.notes, Panel.NOTES)
            if (pdf == null) tool(Glyph.TYPE, R.string.look, Panel.LOOK)
        }
    }
}
