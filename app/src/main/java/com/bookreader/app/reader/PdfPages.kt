package com.bookreader.app.reader

import com.bookreader.app.data.TapAction
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import kotlin.math.roundToInt

val PDF_GROUND = Color(0xFF3A3A40)
private const val MOST_ZOOM = 5f

@Stable
private class Zoom {
    var by by mutableFloatStateOf(1f)
    var shift by mutableStateOf(Offset.Zero)

    /** Raised only when the fingers are off, so pages are redrawn sharp once and not on every frame. */
    var settled by mutableFloatStateOf(1f)

    fun set(to: Float, pan: Offset, size: IntSize) {
        by = to.coerceIn(1f, MOST_ZOOM)
        val edge = Offset(size.width * (by - 1) / 2, size.height * (by - 1) / 2)
        val moved = shift + pan
        shift = Offset(moved.x.coerceIn(-edge.x, edge.x), moved.y.coerceIn(-edge.y, edge.y))
    }
}

@Composable
fun PdfPages(engine: PdfEngine, scroll: Boolean, animate: Boolean, bare: Boolean, left: TapAction, right: TapAction, onMiddleTap: () -> Unit) {
    val zoom = remember { Zoom() }
    val book = engine.book
    val list = rememberLazyListState(engine.page)
    val pager = rememberPagerState(engine.page) { book.pageCount }
    val middle by rememberUpdatedState(onMiddleTap)
    val scrolls by rememberUpdatedState(scroll)
    val turnsByTap by rememberUpdatedState(bare && !scroll)
    val leftDoes by rememberUpdatedState(left)
    val rightDoes by rememberUpdatedState(right)

    /** What a tap there does, or null when it shows the controls or zooms. */
    fun sideTap(x: Float, width: Int): TapAction? = when {
        !turnsByTap || zoom.by > 1.01f -> null
        x < width * 0.3f -> leftDoes
        x > width * 0.7f -> rightDoes
        else -> null
    }?.takeIf { it != TapAction.CONTROLS }

    LaunchedEffect(scroll, animate) {
        // Switching between turning and scrolling keeps the page.
        if (scroll) list.scrollToItem(engine.page) else pager.scrollToPage(engine.page)
        // Latest, because a finger on a moving page cancels that one glide; it must not end the listening.
        engine.requests.collectLatest { (page, glide) ->
            // A finger lifted from a moving page makes it settle where it is; start after that, so the turn wins.
            withFrameNanos {}
            when {
                scroll && glide && animate -> list.animateScrollToItem(page)
                scroll -> list.scrollToItem(page)
                glide && animate -> pager.animateScrollToPage(page)
                else -> pager.scrollToPage(page)
            }
        }
    }
    LaunchedEffect(Unit) { snapshotFlow { zoom.by > 1.01f }.collect { engine.zoomed = it } }
    LaunchedEffect(scroll) {
        snapshotFlow {
            when {
                !scroll -> pager.settledPage
                list.layoutInfo.totalItemsCount > 0 && !list.canScrollForward -> book.pageCount - 1
                else -> list.firstVisibleItemIndex
            }
        }.collect(engine::showing)
    }

    val controls = stringResource(R.string.show_controls)
    // Page order and tap sides stay the same on right-to-left phones.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { BoxWithConstraints(
        Modifier.fillMaxSize().background(PDF_GROUND).clipToBounds().testTag("pdf")
            .semantics { onClick(controls) { middle(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var travelled = Offset.Zero
                    var pinched = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) pinched = true
                        if (!pinched && zoom.by <= 1.01f) continue
                        val pan = event.calculatePan()
                        travelled += pan
                        if (!pinched && travelled.getDistance() < viewConfiguration.touchSlop) continue
                        // Scrolled pages move under the glass first; what they cannot take moves the glass.
                        val taken = if (scrolls) -list.dispatchRawDelta(-pan.y / zoom.by) * zoom.by else 0f
                        zoom.set(zoom.by * event.calculateZoom(), Offset(pan.x, pan.y - taken), size)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (event.changes.any { it.pressed })
                    zoom.settled = zoom.by
                }
            }
            .pointerInput(Unit) {
                // Turns the moment the finger lifts, even over a page still moving, so quick taps never wait to see if they are a double tap.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var tap = sideTap(down.position.x, size.width)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size > 1 || (event.changes[0].position - down.position).getDistance() > viewConfiguration.touchSlop) tap = null
                        if (event.changes[0].uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) tap = null
                    } while (event.changes.any { it.pressed })
                    if (tap == TapAction.BACK) engine.previous() else if (tap == TapAction.NEXT) engine.next()
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (sideTap(it.x, size.width) != null) return@detectTapGestures
                        if (zoom.by > 1.01f) { zoom.shift = Offset.Zero; zoom.by = 1f } else zoom.set(2.5f, Offset(size.width / 2 - it.x, size.height / 2 - it.y) * 1.5f, size)
                        zoom.settled = zoom.by
                    },
                    onTap = {
                        if (sideTap(it.x, size.width) == null) when {
                            !turnsByTap || zoom.by <= 1.01f || it.x in size.width * 0.3f..size.width * 0.7f -> middle()
                            it.x < size.width * 0.3f -> engine.previous()
                            else -> engine.next()
                        }
                    },
                )
            },
    ) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val view = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.by
            scaleY = zoom.by
            translationX = zoom.shift.x
            translationY = zoom.shift.y
        }
        if (scroll) {
            LazyColumn(view, list, contentPadding = PaddingValues(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(book.pageCount) { PdfPage(book, it, width, Int.MAX_VALUE, zoom.settled) }
            }
        } else {
            HorizontalPager(pager, view, beyondViewportPageCount = 1, userScrollEnabled = zoom.by <= 1.01f) { page ->
                Box(Modifier.fillMaxSize(), Alignment.Center) { PdfPage(book, page, width, height, if (page == pager.currentPage) zoom.settled else 1f) }
            }
        }
    } }
}

@Composable
private fun PdfPage(book: PdfBook, index: Int, maxWidth: Int, maxHeight: Int, zoom: Float) {
    var shape by remember(index) { mutableStateOf(IntSize(210, 297)) }
    var picture by remember(index) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(index) { mutableStateOf(false) }
    val fit = minOf(maxWidth.toFloat(), if (maxHeight == Int.MAX_VALUE) Float.MAX_VALUE else maxHeight.toFloat() * shape.width / shape.height)
    LaunchedEffect(index, maxWidth, maxHeight, zoom) {
        shape = book.size(index) ?: run { failed = true; return@LaunchedEffect }
        val w = minOf(maxWidth.toFloat(), if (maxHeight == Int.MAX_VALUE) Float.MAX_VALUE else maxHeight.toFloat() * shape.width / shape.height)
        book.draw(index, w.roundToInt().coerceAtLeast(1), zoom)?.let { picture = it } ?: run { failed = true }
    }
    with(LocalDensity.current) {
        val label = stringResource(R.string.page_n, index + 1)
        Box(Modifier.size(fit.toDp(), (fit * shape.height / shape.width).toDp()).background(Color.White), Alignment.Center) {
            val drawn = picture
            if (drawn != null) Image(drawn.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            else if (failed) Text(stringResource(R.string.page_damaged), Modifier.fillMaxWidth().padding(24.dp), color = Color.Black)
        }
    }
}
