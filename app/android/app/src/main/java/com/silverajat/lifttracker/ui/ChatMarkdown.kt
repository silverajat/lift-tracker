package com.silverajat.lifttracker.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * The markdown GPT replies with, as styled text: **bold**, *italic*, `code`, # headings and - bullets.
 * Anything else is left as it is.
 */
object ChatMarkdown {
    private val heading = Regex("""^\s{0,3}#{1,6}\s+(.*?)\s*#*\s*$""")
    private val bullet = Regex("""^(\s*)[-*+]\s+(.*)$""")
    private val rule = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
    private val inline = Regex(
        """(`([^`\n]+)`)""" +                                        // 1, 2: code
            """|(\*\*(.+?)\*\*)""" +                                 // 3, 4: bold
            """|(__(.+?)__)""" +                                     // 5, 6: bold
            """|((?<![\w*])\*(?![\s*])(.+?)(?<![\s*])\*(?![\w*]))""" + // 7, 8: italic
            """|((?<![\w_])_(?![\s_])(.+?)(?<![\s_])_(?![\w_]))""",    // 9, 10: italic, not snake_case
    )
    private val bold = SpanStyle(fontWeight = FontWeight.Bold)
    private val italic = SpanStyle(fontStyle = FontStyle.Italic)
    private val code = SpanStyle(fontFamily = FontFamily.Monospace)

    fun render(text: String): AnnotatedString = buildAnnotatedString {
        val lines = text.lines()
        lines.forEachIndexed { i, line ->
            when {
                rule.matches(line) -> {}
                heading.matches(line) -> withStyle(bold) { inline(heading.find(line)!!.groupValues[1]) }
                bullet.matches(line) -> {
                    val m = bullet.find(line)!!
                    append(m.groupValues[1]); append("• "); inline(m.groupValues[2])
                }
                else -> inline(line)
            }
            if (i < lines.lastIndex && !rule.matches(line)) append('\n')
        }
    }

    private fun AnnotatedString.Builder.inline(s: String) {
        var at = 0
        for (m in inline.findAll(s)) {
            append(s.substring(at, m.range.first))
            val g = m.groups
            when {
                g[1] != null -> withStyle(code) { append(g[2]!!.value) }
                g[3] != null -> withStyle(bold) { inline(g[4]!!.value) }
                g[5] != null -> withStyle(bold) { inline(g[6]!!.value) }
                g[7] != null -> withStyle(italic) { inline(g[8]!!.value) }
                else -> withStyle(italic) { inline(g[10]!!.value) }
            }
            at = m.range.last + 1
        }
        append(s.substring(at))
    }
}
