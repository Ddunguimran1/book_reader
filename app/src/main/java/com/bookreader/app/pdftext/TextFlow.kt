package com.bookreader.app.pdftext

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/** One printed line. [y] is measured downwards from the top of the page; [size] is the height of its letters. */
@Serializable
data class Line(val text: String, val x: Float, val y: Float, val right: Float, val size: Float)

/** What was found on one page. [picture] is true when it had no words worth having, so the page itself is shown. */
@Serializable
data class PageText(val lines: List<Line>, val scanned: Boolean = false, val picture: Boolean = false)

/** A stretch that starts on a new screen. [html] is ready to be put in a page's body. */
class Section(val title: String?, val html: String)

private const val MARK = '\u0001'
private const val PAGES_WITHOUT_BREAK = 30
private val BARE_NUMBER = Regex("""[\s\-–—|.]*(#|[ivxlc]{1,7})[\s\-–—|.]*""")
private val BULLET = Regex("""([•●▪‣◦*–—-]|\(?\d{1,3}[.)])\s.*""")
private const val ENDINGS = ".!?:;”\"’)…"

fun anchor(page: Int) = "p$page"

/** Turns printed lines back into the paragraphs and chapters they were before they were laid out. */
fun flow(pages: List<PageText>, outline: List<Pair<String, Int>>): List<Section> {
    // The size most letters have is the size of ordinary text; everything is judged against it.
    val body = pages.flatMap { it.lines }.groupingBy { (it.size * 2).roundToInt() / 2f }.fold(0) { sum, line -> sum + line.text.length }.maxByOrNull { it.value }?.key ?: 10f
    val clean = withoutHeaders(pages, body)
    val starts = outline.filter { it.first.isNotBlank() }.groupBy { it.second }.mapValues { (_, at) -> at.first().first.trim() }
    val sections = mutableListOf<Section>()
    var title: String? = null
    var html = StringBuilder()
    var words = 0
    var since = 0
    var headed = false
    val paragraph = StringBuilder()
    var big = false
    var dropped = ""
    val beside = StringBuilder()

    fun close() {
        val text = paragraph.toString().replace(Regex(" {2,}"), " ").trim()
        paragraph.clear()
        if (text.isEmpty()) return
        val bare = text.replace(Regex("$MARK\\d+$MARK"), "")
        val tag = if (big && bare.isNotBlank()) "h2" else "p"
        html.append("<$tag>").append(Regex("$MARK(\\d+)$MARK").replace(escape(text)) { "<a id=\"${anchor(it.groupValues[1].toInt())}\"></a>" }).append("</$tag>\n")
        if (bare.isNotBlank()) { words += bare.length; headed = big }
        if (!big) { html.append(beside); beside.clear() }
    }

    fun cut(next: String?, page: Int) {
        close()
        html.append(beside)
        beside.clear()
        if (html.isNotEmpty()) sections += Section(title, html.toString())
        html = StringBuilder()
        title = next
        words = 0
        since = page
    }

    var last: Line? = null
    var lastEdges = Edges(0f, 1f, 1f)
    clean.forEachIndexed { number, whole ->
        val aside = asideOf(whole.lines)
        val page = whole.copy(lines = whole.lines - aside)
        starts[number]?.let { cut(it, number); last = null }
        if (page.picture) {
            close()
            html.append("<p class=\"page\"><a id=\"${anchor(number)}\"></a><img src=\"$number.jpg\" alt=\"\"/></p>\n")
            words++
            last = null
            return@forEachIndexed
        }
        val edges = edgesOf(page.lines)
        var turned = true
        var mark = "$MARK$number$MARK"
        if (page.lines.isEmpty()) paragraph.append(mark)
        for (line in page.lines) {
            val text = line.text.trim()
            if (text.isEmpty()) continue
            // A large first letter is printed as a line of its own.
            if (text.length == 1 && text[0].isUpperCase() && line.size > body * 1.5f && dropped.isEmpty()) { dropped = text; continue }
            val heading = line.size > body * (if (page.scanned) 1.5f else 1.2f) && text.length < 150
            val before = last
            if (before == null || heading != big || starts(before, line, turned, if (turned) lastEdges else edges, edges, heading)) {
                close()
                // Without a list of chapters in the file, large headings are the chapters. Two in a row are one title.
                if (heading && starts.isEmpty() && line.size > body * 1.35f) {
                    if (headed && title != null && words < 200) title = "$title: $text".take(120) else cut(text.take(120), number)
                } else if (!heading && starts.isEmpty() && number - since >= PAGES_WITHOUT_BREAK) cut(null, number)
                big = heading
            } else if (paragraph.endsWith('-') && text[0].isLowerCase() && paragraph.length > 1 && paragraph[paragraph.length - 2].isLetter()) {
                paragraph.setLength(paragraph.length - 1)
            } else {
                if (heading && starts.isEmpty()) title = title?.let { "$it $text".take(120) }
                paragraph.append(' ')
            }
            paragraph.append(mark).append(dropped).append(text.replace("\u00AD", ""))
            mark = ""
            dropped = ""
            last = line
            turned = false
        }
        lastEdges = edges
        // Printed next to the text, so it follows the paragraph it would otherwise cut in two.
        notesFrom(aside.sortedBy { it.y }).forEach { beside.append("<blockquote><p>").append(escape(it)).append("</p></blockquote>\n") }
    }
    paragraph.append(dropped)
    cut(null, 0)
    return sections
}

private class Edges(val left: Float, val right: Float, val gap: Float)

private fun edgesOf(lines: List<Line>): Edges {
    if (lines.isEmpty()) return Edges(0f, 1f, 1f)
    val gaps = lines.zipWithNext { a, b -> b.y - a.y }.filter { it > 0 }.sorted()
    return Edges(lines.map { it.x }.sorted()[lines.size / 10], lines.map { it.right }.sorted()[lines.size * 9 / 10], gaps.getOrNull(gaps.size / 2) ?: (lines[0].size * 1.4f))
}

/** Lines in a narrow column of their own beside the text, such as quotations in the margin. */
private fun asideOf(lines: List<Line>): Set<Line> {
    val widest = lines.maxOfOrNull { it.right - it.x } ?: return emptySet()
    val main = lines.filter { it.right - it.x > widest * 0.7f }
    if (main.size < 5) return emptySet()
    val left = main.map { it.x }.sorted()[main.size / 2]
    val right = main.map { it.right }.sorted()[main.size / 2]
    return lines.filter { it.right < left + it.size || it.x > right - it.size }.toSet()
}

private fun notesFrom(lines: List<Line>): List<String> {
    val gap = edgesOf(lines).gap
    val notes = mutableListOf<StringBuilder>()
    lines.forEachIndexed { i, line ->
        val text = line.text.trim()
        val last = notes.lastOrNull()
        when {
            last == null || line.y - lines[i - 1].y > gap * 1.8f -> notes += StringBuilder(text)
            last.endsWith('-') && text.firstOrNull()?.isLowerCase() == true -> { last.setLength(last.length - 1); last.append(text) }
            else -> last.append(' ').append(text)
        }
    }
    return notes.map { it.toString() }
}

/** Whether [line] begins a new paragraph rather than carrying on from [before]. */
private fun starts(before: Line, line: Line, turned: Boolean, old: Edges, now: Edges, heading: Boolean): Boolean {
    val text = line.text.trim()
    if (heading) return turned || line.y - before.y > line.size * 2.2f || abs(line.size - before.size) > line.size * 0.15f
    if (text[0].isLowerCase()) return !turned && line.y - before.y > now.gap * 2.2f
    if (BULLET.matches(text)) return true
    val ended = before.text.trimEnd().last() in ENDINGS
    val width = (old.right - old.left).coerceAtLeast(1f)
    if (before.right < old.right - width * 0.3f) return true
    val indented = line.x - now.left in line.size * 0.8f..line.size * 6
    val short = before.right < old.right - width * 0.12f
    // Across a page or column the distance says nothing, only the shape of the lines does.
    if (turned || line.y < before.y) return ended && (indented || short)
    return line.y - before.y > now.gap * 1.45f || indented && abs(before.x - line.x) > line.size * 0.5f || ended && short
}

/** Takes out page numbers and the titles printed at the top or bottom of every page. */
private fun withoutHeaders(pages: List<PageText>, body: Float): List<PageText> {
    fun key(line: Line) = line.text.lowercase().replace(Regex("\\d+"), "#").replace(Regex("\\s+"), " ").trim()
    fun edge(page: PageText) = page.lines.sortedBy { it.y }.let { (it.take(2) + it.takeLast(2)).distinct() }.filter { it.size <= body * 1.2f || BARE_NUMBER.matches(key(it)) && it.size <= body * 1.5f }
    val seen = pages.flatMap { page -> edge(page).map(::key).distinct() }.groupingBy { it }.eachCount()
    return pages.map { page ->
        if (page.lines.size < 2) return@map if (page.lines.any { BARE_NUMBER.matches(key(it)) && !it.text.any(Char::isLetter) }) page.copy(lines = emptyList()) else page
        val outer = page.lines.minOf { it.y } to page.lines.maxOf { it.y }
        val drop = edge(page).filter { (seen[key(it)] ?: 0) >= 3 || BARE_NUMBER.matches(key(it)) && (it.y == outer.first || it.y == outer.second) }.toSet()
        page.copy(lines = page.lines.filter { it !in drop })
    }
}

/** Also drops the control characters XML cannot hold, which some PDFs contain. */
internal fun escape(text: String) = buildString {
    for (c in text) when {
        c == '&' -> append("&amp;")
        c == '<' -> append("&lt;")
        c == '>' -> append("&gt;")
        c == '"' -> append("&quot;")
        c == MARK || c >= ' ' && c != '\uFFFE' && c != '\uFFFF' -> append(c)
        else -> append(' ')
    }
}
