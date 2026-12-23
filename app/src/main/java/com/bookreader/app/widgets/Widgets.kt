package com.bookreader.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.TaskStackBuilder
import androidx.core.content.res.ResourcesCompat
import com.bookreader.app.App
import com.bookreader.app.MainActivity
import com.bookreader.app.R
import com.bookreader.app.app
import com.bookreader.app.data.Book
import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay
import com.bookreader.app.library.loadCover
import com.bookreader.app.library.shownPercent
import com.bookreader.app.notes.paint
import com.bookreader.app.notes.streak
import com.bookreader.app.reader.ReaderActivity
import com.bookreader.app.ui.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** What the widgets show. Read afresh each time, so they never disagree with the app. */
data class WidgetFacts(val book: Book?, val days: List<ReadingDay>, val notes: List<Note>, val titles: Map<Long, String>, val theme: AppTheme, val countStreaks: Boolean, val today: LocalDate)

enum class Widget(val provider: Class<out AppWidgetProvider>, val title: Int, val detail: Int) {
    CONTINUE(ContinueWidget::class.java, R.string.widget_continue, R.string.widget_continue_detail),
    STREAK(StreakWidget::class.java, R.string.widget_streak, R.string.widget_streak_detail),
    HIGHLIGHT(HighlightWidget::class.java, R.string.widget_highlight, R.string.widget_highlight_detail),
}

class ContinueWidget : BookWidget()
class StreakWidget : BookWidget()
class HighlightWidget : BookWidget()

/** Android asks when one is placed and every few hours, which is what brings the new day in. */
abstract class BookWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val waiting = goAsync()
        context.app.scope.launch { try { drawWidgets(context.app) } finally { waiting.finish() } }
    }
}

/** Follows every change while the app runs. */
suspend fun App.keepWidgetsFresh() {
    combine(books.recent(1), books.days(), books.notes(), settings.flow) { recent, days, notes, settings ->
        listOf(recent, days, notes, settings.theme, settings.countStreaks)
    }.distinctUntilChanged().conflate().collect { drawWidgets(this); delay(1000) }
}

suspend fun widgetFacts(app: App): WidgetFacts {
    val settings = app.settings.flow.first()
    // Only a book that has been opened and can still be read is worth going on with.
    val book = app.books.recent(20).first().firstOrNull { it.openedAt != null && !it.missing && it.shownPercent < 100 }
    val here = app.books.all().first().filter { !it.missing }.associate { it.id to it.title }
    return WidgetFacts(book, app.books.days().first(), app.books.notes().first().filter { it.quote != null && it.bookId in here }, here, settings.theme, settings.countStreaks, LocalDate.now())
}

suspend fun drawWidgets(app: App) {
    val manager = AppWidgetManager.getInstance(app) ?: return
    val placed = Widget.entries.associateWith { manager.getAppWidgetIds(ComponentName(app, it.provider)) }.filterValues { it.isNotEmpty() }
    if (placed.isEmpty()) return
    val facts = widgetFacts(app)
    placed.forEach { (widget, ids) -> manager.updateAppWidget(ids, widget.views(app, facts)) }
}

suspend fun Widget.views(context: Context, facts: WidgetFacts): RemoteViews = when (this) {
    Widget.CONTINUE -> continueViews(context, facts)
    Widget.STREAK -> streakViews(context, facts)
    Widget.HIGHLIGHT -> highlightViews(context, facts)
}

private fun views(context: Context, layout: Int, theme: AppTheme) = RemoteViews(context.packageName, layout).apply { setInt(R.id.ground, "setColorFilter", theme.raised.toArgb()) }

/** The library waits underneath, so Back works as it does anywhere else in the app. */
private fun open(context: Context, code: Int, reader: Intent?): PendingIntent = TaskStackBuilder.create(context).apply {
    addNextIntent(Intent(context, MainActivity::class.java))
    if (reader != null) addNextIntent(reader)
}.getPendingIntent(code, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)!!

private suspend fun continueViews(context: Context, facts: WidgetFacts) = views(context, R.layout.widget_continue, facts.theme).apply {
    val book = facts.book
    setTextColor(R.id.title, facts.theme.ink.toArgb())
    setTextColor(R.id.author, facts.theme.quiet.toArgb())
    setTextColor(R.id.percent, facts.theme.quiet.toArgb())
    setViewVisibility(R.id.cover, if (book == null) android.view.View.GONE else android.view.View.VISIBLE)
    setViewVisibility(R.id.progress, if (book == null) android.view.View.GONE else android.view.View.VISIBLE)
    setTextViewText(R.id.title, book?.title ?: context.getString(R.string.widget_no_book))
    setTextViewText(R.id.author, book?.author.orEmpty())
    setViewVisibility(R.id.author, if (book?.author == null) android.view.View.GONE else android.view.View.VISIBLE)
    setTextViewText(R.id.percent, book?.let { context.getString(R.string.percent_read, it.shownPercent) }.orEmpty())
    if (book != null) {
        setImageViewBitmap(R.id.cover, Bitmap.createScaledBitmap(loadCover(context.applicationContext, book).asAndroidBitmap(), 240, 360, true))
        setImageViewBitmap(R.id.progress, line(book.percent.toFloat(), facts.theme))
    }
    setOnClickPendingIntent(R.id.root, open(context, 1, book?.let { ReaderActivity.intent(context, it.id) }))
}

private fun streakViews(context: Context, facts: WidgetFacts) = views(context, R.layout.widget_streak, facts.theme).apply {
    val today = facts.today.toEpochDay()
    val row = streak(facts.days, today)
    val minutes = (facts.days.filter { it.day == today }.sumOf { it.millis } / 60_000).toInt()
    val counting = facts.countStreaks
    setTextColor(R.id.number, facts.theme.accent.toArgb())
    setTextColor(R.id.words, facts.theme.ink.toArgb())
    setTextColor(R.id.minutes, facts.theme.quiet.toArgb())
    setTextViewText(R.id.number, (if (counting) row else minutes).toString())
    setTextViewText(R.id.words, if (counting) context.resources.getQuantityString(R.plurals.widget_in_a_row, row) else context.getString(R.string.widget_minutes_today))
    setTextViewText(R.id.minutes, when {
        !counting -> ""
        minutes > 0 -> context.getString(R.string.widget_n_today, minutes)
        row > 0 -> context.getString(R.string.widget_keep_going)
        else -> context.getString(R.string.widget_begin)
    })
    setImageViewBitmap(R.id.week, week(context, facts))
    setOnClickPendingIntent(R.id.root, open(context, 2, facts.book?.let { ReaderActivity.intent(context, it.id) }))
}

private fun highlightViews(context: Context, facts: WidgetFacts) = views(context, R.layout.widget_highlight, facts.theme).apply {
    // A different one each day, the same one all day.
    val note = facts.notes.sortedBy { it.createdAt }.let { if (it.isEmpty()) null else it[facts.today.toEpochDay().mod(it.size)] }
    setTextColor(R.id.quote, facts.theme.ink.toArgb())
    setTextColor(R.id.source, facts.theme.quiet.toArgb())
    setInt(R.id.stripe, "setBackgroundColor", (note?.color?.paint ?: facts.theme.accent).toArgb())
    setTextViewText(R.id.quote, note?.quote?.trim() ?: context.getString(R.string.widget_no_highlight))
    setTextViewText(R.id.source, note?.let { facts.titles[it.bookId] }.orEmpty())
    setOnClickPendingIntent(R.id.root, open(context, 3, note?.let { ReaderActivity.intent(context, it) }))
}

private fun line(percent: Float, theme: AppTheme): Bitmap = Bitmap.createBitmap(600, 12, Bitmap.Config.ARGB_8888).also {
    val canvas = Canvas(it)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.chosen.toArgb().let { chosen -> if (theme.light) theme.control.toArgb() else chosen } }
    canvas.drawRoundRect(0f, 0f, 600f, 12f, 6f, 6f, paint)
    paint.color = theme.accent.toArgb()
    canvas.drawRoundRect(0f, 0f, 600f * percent.coerceIn(0.02f, 1f), 12f, 6f, 6f, paint)
}

/** The last seven days, today last: a full circle for a day with reading in it. */
private fun week(context: Context, facts: WidgetFacts): Bitmap = Bitmap.createBitmap(560, 120, Bitmap.Config.ARGB_8888).also { bitmap ->
    val canvas = Canvas(bitmap)
    val read = facts.days.filter { it.millis > 0 }.mapTo(HashSet()) { it.day }
    val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; textAlign = Paint.Align.CENTER; color = facts.theme.quiet.toArgb(); typeface = ResourcesCompat.getFont(context, R.font.instrument_sans) }
    for (i in 0..6) {
        val day = facts.today.minusDays(6L - i)
        val x = 40f + i * 80
        val full = day.toEpochDay() in read
        dot.style = if (full) Paint.Style.FILL else Paint.Style.STROKE
        dot.strokeWidth = 5f
        dot.color = (if (full || i == 6) facts.theme.accent else facts.theme.chosen).toArgb()
        canvas.drawCircle(x, 32f, if (full) 26f else 23f, dot)
        canvas.drawText(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), x, 104f, letter)
    }
}
