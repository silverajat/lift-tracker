package com.silverajat.lifttracker.ui

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownTest {
    @Test fun boldLosesItsStars() {
        val a = ChatMarkdown.render("Eat **120 g** of rice")
        assertEquals("Eat 120 g of rice", a.text)
        val s = a.spanStyles.single()
        assertEquals(FontWeight.Bold, s.item.fontWeight)
        assertEquals("120 g", a.text.substring(s.start, s.end))
    }

    @Test fun headingsBulletsItalicsAndCode() {
        val a = ChatMarkdown.render("## Plan\n- **Lunch:** dal\n* *optional* `ghee`\n---\nmeal_plan stays")
        assertEquals("Plan\n• Lunch: dal\n• optional ghee\nmeal_plan stays", a.text)
        assertTrue(a.spanStyles.any { it.item.fontStyle == FontStyle.Italic && a.text.substring(it.start, it.end) == "optional" })
        assertTrue(a.spanStyles.none { a.text.substring(it.start, it.end).contains("plan stays") })
    }

    @Test fun loneStarsStay() {
        assertEquals("2 * 3 = 6", ChatMarkdown.render("2 * 3 = 6").text)
    }
}
