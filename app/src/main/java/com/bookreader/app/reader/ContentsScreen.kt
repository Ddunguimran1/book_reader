package com.bookreader.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookreader.app.R
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.GlyphButton
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.SearchField
import com.bookreader.app.ui.SegmentedChoice
import com.bookreader.app.ui.Type
import com.bookreader.app.ui.keepTouches

@Composable
fun ContentsScreen(vm: ReaderViewModel, book: OpenBook) = Column(Modifier.fillMaxSize().keepTouches().background(Palette.bg).safeDrawingPadding()) {
    val place by vm.place.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    var marks by remember { mutableStateOf(book.chapters.isEmpty()) }
    BackHeader(stringResource(if (book.chapters.isEmpty()) R.string.bookmarks else R.string.contents), { vm.back() })
    if (book.chapters.isNotEmpty()) {
        SegmentedChoice(listOf(false to stringResource(R.string.chapters), true to stringResource(R.string.bookmarks)), marks, Modifier.padding(horizontal = 20.dp)) { marks = it }
    }
    if (marks) {
        if (bookmarks.isEmpty()) Text(stringResource(R.string.no_bookmarks), Modifier.padding(20.dp), color = Palette.quiet)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            items(bookmarks, key = { it.id }) { mark ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(role = Role.Button) { vm.jump(mark.position, mark.percent) }.heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(mark.label, Modifier.padding(vertical = 8.dp))
                    }
                    GlyphButton(Glyph.TRASH, stringResource(R.string.remove_bookmark), tint = Palette.quiet) { vm.deleteBookmark(mark) }
                }
                HorizontalDivider(color = Palette.line)
            }
        }
    } else {
        val here = place?.chapterNumber ?: -1
        val list = rememberLazyListState((here - 3).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), list) {
            itemsIndexed(book.chapters) { i, chapter ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { vm.jump(chapter.position) }.semantics { selected = i == here }
                        .heightIn(min = 58.dp).padding(start = (chapter.depth.coerceAtMost(4) * 18).dp, top = 8.dp, bottom = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Text(chapter.title, Modifier.weight(1f), style = if (i == here) Type.strong else Type.body, color = if (i == here) Palette.accent else if (i < here) Palette.quiet else Palette.ink)
                    if (i == here) Text(stringResource(R.string.you_are_here), style = Type.tiny, color = Palette.accent)
                }
                HorizontalDivider(color = Palette.line)
            }
        }
    }
}

@Composable
fun BookSearchScreen(vm: ReaderViewModel) = Column(Modifier.fillMaxSize().keepTouches().background(Palette.bg).safeDrawingPadding()) {
    val search by vm.search.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf(search.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    Row(Modifier.padding(start = 6.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton(Glyph.BACK, stringResource(R.string.back)) { vm.back() }
        SearchField(stringResource(R.string.search_book), query, Modifier.weight(1f).focusRequester(focus)) { query = it; vm.search(it) }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val count = search.matches.size
        val words = when {
            search.query.isBlank() -> ""
            search.more -> stringResource(R.string.first_matches, count)
            count == 0 && search.running -> stringResource(R.string.searching)
            count == 0 -> stringResource(R.string.no_matches)
            else -> pluralStringResource(R.plurals.matches, count, count)
        }
        Text(words, Modifier.weight(1f), style = Type.small, color = Palette.quiet)
        if (search.running) CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        items(search.matches) { match ->
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { vm.jump(match.position) }.padding(vertical = 14.dp)) {
                Text(
                    buildAnnotatedString {
                        append(match.before)
                        withStyle(SpanStyle(background = Palette.accent.copy(alpha = 0.4f))) { append(match.hit) }
                        append(match.after)
                    },
                    style = Type.quote,
                )
                val where = match.chapter ?: match.position.toIntOrNull()?.let { stringResource(R.string.page_n, it + 1) }
                if (where != null) Text(where, Modifier.padding(top = 4.dp), style = Type.tiny, color = Palette.quiet)
            }
            HorizontalDivider(color = Palette.line)
        }
    }
}
