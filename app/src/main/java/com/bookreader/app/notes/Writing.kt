package com.bookreader.app.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

/**
 * A note is kept as plain text marked the way Markdown marks it: **bold**, _italic_, "# " and "## " headings,
 * "- " bullets, "1. " numbers and "- [ ] " checklists. Exports and other apps can read it as it is.
 */
data class Typed(val text: String, val start: Int, val end: Int = start)

enum class LineStyle { HEADING, SUBHEADING, BULLET, NUMBER, CHECK }

private val PREFIX = Regex("""^(?:## |# |\s*(?:\d{1,3}[.)]|[-•*] \[[ xX]]|[-•*]) )""")
private val NUMBERED = Regex("""^(\s*)(\d{1,3})([.)]) $""")

private fun prefixOf(line: String) = PREFIX.find(line)?.value.orEmpty()

private fun styleOf(prefix: String): LineStyle? = when {
    prefix.isEmpty() -> null
    prefix == "## " -> LineStyle.SUBHEADING
    prefix == "# " -> LineStyle.HEADING
    '[' in prefix -> LineStyle.CHECK
    prefix.trim()[0].isDigit() -> LineStyle.NUMBER
    else -> LineStyle.BULLET
}

fun lineStyle(line: String) = styleOf(prefixOf(line))

/** Gives each line a new start, moving the selection with the words it was on. */
private fun Typed.restart(newPrefix: (index: Int, line: String, prefix: String) -> String): Typed {
    val lines = text.split('\n')
    val olds = lines.map(::prefixOf)
    val news = lines.mapIndexed { i, line -> newPrefix(i, line, olds[i]) }
    val starts = lines.runningFold(0) { at, line -> at + line.length + 1 }
    val shifts = olds.indices.runningFold(0) { shift, i -> shift + news[i].length - olds[i].length }
    fun moved(p: Int): Int {
        val i = starts.indexOfLast { it <= p }.coerceAtMost(lines.lastIndex)
        val inLine = p - starts[i]
        // A cursor inside the old mark lands after the new one.
        return starts[i] + shifts[i] + news[i].length + (inLine - olds[i].length).coerceAtLeast(0)
    }
    return Typed(lines.indices.joinToString("\n") { news[it] + lines[it].substring(olds[it].length) }, moved(start), moved(end))
}

/** Numbered lines that follow each other count up from the first of them, at each depth. */
fun Typed.renumber(): Typed {
    val counts = HashMap<Int, Int>()
    return restart { _, _, prefix ->
        val number = NUMBERED.find(prefix) ?: return@restart prefix.also { if (styleOf(prefix) != LineStyle.NUMBER) counts.clear() }
        val (indent, own, mark) = number.destructured
        counts.keys.removeAll { it > indent.length }
        val n = counts[indent.length]?.plus(1) ?: own.toInt()
        counts[indent.length] = n
        "$indent$n$mark "
    }
}

/** What the button for [style] does to the lines the selection touches: on, off, or from heading to smaller heading. */
fun Typed.toggleLines(style: LineStyle): Typed {
    val first = text.lastIndexOf('\n', start - 1).let { if (start == 0) 0 else it + 1 }
    val firstLine = text.substring(0, first).count { it == '\n' }
    val lastLine = text.substring(0, end).count { it == '\n' }
    val now = text.split('\n').subList(firstLine, lastLine + 1).map(::lineStyle)
    val to = when {
        style == LineStyle.HEADING && now.all { it == LineStyle.HEADING } -> LineStyle.SUBHEADING
        style == LineStyle.HEADING && now.all { it == LineStyle.SUBHEADING } -> null
        now.all { it == style } -> null
        else -> style
    }
    return restart { i, _, prefix ->
        if (i !in firstLine..lastLine) return@restart prefix
        // Lists keep how far in they were; headings start at the edge.
        val indent = if (styleOf(prefix) in listOf(LineStyle.BULLET, LineStyle.NUMBER, LineStyle.CHECK)) prefix.takeWhile(Char::isWhitespace) else ""
        when (to) {
            null -> indent.takeIf { to == null && style != LineStyle.HEADING }.orEmpty()
            LineStyle.HEADING -> "# "
            LineStyle.SUBHEADING -> "## "
            LineStyle.BULLET -> "$indent- "
            LineStyle.NUMBER -> "${indent}${i - firstLine + 1}. "
            LineStyle.CHECK -> "$indent- [ ] "
        }
    }.renumber()
}

/** Puts [mark] around the selection, or takes it away when it is already there. With nothing selected, the cursor lands between a pair. */
fun Typed.toggleAround(mark: String): Typed {
    val m = mark.length
    val chosen = text.substring(start, end)
    return when {
        start == end -> Typed(text.substring(0, start) + mark + mark + text.substring(start), start + m)
        chosen.length >= 2 * m && chosen.startsWith(mark) && chosen.endsWith(mark) ->
            Typed(text.substring(0, start) + chosen.substring(m, chosen.length - m) + text.substring(end), start, end - 2 * m)
        text.regionMatches(start - m, mark, 0, m) && text.regionMatches(end, mark, 0, m) ->
            Typed(text.substring(0, start - m) + chosen + text.substring(end + m), start - m, end - m)
        else -> Typed(text.substring(0, start) + mark + chosen + mark + text.substring(end), start + m, end + m)
    }
}

/** Ticks or unticks the checklist item on line [line]. */
fun toggleCheck(text: String, line: Int): String = text.split('\n').mapIndexed { i, it ->
    if (i != line || lineStyle(it) != LineStyle.CHECK) it
    else it.indexOf('[').let { box -> it.substring(0, box + 1) + (if (it[box + 1] == ' ') 'x' else ' ') + it.substring(box + 2) }
}.joinToString("\n")

fun isTicked(line: String) = lineStyle(line) == LineStyle.CHECK && !prefixOf(line).contains("[ ]")

private val ITEM = Regex("""^(\s*)(?:(\d{1,3})([.)])|([-•*])( \[[ xX]])?)\s(.*)$""")

/**
 * After Enter in a list item, starts the next item: "1. a" gives "2. ", "- a" gives "- ", "- [x] a" gives "- [ ] ".
 * Enter on an empty item ends the list instead. Returns null when Enter was not typed at the end of a list item.
 */
fun continueList(before: String, after: String, cursor: Int): Typed? {
    if (after.length != before.length + 1 || cursor !in 1..after.length || after[cursor - 1] != '\n') return null
    if (after.removeRange(cursor - 1, cursor) != before) return null
    val start = before.lastIndexOf('\n', cursor - 2) + 1
    val item = ITEM.find(before.substring(start, cursor - 1)) ?: return null
    val (indent, number, mark, bullet, box, words) = item.destructured
    if (words.isBlank()) return Typed(before.removeRange(start, cursor - 1), start)
    val next = indent + when {
        bullet.isEmpty() -> "${number.toInt() + 1}$mark "
        box.isNotEmpty() -> "$bullet [ ] "
        else -> "$bullet "
    }
    return Typed(after.substring(0, cursor) + next + after.substring(cursor), cursor + next.length).renumber()
}

private val BOLD = Regex("""\*\*(?=\S)(.+?)(?<=\S)\*\*""")
private val ITALIC = Regex("""(?<![\p{L}\p{N}_])_(?=\S)(.+?)(?<=\S)_(?![\p{L}\p{N}_])""")
private val HEADING_SIZE = mapOf(LineStyle.HEADING to 1.35.em, LineStyle.SUBHEADING to 1.15.em)

/**
 * One line as it looks. While [editing], every mark stays where it is, only quieter, so the cursor never jumps;
 * otherwise the marks go and bullets and boxes are drawn instead.
 */
fun formattedLine(line: String, editing: Boolean, quiet: Color = Color.Gray): AnnotatedString = buildAnnotatedString {
    val prefix = prefixOf(line)
    val style = styleOf(prefix)
    val words = line.substring(prefix.length)
    val dim = SpanStyle(color = quiet)
    when {
        editing -> withStyle(prefix, dim)
        style == LineStyle.HEADING || style == LineStyle.SUBHEADING -> {}
        style == LineStyle.CHECK -> append(prefix.takeWhile(Char::isWhitespace) + if (isTicked(line)) "☑ " else "☐ ")
        style == LineStyle.BULLET -> append(prefix.takeWhile(Char::isWhitespace) + "• ")
        else -> append(prefix)
    }
    val from = length
    var at = 0
    // Bold first; italic is then looked for inside and between, never across a bold mark.
    val spans = (BOLD.findAll(words).map { it to FontWeight.Bold } + ITALIC.findAll(words).map { it to null })
        .sortedBy { it.first.range.first }
    for ((match, weight) in spans) {
        if (match.range.first < at) continue
        append(words.substring(at, match.range.first))
        val m = if (weight != null) 2 else 1
        val look = if (weight != null) SpanStyle(fontWeight = weight) else SpanStyle(fontStyle = FontStyle.Italic)
        if (editing) withStyle(words.substring(match.range.first, match.range.first + m), dim)
        withStyle(match.groupValues[1], look)
        if (editing) withStyle(words.substring(match.range.last + 1 - m, match.range.last + 1), dim)
        at = match.range.last + 1
    }
    append(words.substring(at))
    HEADING_SIZE[style]?.let { addStyle(SpanStyle(fontSize = it, fontWeight = FontWeight.SemiBold), from, length) }
    if (isTicked(line)) addStyle(SpanStyle(color = quiet, textDecoration = TextDecoration.LineThrough), from, length)
}

private fun AnnotatedString.Builder.withStyle(text: String, style: SpanStyle) {
    val from = length
    append(text)
    addStyle(style, from, length)
}

/** The whole note while it is written: the same letters, in the same places. */
fun formatted(text: String, quiet: Color): AnnotatedString = buildAnnotatedString {
    text.split('\n').forEachIndexed { i, line ->
        if (i > 0) append('\n')
        append(formattedLine(line, editing = true, quiet))
    }
}

/** For places that only take plain words, such as a text file: no marks, bullets and boxes drawn as characters. */
fun plainNote(text: String) = text.split('\n').joinToString("\n") { formattedLine(it, editing = false).text }
