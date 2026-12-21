package com.bookreader.app.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class PaceTest {
    private fun Pace.read(vararg gaps: Long): Pace = apply {
        var t = 1_000_000L
        turned(t, 1.0)
        gaps.forEach { t += it; turned(t, 1.0) }
    }

    @Test
    fun `starts from forty seconds a step`() {
        assertEquals(8, Pace().minutesLeft(12.0))
        assertEquals(1, Pace().minutesLeft(0.2))
        assertEquals(0, Pace().minutesLeft(0.0))
    }

    @Test
    fun `learns from turns`() = assertEquals(4, Pace().read(20_000, 20_000, 20_000, 20_000, 20_000).minutesLeft(12.0))

    @Test
    fun `pauses, jumps and going back teach nothing`() {
        assertEquals(4, Pace().read(20_000, 20_000, 20_000, 121_000, 20_000).minutesLeft(12.0))
        val pace = Pace().read(20_000, 20_000, 20_000)
        pace.turned(1_061_000, 40.0)
        pace.turned(1_062_000, -3.0)
        assertEquals(4, pace.minutesLeft(12.0))
    }
}
