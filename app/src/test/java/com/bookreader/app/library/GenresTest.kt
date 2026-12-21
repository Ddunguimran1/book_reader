package com.bookreader.app.library

import org.junit.Assert.assertEquals
import org.junit.Test

class GenresTest {
    private fun tidy(file: String) = tidyName(file).let { "${it.title} | ${it.author}" }

    @Test
    fun `file names become names`() {
        assertEquals("Deep Work | Cal Newport", tidy("_OceanofPDF.com_Deep_Work_-_Cal_Newport"))
        assertEquals("The Prince | Niccolo Machiavelli", tidy("_OceanofPDF.com_The_Prince_-_Niccolo_Machiavelli (1)"))
        assertEquals("Discipline | Ryan Holiday", tidy("_OceanofPDF.com_Discipline_-_Ryan_holiday"))
        assertEquals("Mindset: The New Psychology of Success Up | Carol S Dweck", tidy("_OceanofPDF.com_Mindset__The_New_Psychology_of_Success_Up_-_Carol_S_Dweck"))
        assertEquals("The 48 Laws Of Power | null", tidy("The+48+Laws+Of+Power"))
        assertEquals("The Lessons of History | Durant Will", tidy("Durant Will - The Lessons of History"))
        assertEquals("Make Time | Jake Knapp and John Zeratsky", tidy("_OceanofPDF.com_Make_Time_-_Jake_Knapp_and_John_Zeratsky"))
        assertEquals(
            "The Courage to be Disliked How to Change Your Life and Achieve Real Happiness | Ichiro Kishimi Fumitake Koga",
            tidy("The-Courage-to-be-Disliked-How-to-Change-Your-Life-and-Achieve-Real-Happiness-by-Ichiro-Kishimi-Fumitake-Koga-z-lib.org_.epub_"),
        )
        assertEquals("Prayers of the pious | null", tidy("prayers-of-the-pious"))
    }

    @Test
    fun `proper names are left alone`() {
        for (name in listOf("Moby-Dick", "Catch-22", "Stand by Me", "Tide tables", "1984", "Крепость")) assertEquals("$name | null", tidy(name))
        assertEquals("_", tidyName("_").title)
    }

    @Test
    fun `genres are guessed from what a book is called`() {
        fun guess(title: String, author: String? = null, subjects: String? = null) = guessGenre(title, author, subjects)
        assertEquals(Genre.INFLUENCE, guess("The 48 Laws Of Power"))
        assertEquals(Genre.INFLUENCE, guess("Never Split the Difference: Negotiating as", "Chris Voss"))
        assertEquals(Genre.CRIME, guess("The Psychopath Whisperer", "Kent A Kiehl"))
        assertEquals(Genre.MONEY, guess("The psychology of money", "Morgan Housel"))
        assertEquals(Genre.FOCUS, guess("The Time-Block Planner", "Cal Newport"))
        assertEquals(Genre.PSYCHOLOGY, guess("Thinking, Fast and Slow", "Daniel Kahneman"))
        assertEquals(Genre.FICTION, guess("Alice's Adventures in Wonderland"))
        assertEquals(Genre.FICTION, guess("The Trial", "Franz Kafka", "Fiction; Literary"))
        assertEquals("the title says more than the subjects", Genre.HISTORY, guess("Sapiens", null, "Fiction"))
        assertEquals("a word inside another is not a match", null, guess("Godot's Warning Richly Told"))
        assertEquals(null, guess("Tide tables"))
    }
}
