package com.bookreader.app.reader

import kotlinx.coroutines.flow.StateFlow

/** Where the reader is. [position] can be stored and handed back to [ReaderEngine.goTo]. */
data class Place(
    val position: String,
    /** 0 to 1. */
    val percent: Double,
    val chapter: String? = null,
    /** Which entry of the contents list this is in; -1 when before the first or unknown. */
    val chapterNumber: Int = -1,
    val part: String? = null,
    val step: Double = 0.0,
    val chapterStepsLeft: Double = 0.0,
)

/** One way of putting a book's pages on the screen. */
interface ReaderEngine {
    val place: StateFlow<Place?>
    fun next()
    fun previous()

    /** False when this book has no such place. */
    fun goTo(position: String): Boolean
    suspend fun goToPercent(percent: Double)
}
