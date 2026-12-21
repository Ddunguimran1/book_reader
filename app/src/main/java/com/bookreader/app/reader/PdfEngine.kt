package com.bookreader.app.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MOST_SIDE = 4096.0
private const val STILL_TURNING_MS = 700
private const val MOST_PIXELS = 12_000_000.0

/** Size of the picture to draw for a page [fitWidth] wide on screen, kept small enough for memory. */
fun renderSize(pageW: Int, pageH: Int, fitWidth: Int, zoom: Float): IntSize {
    val w = max(1.0, fitWidth.toDouble() * zoom)
    val h = max(1.0, w * max(1, pageH) / max(1, pageW))
    val shrink = min(1.0, min(min(MOST_SIDE / w, MOST_SIDE / h), sqrt(MOST_PIXELS / w / h)))
    return IntSize(max(1, (w * shrink).toInt()), max(1, (h * shrink).toInt()))
}

fun matchesIn(text: String, query: String, page: Int): List<Match> = Regex.escape(query).toRegex(RegexOption.IGNORE_CASE).findAll(text).map {
    Match(
        text.substring(max(0, it.range.first - 60), it.range.first).trimStart(), it.value,
        text.substring(it.range.last + 1, min(text.length, it.range.last + 91)), null, page.toString(),
    )
}.toList()

class PdfBook(file: ParcelFileDescriptor) : OpenBook {
    private val renderer = try {
        PdfRenderer(file)
    } catch (e: Exception) {
        file.close()
        throw e
    }

    /** Android draws one page at a time. */
    private val oneAtATime = Mutex()
    private var closed = false
    val pageCount = renderer.pageCount.also { if (it == 0) { renderer.close(); throw IOException("No pages") } }

    override val chapters = emptyList<Chapter>()

    /** Android can read the words in a PDF from version 15 on. */
    override val canSearch get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

    private suspend fun <R> page(index: Int, use: (PdfRenderer.Page) -> R): R? = withContext(Dispatchers.IO) {
        oneAtATime.withLock { if (closed) null else runCatching { renderer.openPage(index).use(use) }.getOrNull() }
    }

    suspend fun size(index: Int): IntSize? = page(index) { max(1, it.width).let { w -> IntSize(w, it.height.coerceIn(1, w * 20)) } }

    /** Null when the page is damaged. */
    suspend fun draw(index: Int, fitWidth: Int, zoom: Float): Bitmap? = page(index) {
        val size = renderSize(it.width, it.height, fitWidth, zoom)
        Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(Color.WHITE)
            it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    override suspend fun search(query: String, onMatch: (Match) -> Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        for (index in 0 until pageCount) {
            val words = page(index, ::wordsOf) ?: continue
            if (!matchesIn(words, query, index).all(onMatch)) return
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun wordsOf(page: PdfRenderer.Page) = page.textContents.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ")

    override fun close() {
        // Waits for a page that is still being drawn; closing under it would crash.
        CoroutineScope(Dispatchers.IO).launch(NonCancellable) {
            oneAtATime.withLock { if (!closed) { closed = true; renderer.close() } }
        }
    }
}

class PdfEngine(val book: PdfBook, position: String?, percent: Double = 0.0) : ReaderEngine {
    private val last = book.pageCount - 1
    val start = (position?.toIntOrNull() ?: (percent * last).roundToInt()).coerceIn(0, last)
    private val here = MutableStateFlow<Place?>(placeAt(start))
    override val place = here.asStateFlow()

    /** Pages the view should move to; true means glide there. */
    val requests = MutableSharedFlow<Pair<Int, Boolean>>(extraBufferCapacity = 8)
    val page get() = here.value!!.position.toInt()

    var zoomed = false

    fun showing(page: Int) { here.value = placeAt(page.coerceIn(0, last)) }

    /** Where the last turn was going, so quick turns add up even while the page is still moving. */
    private var aim: Int? = null
    private var aimedAt = 0L

    override fun next() = turn(1)
    override fun previous() = turn(-1)

    private fun turn(by: Int) {
        val now = System.nanoTime() / 1_000_000
        val from = aim?.takeIf { now - aimedAt < STILL_TURNING_MS } ?: page
        val to = (from + by).takeIf { it in 0..last } ?: return
        aim = to
        aimedAt = now
        requests.tryEmit(to to true)
    }

    override fun goTo(position: String): Boolean {
        val to = position.toIntOrNull()?.takeIf { it in 0..last } ?: return false
        aim = null
        return requests.tryEmit(to to false)
    }

    override suspend fun goToPercent(percent: Double) { goTo((percent.coerceIn(0.0, 1.0) * last).roundToInt().toString()) }

    private fun placeAt(page: Int) = Place(page.toString(), if (last == 0) 1.0 else page / last.toDouble(), step = page.toDouble())
}
