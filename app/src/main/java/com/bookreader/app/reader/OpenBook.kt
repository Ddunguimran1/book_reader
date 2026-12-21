package com.bookreader.app.reader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locate
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.publication.services.positionsByReadingOrder
import org.readium.r2.shared.publication.services.search.search
import java.io.Closeable

/** [start] is how far into its [part] the chapter begins, 0 to 1; several chapters can share one. */
data class Chapter(val title: String, val position: String, val part: String, val depth: Int, val start: Double = 0.0)

data class Match(val before: String, val hit: String, val after: String, val chapter: String?, val position: String)

/** A book opened for reading, whatever its kind. */
interface OpenBook : Closeable {
    val chapters: List<Chapter>
    val canSearch: Boolean

    /** Gives matches to [onMatch] in reading order until it returns false. */
    suspend fun search(query: String, onMatch: (Match) -> Boolean)
}

fun parseLocator(position: String?): Locator? =
    position?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }

class EpubBook private constructor(val publication: Publication, val stretches: Map<String, List<Double>>, override val chapters: List<Chapter>) : OpenBook {
    override val canSearch = true

    /** The last chapter begun by this point, as its number in [chapters]; -1 before the first. */
    fun chapterAt(part: String, progress: Double): Int {
        val order = stretches.keys.toList()
        val now = order.indexOf(part)
        // A heading may sit a little way down the page, so half a step (never more than 2%) still counts as begun.
        val reach = progress + minOf(0.02, 0.5 / stretches[part].orEmpty().size.coerceAtLeast(1))
        return chapters.indices.lastOrNull { i ->
            val at = order.indexOf(chapters[i].part)
            at in 0..<now || (at == now && (chapters[i].start == 0.0 || chapters[i].start <= reach))
        } ?: -1
    }

    /** The saved place; if the file has changed and it no longer exists, the nearest one by percent. */
    suspend fun resume(position: String?, percent: Double): Locator? =
        parseLocator(position)?.let { publication.locate(it) } ?: if (percent > 0) publication.locateProgression(percent.coerceAtMost(1.0)) else null

    override suspend fun search(query: String, onMatch: (Match) -> Boolean) {
        val results = publication.search(query) ?: return
        try {
            while (true) {
                val page = results.next().getOrNull() ?: return
                for (found in page.locators) {
                    val text = found.text
                    val match = Match(
                        text.before.orEmpty().takeLast(60).replace(SPACES, " ").trimStart(), text.highlight.orEmpty().replace(SPACES, " "),
                        text.after.orEmpty().take(90).replace(SPACES, " "), found.title, found.toJSON().toString(),
                    )
                    if (!onMatch(match)) return
                }
            }
        } finally {
            results.close()
        }
    }

    override fun close() = publication.close()

    companion object {
        private val SPACES = Regex("\\s+")

        suspend fun of(publication: Publication): EpubBook {
            val stretches = publication.positionsByReadingOrder().mapNotNull { part ->
                part.firstOrNull()?.let { first -> first.href.toString() to part.map { it.locations.progression ?: 0.0 } }
            }.toMap()
            val chapters = flatten(publication, publication.tableOfContents, 0)
            // Only parts holding several chapters need measuring.
            val shared = chapters.groupBy { it.part }.filterValues { it.size > 1 }.keys
            val starts = coroutineScope { shared.map { part -> async(Dispatchers.Default) { part to startsIn(publication, part) } }.awaitAll().toMap() }
            return EpubBook(publication, stretches, chapters.map { it.copy(start = starts[it.part]?.get(anchorOf(it)) ?: 0.0) })
        }

        private fun flatten(publication: Publication, links: List<Link>, depth: Int): List<Chapter> = links.flatMap { link ->
            val at = publication.locatorFromLink(link)
            val title = link.title?.trim()
            val here = if (at == null || title.isNullOrEmpty()) emptyList() else listOf(Chapter(title, at.toJSON().toString(), at.href.toString(), depth))
            here + flatten(publication, link.children, depth + 1)
        }

        private fun anchorOf(chapter: Chapter) = parseLocator(chapter.position)?.locations?.fragments?.firstOrNull()

        /** How far through the words of a part each named point in it lies. */
        private suspend fun startsIn(publication: Publication, part: String): Map<String, Double> {
            val link = publication.readingOrder.firstOrNull { it.url().toString() == part } ?: return emptyMap()
            val file = publication.get(link) ?: return emptyMap()
            val page = try { file.read().getOrNull() } finally { file.close() }?.toString(Charsets.UTF_8) ?: return emptyMap()
            return anchors(page)
        }

        internal fun anchors(page: String): Map<String, Double> {
            val found = LinkedHashMap<String, Int>()
            var words = 0
            var at = maxOf(page.indexOf("<body", ignoreCase = true), 0)
            for (tag in TAG.findAll(page, at)) {
                words += tag.range.first - at
                at = tag.range.last + 1
                NAME.findAll(tag.value).forEach { found.putIfAbsent(it.groupValues[2], words) }
            }
            words += page.length - at
            return found.mapValues { it.value / words.coerceAtLeast(1).toDouble() }
        }

        private val TAG = Regex("<[^>]*>")
        private val NAME = Regex("""\s(?:id|name)\s*=\s*(["'])(.*?)\1""")
    }
}
