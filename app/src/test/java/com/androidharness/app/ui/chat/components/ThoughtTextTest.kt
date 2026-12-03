package com.androidharness.app.ui.chat.components

import org.junit.Assert.*
import org.junit.Test

class ThoughtTextTest {
    @Test fun paragraphsBecomeBulletsAndWrappedLinesJoinTheirParagraph() {
        val items = ThoughtText.items("Let me analyze this code carefully for subtle bugs.\n\nSecond paragraph\nwrapped line.")
        assertEquals(2, items.size)
        assertTrue(items.all { it.kind == ThoughtKind.Bullet && it.number == null })
        assertEquals("Second paragraph wrapped line.", items[1].text)
        assertEquals(emptyList<ThoughtItem>(), ThoughtText.items("  \n\n "))
    }

    @Test fun orderedListsKeepTheirNumbersAndContinuationLines() {
        val items = ThoughtText.items(
            "1. Type punning: `*(const RenderInstance *)raw_buf` - casting a `uint8_t*` to\n`RenderInstance*` is UB.\n" +
                "2. volatile is not a memory barrier\n3) Third\n- dash bullet\n* star bullet\n• dot bullet")
        assertEquals(6, items.size)
        assertEquals(listOf("1.", "2.", "3."), items.take(3).map { it.number })
        assertTrue(items.take(3).all { it.kind == ThoughtKind.Number })
        assertEquals("Type punning: `*(const RenderInstance *)raw_buf` - casting a `uint8_t*` to `RenderInstance*` is UB.", items[0].text)
        assertEquals(listOf("dash bullet", "star bullet", "dot bullet"), items.drop(3).map { it.text })
        assertTrue(items.drop(3).all { it.kind == ThoughtKind.Bullet })
    }

    @Test fun fencedCodeStaysCodeEvenWhenTheStreamStopsInsideIt() {
        val closed = ThoughtText.items("Intro\n```kotlin\nval x = 1\n  val y = 2\n```\nAfter")
        assertEquals(3, closed.size)
        assertEquals(ThoughtKind.Code, closed[1].kind)
        assertEquals("val x = 1\n  val y = 2", closed[1].text)
        val open = ThoughtText.items("Intro\n~~~\nval x = 1")
        assertEquals(2, open.size)
        assertEquals(ThoughtKind.Code, open[1].kind)
        assertEquals("val x = 1", open[1].text)
    }

    @Test fun headingsStandAloneAndDashesAreNotBullets() {
        val items = ThoughtText.items("## Plan\n-5 is negative\n-- not a bullet")
        assertEquals(listOf("Plan", "-5 is negative -- not a bullet"), items.map { it.text })
    }

    @Test fun inlineMarkdownReportsSpansAndLeavesUnterminatedMarkersLiteral() {
        val (plain, spans) = ThoughtText.inline("Type punning: `uint8_t*` to `RenderInstance*` is **UB**, see *aliasing*.")
        assertEquals("Type punning: uint8_t* to RenderInstance* is UB, see aliasing.", plain)
        assertEquals(listOf(
            ThoughtSpan(14, 22, ThoughtStyle.Code), ThoughtSpan(26, 41, ThoughtStyle.Code),
            ThoughtSpan(45, 47, ThoughtStyle.Bold), ThoughtSpan(53, 61, ThoughtStyle.Italic)), spans)

        val (code, codeSpans) = ThoughtText.inline("`*(const RenderInstance *)raw_buf` - raw_buf and a_b_c stay literal")
        assertEquals("*(const RenderInstance *)raw_buf - raw_buf and a_b_c stay literal", code)
        assertEquals(1, codeSpans.size)

        val (half, halfSpans) = ThoughtText.inline("half streamed **bold and `code")
        assertEquals("half streamed **bold and `code", half)
        assertTrue(halfSpans.isEmpty())

        val (flat, flatSpans) = ThoughtText.inline("[MCP servers | OpenCode](https://opencode.ai) ~~old~~ `x`")
        assertEquals("MCP servers | OpenCode old x", flat)
        assertEquals(listOf(ThoughtSpan(27, 28, ThoughtStyle.Code)), flatSpans)

        val (nested, nestedSpans) = ThoughtText.inline("**bold with `code` inside**")
        assertEquals("bold with code inside", nested)
        assertEquals(listOf(ThoughtSpan(0, 21, ThoughtStyle.Bold), ThoughtSpan(10, 14, ThoughtStyle.Code)), nestedSpans)

        assertEquals("" to emptyList<ThoughtSpan>(), ThoughtText.inline(""))
    }

    @Test fun streamMatchesAFreshParseAtEveryPrefix() {
        val transcript = (1..40).joinToString("\n\n") { index ->
            when (index % 4) {
                0 -> "$index. Numbered point $index with `code` and **bold**\n   that wraps onto a second line."
                1 -> "## Heading $index\nA paragraph under the heading."
                2 -> "```kotlin\nval value$index = $index\n```"
                else -> "A plain point $index that is long enough to be split\ninto two chunks by the stream."
            }
        } + "\n\n```\nunterminated tail"
        val stream = ThoughtText.Stream()
        for (end in 0..transcript.length) {
            val prefix = transcript.substring(0, end)
            assertEquals("prefix of $end characters", ThoughtText.items(prefix), stream.update(prefix))
        }
        // A transcript that is replaced rather than extended starts over.
        assertEquals(ThoughtText.items("Something else\n\nentirely"), stream.update("Something else\n\nentirely"))
        assertEquals(ThoughtText.items("Something else\n\nentirely and more"), stream.update("Something else\n\nentirely and more"))
    }
}
