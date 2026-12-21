package com.bookreader.app.library

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign

/** Fewer than three books cannot go round without showing the same one twice. */
internal fun goesRound(count: Int) = count >= 3

/** How many books [index] sits from the middle when the row is at [position]. */
internal fun offsetOf(index: Int, position: Float, count: Int): Float {
    if (!goesRound(count)) return index - position
    val half = count / 2f
    return (index - position + half).mod(count.toFloat()) - half
}

internal fun indexAt(position: Float, count: Int): Int =
    if (goesRound(count)) position.roundToInt().mod(count) else position.roundToInt().coerceIn(0, maxOf(0, count - 1))

/** Where the row comes to rest. [velocity] is in books per second. */
internal fun settle(start: Float, end: Float, velocity: Float, count: Int): Float {
    val moved = end - start
    val rest = when {
        abs(velocity) > 1f -> if (velocity > 0) ceil(end) else floor(end)
        abs(moved) in 0.12f..0.5f -> start.roundToInt() + sign(moved)
        else -> end.roundToInt().toFloat()
    }
    return if (goesRound(count)) rest else rest.coerceIn(0f, maxOf(0f, count - 1f))
}

/** How much taller a book is drawn [x] from the middle, given half the stage's width. */
internal fun bend(x: Float, halfWidth: Float): Float {
    val k = x / halfWidth
    return 1 + 0.38f * k * k
}
