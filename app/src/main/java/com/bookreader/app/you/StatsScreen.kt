package com.bookreader.app.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.data.AppSettings
import com.bookreader.app.data.Book
import com.bookreader.app.data.ReadingDay
import com.bookreader.app.notes.streak
import com.bookreader.app.ui.BackHeader
import com.bookreader.app.ui.Heading
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.ProgressLine
import com.bookreader.app.ui.SegmentedChoice
import com.bookreader.app.ui.ToggleRow
import com.bookreader.app.ui.Type
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun duration(millis: Long): String {
    val minutes = (millis / 60_000).toInt()
    return if (minutes < 60) stringResource(R.string.n_min, minutes) else stringResource(R.string.n_h_min, minutes / 60, minutes % 60)
}

/** Each bar is read out with its day and time. */
@Composable
fun Bars(bars: List<Bar>, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(if (bars.size > 12) 2.dp else 8.dp)) {
    val most = bars.maxOf { it.millis }.coerceAtLeast(1)
    val today = LocalDate.now()
    val locale = Locale.getDefault()
    bars.forEachIndexed { i, bar ->
        val label = when {
            bars.size == 12 -> bar.from.month.getDisplayName(TextStyle.NARROW, locale)
            bars.size == 7 -> if (bar.from == today) stringResource(R.string.today) else bar.from.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            else -> ""
        }
        val name = if (bars.size == 12) bar.from.month.getDisplayName(TextStyle.FULL, locale) else "${bar.from.dayOfMonth} ${bar.from.month.getDisplayName(TextStyle.FULL, locale)}"
        val spoken = "$name, ${duration(bar.millis)}"
        Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(96.dp), Alignment.BottomCenter) {
                // An empty day keeps a thin line, so the days still read as a row.
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 3.dp).fillMaxHeight(bar.millis / most.toFloat()).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (i == bars.lastIndex) Palette.accent else if (bar.millis > 0) Palette.quiet else Palette.control),
                )
            }
            if (label.isNotEmpty()) Text(label, Modifier.padding(top = 6.dp), style = Type.tiny, color = Palette.quiet, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
        }
    }
}

@Composable
fun StatsScreen(days: List<ReadingDay>, books: List<Book>, settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit) = Column(Modifier.fillMaxSize()) {
    var period by rememberSaveable { mutableStateOf(Period.WEEK) }
    val today = LocalDate.now()
    val time = readingTime(days, period, today)
    BackHeader(stringResource(R.string.reading_stats), onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        SegmentedChoice(listOf(Period.WEEK to stringResource(R.string.week), Period.MONTH to stringResource(R.string.month), Period.YEAR to stringResource(R.string.year)), period) { period = it }
        Text(duration(time.total), Modifier.padding(top = 20.dp), style = Type.title)
        Text(stringResource(if (time.total == 0L) R.string.nothing_read else R.string.about_a_day, duration(time.perDay)), color = Palette.quiet)
        Bars(time.bars, Modifier.padding(vertical = 18.dp))
        if (period == Period.MONTH) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(stringResource(R.string.days_ago_30), style = Type.tiny, color = Palette.quiet)
            Text(stringResource(R.string.today), style = Type.tiny, color = Palette.quiet)
        }
        if (time.byBook.isNotEmpty()) Heading(stringResource(R.string.where_time_went), Modifier.padding(top = 14.dp))
        time.byBook.take(10).forEach { (id, millis) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(books.firstOrNull { it.id == id }?.title.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(duration(millis), color = Palette.quiet)
                }
                ProgressLine(millis / time.byBook[0].second.toDouble(), Modifier.fillMaxWidth())
            }
        }
        val finished = books.count { book -> book.finishedAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).year == today.year } == true }
        Row(Modifier.padding(vertical = 18.dp), Arrangement.spacedBy(12.dp)) {
            val row = streak(days, today.toEpochDay())
            if (settings.countStreaks) Tile(pluralStringResource(R.plurals.n_days, row, row), stringResource(R.string.current_streak), Modifier.weight(1f))
            Tile(pluralStringResource(R.plurals.n_books, finished, finished), stringResource(R.string.finished_in, today.year.toString()), Modifier.weight(1f))
        }
        ToggleRow(stringResource(R.string.count_streaks), settings.countStreaks) { on -> onChange { it.copy(countStreaks = on) } }
        Text(stringResource(R.string.stats_private), Modifier.padding(vertical = 18.dp), style = Type.tiny, color = Palette.quiet)
    }
}

@Composable
private fun Tile(value: String, label: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Palette.raised).semantics(mergeDescendants = true) {}.padding(16.dp)) {
        Text(value, style = Type.heading)
        Text(label, style = Type.small, color = Palette.quiet)
    }
