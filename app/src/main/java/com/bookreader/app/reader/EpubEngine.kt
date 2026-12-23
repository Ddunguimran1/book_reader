@file:OptIn(ExperimentalReadiumApi::class)

package com.bookreader.app.reader

import androidx.compose.ui.graphics.toArgb
import com.bookreader.app.data.BookFont
import com.bookreader.app.data.Look
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.epub.css.FontStyle
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.locateProgression

class EpubEngine(private val book: EpubBook, private val pages: EpubNavigatorFragment, atEnd: StateFlow<Boolean>, scope: CoroutineScope, private val animate: () -> Boolean) : ReaderEngine {
    override val place: StateFlow<Place?> =
        combine(pages.currentLocator, atEnd) { at, end -> placeOf(book, at, end) }.stateIn(scope, SharingStarted.Eagerly, null)

    override fun next() { pages.goForward(animate()) }
    override fun previous() { pages.goBackward(animate()) }

    override fun goTo(position: String): Boolean {
        val to = parseLocator(position) ?: return false
        if (to.href.toString() !in book.stretches) return false
        return pages.go(to)
    }

    override suspend fun goToPercent(percent: Double) {
        book.publication.locateProgression(percent.coerceIn(0.0, 1.0))?.let { pages.go(it) }
    }
}

internal fun placeOf(book: EpubBook, at: Locator, atEnd: Boolean): Place {
    val part = at.href.toString()
    val progress = at.locations.progression ?: 0.0
    val here = book.stretches[part].orEmpty().size.toDouble()
    val now = book.chapterAt(part, progress)
    val end = book.chapters.getOrNull(now + 1)?.takeIf { it.part == part }?.start ?: 1.0
    val before = book.stretches.entries.takeWhile { it.key != part }.sumOf { it.value.size }
    return Place(
        position = at.toJSON().toString(),
        percent = if (atEnd) 1.0 else at.locations.totalProgression ?: 0.0,
        chapter = book.chapters.getOrNull(now)?.title ?: at.title,
        chapterNumber = now,
        part = part,
        step = before + here * progress,
        chapterStepsLeft = here * (end - progress).coerceAtLeast(0.0),
    )
}

private val BookFont.family
    get() = when (this) {
        BookFont.LITERATA -> LITERATA
        BookFont.NEWSREADER -> NEWSREADER
        BookFont.INSTRUMENT_SERIF -> INSTRUMENT_SERIF
        BookFont.FIGTREE -> FIGTREE
        BookFont.OPEN_DYSLEXIC -> FontFamily.OPEN_DYSLEXIC
    }

private val LITERATA = FontFamily("Literata")
private val NEWSREADER = FontFamily("Newsreader")
private val INSTRUMENT_SERIF = FontFamily("Instrument Serif")
private val FIGTREE = FontFamily("Figtree")

fun Look.toEpubPreferences() = EpubPreferences(
    backgroundColor = Color(theme.background.toArgb()),
    textColor = Color(theme.ink.toArgb()),
    fontFamily = font.family,
    fontSize = size / 16.0,
    lineHeight = lineSpacing.toDouble(),
    pageMargins = margins.toDouble(),
    paragraphSpacing = paragraphSpacing.toDouble(),
    textAlign = if (justify) TextAlign.JUSTIFY else TextAlign.START,
    hyphens = splitWords,
    scroll = scroll,
    columnCount = ColumnCount.AUTO,
    // Readium ignores spacing, alignment and hyphens while the publisher's own are on.
    publisherStyles = false,
)

fun bookFonts() = EpubNavigatorFragment.Configuration {
    servedAssets += "fonts/.*"
    shouldApplyInsetsPadding = false
    fun add(family: FontFamily, file: String, weights: Boolean) = addFontFamilyDeclaration(family) {
        listOf(FontStyle.NORMAL to "", FontStyle.ITALIC to "_italic").forEach { (style, ending) ->
            addFontFace {
                addSource("fonts/$file$ending.ttf", preload = ending.isEmpty())
                setFontStyle(style)
                if (weights) setFontWeight(300..900)
            }
        }
    }
    add(LITERATA, "literata", true)
    add(NEWSREADER, "newsreader", true)
    add(INSTRUMENT_SERIF, "instrument_serif", false)
    add(FIGTREE, "figtree", true)
}
