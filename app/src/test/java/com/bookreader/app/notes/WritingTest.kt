package com.bookreader.app.notes

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WritingTest {
    /** | is the cursor; [ and ] would clash with checklists, so a selection is written between { and }. */
    private fun typed(s: String): Typed {
        if ('|' in s) return Typed(s.replace("|", ""), s.indexOf('|'))
        val a = s.indexOf('{'); val b = s.indexOf('}') - 1
        return Typed(s.replace("{", "").replace("}", ""), a, b)
    }
    private fun Typed.show() = if (start == end) text.substring(0, start) + "|" + text.substring(start) else text.substring(0, start) + "{" + text.substring(start, end) + "}" + text.substring(end)

    private fun enter(s: String): String {
        val at = s.indexOf('|')
        val before = s.replace("|", "")
        return continueList(before, before.substring(0, at) + "\n" + before.substring(at), at + 1)?.show() ?: "unchanged"
    }

    @Test
    fun `lists carry on and end like in a word processor`() {
        assertEquals("1. Fear\n2. |", enter("1. Fear|"))
        assertEquals("Ideas:\n9) one\n10) |", enter("Ideas:\n9) one|"))
        assertEquals("- a\n- |", enter("- a|"))
        assertEquals("  • deep\n  • |", enter("  • deep|"))
        assertEquals("- [x] milk\n- [ ] |", enter("- [x] milk|"))
        assertEquals("1. Fear\n|", enter("1. Fear\n2. |"))
        assertEquals("- [ ] a\n|", enter("- [ ] a\n- [ ] |"))
        assertEquals("the ones after are counted on", "1. a\n2. |\n3. b\n4. c", enter("1. a|\n2. b\n3. c"))
        assertEquals("unchanged", enter("just words|"))
        assertEquals("unchanged", enter("1.5 million|"))
        assertEquals("unchanged", enter("-dash|"))
        assertNull(continueList("1. a", "1. ab", 5))
        assertNull(continueList("1. a", "1. a\n\n", 5))
    }

    @Test
    fun `numbers count on after a line goes and start again after a gap`() {
        assertEquals("1. a\n2. c|", Typed("1. a\n3. c", 9).renumber().show())
        assertEquals("5. a\n6. b\n\n1. x\n2. y|", Typed("5. a\n9. b\n\n1. x\n7. y", 20).renumber().show())
        assertEquals("1. a\n   1. in\n   2. in\n2. b|", Typed("1. a\n   1. in\n   5. in\n7. b", 27).renumber().show())
    }

    @Test
    fun `buttons turn lines into headings lists and checklists and back`() {
        fun press(s: String, style: LineStyle) = typed(s).toggleLines(style).show()
        assertEquals("# Ti|tle", press("Ti|tle", LineStyle.HEADING))
        assertEquals("## Ti|tle", press("# Ti|tle", LineStyle.HEADING))
        assertEquals("Ti|tle", press("## Ti|tle", LineStyle.HEADING))
        assertEquals("1. {one\n2. two}\nthree", press("{one\ntwo}\nthree", LineStyle.NUMBER))
        assertEquals("- [ ] {milk\n- [ ] eggs}", press("{- milk\n1. eggs}", LineStyle.CHECK))
        assertEquals("{milk\neggs}", press("{- [ ] milk\n- [x] eggs}", LineStyle.CHECK))
        assertEquals("  - |a", press("  1. |a", LineStyle.BULLET))
        assertEquals("- |", press("|", LineStyle.BULLET))
        assertEquals("the cursor in the mark goes after it", "1. |a", press("- |a".replace("- |a", "|- a"), LineStyle.NUMBER))
    }

    @Test
    fun `bold and italic go around the words and come off again`() {
        assertEquals("a **{big}** idea", typed("a {big} idea").toggleAround("**").show())
        assertEquals("a {big} idea", typed("a **{big}** idea").toggleAround("**").show())
        assertEquals("a {big} idea", typed("a {**big**} idea").toggleAround("**").show())
        assertEquals("a _|_", typed("a |").toggleAround("_").show())
    }

    @Test
    fun `boxes tick and untick`() {
        assertEquals("x\n- [x] milk", toggleCheck("x\n- [ ] milk", 1))
        assertEquals("x\n- [ ] milk", toggleCheck("x\n- [X] milk", 1))
        assertEquals("not a box stays", "x\n- milk", toggleCheck("x\n- milk", 1))
    }

    @Test
    fun `marks show as styles and plain text has none`() {
        val line = formattedLine("- a **big** and _small_ idea", editing = false)
        assertEquals("• a big and small idea", line.text)
        assertEquals(FontWeight.Bold, line.spanStyles.single { line.text.substring(it.start, it.end) == "big" }.item.fontWeight)
        assertEquals(FontStyle.Italic, line.spanStyles.single { line.text.substring(it.start, it.end) == "small" }.item.fontStyle)
        val editing = formatted("# Title\n- [x] **done**", androidx.compose.ui.graphics.Color.Gray)
        assertEquals("what is written keeps every letter", "# Title\n- [x] **done**", editing.text)
        assertEquals("Title\n☑ done\n☐ milk\n1. one\nsnake_case and 2*3*4", plainNote("# Title\n- [x] **done**\n- [ ] milk\n1. one\nsnake_case and 2*3*4"))
    }
}
