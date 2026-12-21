package com.bookreader.app.library

import com.bookreader.app.ui.BackHeader
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.PrimaryButton
import com.bookreader.app.ui.ProgressLine
import com.bookreader.app.ui.Type

/** The carousel, with every book waiting below it: swipe up to pull them in, down to put them away. */
@Composable
fun LibraryPages(pages: PagerState, carousel: @Composable () -> Unit, all: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    BackHandler(pages.currentPage == 1) { scope.launch { pages.animateScrollToPage(0) } }
    // A short pull is enough.
    VerticalPager(pages, Modifier.fillMaxSize(), beyondViewportPageCount = 1, flingBehavior = PagerDefaults.flingBehavior(pages, snapPositionalThreshold = 0.15f)) {
        if (it == 0) carousel() else all()
    }
}

/** The Library with its carousel of recent books. */
@Composable
fun LibraryScreen(
    recent: List<Book>,
    total: Int,
    onRead: (Book) -> Unit,
    onDetails: (Book) -> Unit,
    onAll: () -> Unit,
    onSearch: () -> Unit,
    onAdd: () -> Unit,
    /** A genre has its own name at the top and a way back; the whole library has neither. */
    genre: String? = null,
    onBack: () -> Unit = {},
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val room = maxHeight
    val words = 300.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = room), Arrangement.SpaceBetween) {
        if (genre != null) BackHeader(genre, onBack)
        else Row(Modifier.padding(start = 20.dp, end = 10.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.library), Modifier.weight(1f).semantics { heading() }, style = Type.strong.copy(fontSize = Type.quote.fontSize))
            GlyphButton(Glyph.SEARCH, stringResource(R.string.search_library), onClick = onSearch)
            // Named, not just a plus: the plus alone was missed.
            Row(
                Modifier.padding(horizontal = 10.dp).clip(CircleShape).background(Palette.control).clickable(role = Role.Button, onClick = onAdd).heightIn(min = 48.dp).padding(start = 12.dp, end = 16.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                Glyph(Glyph.PLUS, null, size = 18.dp)
                Text(stringResource(R.string.add_books), style = Type.small)
            }
        }

        val context = LocalContext.current
        var shelf by remember { mutableStateOf<List<CarouselBook>>(emptyList()) }
        LaunchedEffect(recent) { shelf = recent.map { CarouselBook(it.id, it.title, it.shownPercent, loadCover(context.applicationContext, it)) } }
        // Starts at the book being read, and goes back to it whenever a different one takes the lead.
        var chosen by remember(recent.first().id) { mutableLongStateOf(recent.first().id) }
        val index = recent.indexOfFirst { it.id == chosen }.coerceAtLeast(0)
        val book = recent[index]

        Carousel(
            shelf, shelf.indexOfFirst { it.id == book.id }.coerceAtLeast(0),
            onSelect = { chosen = it },
            onOpen = { id -> recent.firstOrNull { it.id == id }?.let { if (it.missing) onDetails(it) else onRead(it) } },
            modifier = Modifier.fillMaxWidth().height((room - 52.dp - words).coerceAtLeast(240.dp)),
        )

        Column(Modifier.padding(horizontal = 20.dp)) {
            Box(contentAlignment = Alignment.BottomStart) {
                // Unseen, it always holds room for an author and two lines, so the carousel stays put whatever the book is called.
                Column(Modifier.alpha(0f).clearAndSetSemantics {}) {
                    Text("", style = Type.small)
                    Text("", style = Type.hero, minLines = 2)
                }
                Column {
                    if (book.author != null) Text(book.author, style = Type.small, color = Palette.quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(book.title, style = Type.hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.padding(top = 10.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                ProgressLine(book.percent, Modifier.weight(1f))
                Text(book.progressWords(), style = Type.small, color = Palette.quiet)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                val label = if (book.openedAt == null) R.string.start_reading else R.string.continue_reading
                if (book.missing) PrimaryButton(stringResource(R.string.find_file), Modifier.weight(1f)) { onDetails(book) }
                else PrimaryButton(stringResource(label), Modifier.weight(1f)) { onRead(book) }
                if (recent.size > 1) {
                    fun move(by: Int) { chosen = recent[if (goesRound(recent.size)) (index + by).mod(recent.size) else (index + by).coerceIn(recent.indices)].id }
                    GlyphButton(Glyph.BACK, stringResource(R.string.previous_book), ground = Palette.control) { move(-1) }
                    GlyphButton(Glyph.FORWARD, stringResource(R.string.next_book), ground = Palette.control) { move(1) }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).clickable(role = Role.Button, onClick = onAll).heightIn(min = 52.dp),
                Arrangement.Center, Alignment.CenterVertically,
            ) {
                Glyph(Glyph.UP, null, size = 16.dp, tint = Palette.quiet)
                Text(pluralStringResource(R.plurals.all_n_books, total, total), Modifier.padding(start = 8.dp), style = Type.small, color = Palette.quiet)
            }
        }
    }
}
