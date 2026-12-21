package com.bookreader.app.library

import org.junit.Assert.assertEquals
import org.junit.Test

class CarouselMathTest {
    @Test
    fun `three or more books go round`() {
        assertEquals(-1f, offsetOf(6, 0f, 7))
        assertEquals(1f, offsetOf(1, 0f, 7))
        assertEquals(1f, offsetOf(0, 6f, 7))
        assertEquals(0f, offsetOf(3, 703f, 7))
        assertEquals(0f, offsetOf(3, -4f, 7))
    }

    @Test
    fun `one or two books do not repeat`() {
        assertEquals(1f, offsetOf(1, 0f, 2))
        assertEquals(-1f, offsetOf(0, 1f, 2))
        assertEquals(0f, offsetOf(0, 0f, 1))
    }

    @Test
    fun `a small push moves one book and a tiny one returns`() {
        assertEquals(1f, settle(0f, 0.2f, 0f, 7))
        assertEquals(-1f, settle(0f, -0.2f, 0f, 7))
        assertEquals(0f, settle(0f, 0.1f, 0f, 7))
        assertEquals(3f, settle(0f, 2.7f, 0f, 7))
    }

    @Test
    fun `a flick moves on even when short, and never past where it was heading`() {
        assertEquals(1f, settle(0f, 0.05f, 1.5f, 7))
        assertEquals(-1f, settle(0f, -0.05f, -1.5f, 7))
        assertEquals(0f, settle(0f, 0.3f, -1.5f, 7))
        assertEquals(3f, settle(0f, 2.6f, 1.5f, 7))
    }

    @Test
    fun `the row ends with one or two books`() {
        assertEquals(0f, settle(0f, -0.9f, 0f, 2))
        assertEquals(1f, settle(0f, 0.9f, 0f, 2))
        assertEquals(0f, settle(0f, 0.9f, 0f, 1))
        assertEquals(0f, settle(0f, 0.5f, 0f, 0))
    }

    @Test
    fun `books grow toward the edges`() {
        assertEquals(1f, bend(0f, 195f))
        assertEquals(1.38f, bend(195f, 195f), 0.001f)
        assertEquals(bend(-90f, 195f), bend(90f, 195f))
    }

    @Test
    fun `the chosen book is the nearest one`() {
        assertEquals(6, indexAt(-1f, 7))
        assertEquals(0, indexAt(6.6f, 7))
        assertEquals(1, indexAt(1.3f, 2))
        assertEquals(0, indexAt(-0.4f, 2))
    }
}
