package com.bookreader.app.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Upward swipes anywhere on the page, and slides along its left edge. Watches before the page does and takes over only once
 * the movement is clearly one of these, so taps, page turns and holding a word all reach the page as usual.
 */
fun Modifier.pageGestures(
    /** Whether a swipe up starting this many pixels above the bottom belongs to us and not to the page. */
    swipes: PointerInputScope.(fromBottom: Float) -> Boolean,
    slides: () -> Boolean,
    onSwipeUp: () -> Unit,
    onSlide: (share: Float) -> Unit,
    onSlideEnd: () -> Unit,
) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val edge = down.position.x < 32.dp.toPx() && slides()
        val swipe = this@pointerInput.swipes(size.height - down.position.y)
        if (!edge && !swipe) return@awaitEachGesture
        var ours = false
        var y = down.position.y
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val finger = event.changes[0]
            if (event.changes.size > 1 && !ours) return@awaitEachGesture
            val moved = finger.position - down.position
            if (!ours && moved.getDistance() > viewConfiguration.touchSlop * 1.5f) {
                // Sideways is a page turn, and a slow start is a held word.
                if (abs(moved.y) < abs(moved.x) * 1.7f || finger.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
                if (!edge && moved.y > 0) return@awaitEachGesture
                ours = true
            }
            if (ours) {
                if (edge) onSlide((y - finger.position.y) / size.height)
                y = finger.position.y
                event.changes.forEach { it.consume() }
            }
            if (event.changes.none { it.pressed }) {
                if (ours && edge) onSlideEnd() else if (ours && -moved.y > 56.dp.toPx()) onSwipeUp()
                return@awaitEachGesture
            }
        }
    }
}
