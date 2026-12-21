package com.bookreader.app.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

/** Lets something grow only to a share of the space it is offered. */
fun Modifier.layoutAtMost(fraction: Float) = layout { measurable, limits ->
    val max = (limits.maxHeight * fraction).toInt()
    val placed = measurable.measure(limits.copy(minHeight = 0, maxHeight = max))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/** Stops a touch on a window's empty parts from reaching the page underneath. */
fun Modifier.keepTouches() = pointerInput(Unit) { detectTapGestures {} }
