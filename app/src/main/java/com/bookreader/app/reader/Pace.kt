package com.bookreader.app.reader

import kotlin.math.ceil

/** Learns how fast this reader goes. A step is one fixed-size stretch of text, or one PDF page. */
class Pace {
    private val recent = ArrayDeque<Double>()
    private var last: Long? = null

    /** Tells it that [steps] were just read. Jumps and long pauses teach nothing. */
    fun turned(atMillis: Long, steps: Double) {
        val spent = last?.let { atMillis - it }
        last = atMillis
        if (spent == null || spent !in 1..MOST_MILLIS || steps <= 0 || steps > 4) return
        recent += spent / 1000.0 / steps
        if (recent.size > 20) recent.removeFirst()
    }

    fun minutesLeft(steps: Double): Int {
        if (steps <= 0) return 0
        val seconds = if (recent.size < 3) DEFAULT_SECONDS else recent.sorted()[recent.size / 2]
        return ceil(steps * seconds / 60 - 1e-6).toInt().coerceAtLeast(1)
    }

    private companion object {
        const val DEFAULT_SECONDS = 40.0
        const val MOST_MILLIS = 120_000L
    }
}
