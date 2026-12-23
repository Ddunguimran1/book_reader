package com.bookreader.app.you

import com.bookreader.app.ui.PrimaryButton
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.Book
import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay
import com.bookreader.app.library.Cover
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Heading
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.Type
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun awardName(award: Award) = pluralStringResource(award.measure.words, award.goal, award.goal)

/** A ring that fills as the goal comes nearer, and a full disc once it is reached. */
@Composable
fun Medal(progress: Progress, modifier: Modifier = Modifier) = Column(modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val name = awardName(progress.award)
    val said = if (progress.earned) stringResource(R.string.award_earned, name) else stringResource(R.string.award_progress, name, progress.now, progress.award.goal)
    Box(Modifier.size(68.dp).clearAndSetSemantics { contentDescription = said }, Alignment.Center) {
        val accent = Palette.accent
        val track = Palette.line
        Canvas(Modifier.size(68.dp)) {
            val w = 5.dp.toPx()
            if (progress.earned) drawCircle(accent)
            else {
                drawCircle(track, style = Stroke(w))
                drawArc(accent, -90f, 360f * progress.now / progress.award.goal, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Text(progress.award.goal.toString(), style = Type.heading, color = if (progress.earned) Palette.onAccent else Palette.quiet)
    }
    Text(name, Modifier.padding(top = 6.dp), style = Type.tiny, color = if (progress.earned) Palette.ink else Palette.quiet, textAlign = TextAlign.Center, maxLines = 2)
}

private fun Long.date(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

/** Every finished book by year, and the awards reading has earned. [books] holds removed books too: finishing them still counts. */
@Composable
fun FinishedScreen(books: List<Book>, days: List<ReadingDay>, notes: List<Note>, onBook: (Book) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    val finished = remember(books) { books.filter { it.finishedAt != null }.sortedByDescending { it.finishedAt } }
    val progress = remember(books, days, notes) { awards(books, days, notes).sortedByDescending { it.earned } }
    val time = remember(days) { days.groupBy { it.bookId }.mapValues { (_, own) -> own.sumOf { it.millis } } }
    val year = LocalDate.now().year
    BackHeader(stringResource(R.string.finished), onBack)
    LazyColumn(Modifier.padding(horizontal = 20.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Figure(finished.size, pluralStringResource(R.plurals.books_finished, finished.size), Modifier.weight(1f))
                Figure(finished.count { it.finishedAt!!.date().year == year }, stringResource(R.string.this_year), Modifier.weight(1f))
                Figure(progress.count { it.earned }, stringResource(R.string.awards), Modifier.weight(1f))
            }
            Heading(stringResource(R.string.awards), Modifier.padding(top = 20.dp, bottom = 12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                progress.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        row.forEach { Medal(it) }
                        repeat(3 - row.size) { Spacer(Modifier.width(96.dp)) }
                    }
                }
            }
            if (finished.isEmpty()) Text(stringResource(R.string.finished_none), Modifier.padding(vertical = 28.dp), color = Palette.quiet)
        }
        finished.groupBy { it.finishedAt!!.date().year }.forEach { (inYear, here) ->
            item(key = "year $inYear") { Heading("$inYear", Modifier.padding(top = 28.dp, bottom = 4.dp)) }
            items(here, { it.id }) { book ->
                val on = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(book.finishedAt!!.date())
                val spent = time[book.id]?.takeIf { it >= 60_000 }?.let { duration(it) }
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !book.removed, role = Role.Button) { onBook(book) }.heightIn(min = 76.dp).padding(vertical = 8.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Cover(book, Modifier.width(40.dp), 4.dp)
                    Column(Modifier.weight(1f)) {
                        Text(book.title, style = Type.strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(on, spent).joinToString(" · "), style = Type.small, color = Palette.quiet)
                    }
                }
                HorizontalDivider(color = Palette.line)
            }
        }
        item { Spacer(Modifier.heightIn(min = 24.dp)) }
    }
}

@Composable
private fun Figure(number: Int, label: String, modifier: Modifier) = Column(modifier.semantics(mergeDescendants = true) {}) {
    Text(number.toString(), style = Type.title)
    Text(label, style = Type.small, color = Palette.quiet)
}

/** Shown over the last page when a book is finished for the first time. [count] counts it too. */
@Composable
fun FinishedCard(title: String, count: Int, onClose: () -> Unit) = Box(
    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClickLabel = stringResource(R.string.close), onClick = onClose),
    Alignment.Center,
) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(
        Modifier.padding(28.dp).widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Palette.raised)
            .clickable(enabled = false) {}.padding(horizontal = 26.dp, vertical = 30.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val award = awardFor(count)
        if (award != null) Medal(Progress(award, count), Modifier.padding(bottom = 18.dp))
        Text(stringResource(R.string.finished_it), style = Type.title, textAlign = TextAlign.Center)
        Text(title, Modifier.padding(top = 8.dp), style = Type.quote, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(pluralStringResource(R.plurals.finished_count, count, count), Modifier.padding(top = 14.dp, bottom = 24.dp), style = Type.small, color = Palette.quiet, textAlign = TextAlign.Center)
        PrimaryButton(stringResource(R.string.done), Modifier.fillMaxWidth(), onClose)
    }
}
