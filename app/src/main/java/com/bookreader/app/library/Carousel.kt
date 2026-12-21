package com.bookreader.app.library

import android.graphics.Paint
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bookreader.app.R
import com.bookreader.app.ui.Palette
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

data class CarouselBook(val id: Long, val title: String, val percent: Int, val cover: ImageBitmap)

private val COVER_WIDTH = 200.dp
private val COVER_HEIGHT = 300.dp
private val SPACING = 226.dp
private val STAGE = 480.dp
private const val COLUMNS = 24

/**
 * Recent books on a curved wall. Drag to browse, tap the middle one to open it.
 * Reports books by id, never by place, because the order can change while the row is still moving.
 */
@Composable
fun Carousel(
    books: List<CarouselBook>,
    selected: Int,
    onSelect: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (books.isEmpty()) return
    val count = books.size
    val density = LocalDensity.current
    val spacing = with(density) { SPACING.toPx() }
    // Right-to-left languages browse the other way.
    val way = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val resolver = LocalContext.current.contentResolver
    val still = remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val scope = rememberCoroutineScope()
    val shelf = books.map { it.id }
    val position = remember(shelf) { Animatable(selected.toFloat()) }
    /** Where the row rests, or where it is on its way to. */
    var heading by remember(shelf) { mutableFloatStateOf(selected.toFloat()) }
    var dragging by remember(shelf) { mutableStateOf(false) }
    val select by rememberUpdatedState(onSelect)
    val open by rememberUpdatedState(onOpen)

    suspend fun glide(to: Float, velocity: Float = 0f) {
        heading = to
        if (still) position.snapTo(to) else position.animateTo(to, spring(dampingRatio = 0.86f, stiffness = 260f), velocity)
    }

    // Undispatched, so a glide always replaces the last one in order.
    fun step(by: Int) = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        glide(settle(heading, heading + by, 0f, count))
    }

    LaunchedEffect(position) {
        snapshotFlow { indexAt(if (dragging) position.value else heading, count) }.distinctUntilChanged().collect { select(shelf[it]) }
    }
    LaunchedEffect(selected, position) {
        val away = offsetOf(selected.coerceIn(0, count - 1), heading, count)
        // In a scope of its own, so a second tap redirects the glide instead of cutting it short.
        if (!dragging && abs(away) > 0.5f) scope.launch { glide(heading + away) }
    }

    val now = selected.coerceIn(0, count - 1)
    val spoken = stringResource(R.string.carousel_book, books[now].title, books[now].percent, now + 1, count)
    val nextLabel = stringResource(R.string.next_book)
    val previousLabel = stringResource(R.string.previous_book)
    val openLabel = stringResource(R.string.open_book)

    Spacer(
        modifier.fillMaxSize().testTag("carousel")
            .semantics {
                contentDescription = spoken
                onClick(openLabel) { open(shelf[indexAt(heading, count)]); true }
                customActions = listOf(
                    CustomAccessibilityAction(nextLabel) { step(1); true },
                    CustomAccessibilityAction(previousLabel) { step(-1); true },
                )
            }
            .pointerInput(position) {
                // A finger on moving books stops them.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (position.isRunning) scope.launch { position.stop(); heading = position.value }
                }
            }
            .draggable(
                rememberDraggableState { by ->
                    val to = position.value - way * by / spacing
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        position.snapTo(if (goesRound(count)) to else to.coerceIn(-0.35f, count - 0.65f))
                    }
                },
                Orientation.Horizontal,
                startDragImmediately = position.isRunning,
                onDragStarted = { dragging = true },
                onDragStopped = { velocity ->
                    val speed = -way * velocity / spacing
                    val rest = settle(round(heading), position.value, speed, count)
                    dragging = false
                    scope.launch { glide(rest, speed) }
                },
            )
            .pointerInput(position, way) {
                detectTapGestures { at ->
                    val away = way * (at.x - size.width / 2) / spacing
                    val hit = (0 until count).firstOrNull { abs(offsetOf(it, position.value, count) - away) < COVER_WIDTH / SPACING / 2 }
                    if (hit != null) {
                        val offset = offsetOf(hit, position.value, count)
                        if (abs(offset) < 0.5f) open(shelf[hit]) else scope.launch { glide(round(position.value + offset)) }
                    }
                }
            }
            .drawWithCache {
                val half = min(size.width, STAGE.toPx()) / 2
                val coverWidth = COVER_WIDTH.toPx()
                val coverHeight = min(COVER_HEIGHT.toPx(), size.height / 1.45f)
                val verts = FloatArray((COLUMNS + 1) * 2 * 2)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                // Darkness depends only on the place on the wall, so one fixed shade covers every book.
                val shade = Brush.horizontalGradient(
                    *Array(17) { i ->
                        val x = (i / 16f - 0.5f) * size.width
                        i / 16f to Palette.bg.copy(alpha = 0.42f * min(1f, (x / half) * (x / half)))
                    },
                )
                onDrawBehind {
                    drawIntoCanvas { canvas ->
                        for (i in 0 until count) {
                            val x = way * offsetOf(i, position.value, count) * spacing
                            if (abs(x) - coverWidth / 2 > size.width / 2) continue
                            for (c in 0..COLUMNS) {
                                val px = x - coverWidth / 2 + coverWidth * c / COLUMNS
                                val h = coverHeight * bend(px.coerceIn(-half * 1.2f, half * 1.2f), half)
                                verts[c * 2] = size.width / 2 + px
                                verts[c * 2 + 1] = (size.height - h) / 2
                                verts[(COLUMNS + 1 + c) * 2] = size.width / 2 + px
                                verts[(COLUMNS + 1 + c) * 2 + 1] = (size.height + h) / 2
                            }
                            canvas.nativeCanvas.drawBitmapMesh(books[i].cover.asAndroidBitmap(), COLUMNS, 1, verts, 0, null, 0, paint)
                        }
                    }
                    drawRect(shade, Offset.Zero, Size(size.width, size.height))
                }
            },
    )
}
