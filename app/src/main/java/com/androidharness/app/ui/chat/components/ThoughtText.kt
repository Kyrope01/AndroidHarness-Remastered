package com.androidharness.app.ui.chat.components

/**
 * Splits a reasoning transcript into the points a thinking block shows: one bullet per
 * paragraph, a number for each item of an ordered list, and a monospace block for fenced code.
 * Soft-wrapped lines of the same point are joined back together.
 */
internal object ThoughtText {
    private val NUMBERED = Regex("^(\\d{1,9})[.)]\\s+(.+)$")
    private val BULLETED = Regex("^[-*+•]\\s+(.+)$")
    private val HEADING = Regex("^#{1,6}\\s+(.+)$")

    fun items(text: String): List<ThoughtItem> {
        val out = ArrayList<ThoughtItem>()
        var kind = ThoughtKind.Bullet
        var number: String? = null
        var body = StringBuilder()
        var fenced = false
        // A heading stands alone: the line after it starts a new point instead of continuing it.
        var closed = false
        fun flush() {
            val content = body.toString().trim()
            if (content.isNotEmpty()) out += ThoughtItem(kind, number, content)
            kind = ThoughtKind.Bullet
            number = null
            body = StringBuilder()
            closed = false
        }
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.startsWith("```") || line.startsWith("~~~")) {
                // An unterminated fence is still a code block: the stream may be mid-way through it.
                if (fenced) { fenced = false; flush() } else { flush(); fenced = true; kind = ThoughtKind.Code }
                continue
            }
            if (fenced) {
                if (body.isNotEmpty()) body.append('\n')
                body.append(raw.trimEnd())
                continue
            }
            if (line.isEmpty()) { flush(); continue }
            val numbered = NUMBERED.matchEntire(line)
            val bulleted = if (numbered == null) BULLETED.matchEntire(line) else null
            val heading = if (numbered == null && bulleted == null) HEADING.matchEntire(line) else null
            when {
                numbered != null -> {
                    flush()
                    kind = ThoughtKind.Number
                    number = numbered.groupValues[1] + "."
                    body.append(numbered.groupValues[2])
                }
                bulleted != null -> { flush(); body.append(bulleted.groupValues[1]) }
                heading != null -> { flush(); body.append(heading.groupValues[1]); closed = true }
                body.isEmpty() -> body.append(line)
                closed -> { flush(); body.append(line) }
                else -> body.append(' ').append(line)
            }
        }
        flush()
        return out
    }

    /**
     * Parses a transcript that is still streaming. Paragraphs that are certainly finished (a
     * blank line outside any code fence) are parsed once and kept; only the growing tail is
     * parsed again, so a long stream does not re-read everything on every token.
     */
    class Stream {
        private var previous = ""
        private var offset = 0
        private var settled = emptyList<ThoughtItem>()
        private var result = emptyList<ThoughtItem>()

        fun update(text: String): List<ThoughtItem> {
            if (text == previous) return result
            if (!text.startsWith(previous)) {
                offset = 0
                settled = emptyList()
            }
            previous = text
            // The last blank line outside a fence closes a batch; the text after it is still growing.
            var cut = -1
            var fenced = false
            var index = offset
            while (index < text.length) {
                val end = text.indexOf('\n', index).let { if (it < 0) text.length else it }
                val line = text.substring(index, end).trimStart()
                when {
                    line.startsWith("```") || line.startsWith("~~~") -> fenced = !fenced
                    !fenced && line.isEmpty() && end < text.length -> cut = end + 1
                }
                index = end + 1
            }
            if (cut > offset) {
                settled = settled + items(text.substring(offset, cut))
                offset = cut
            }
            result = settled + items(text.substring(offset))
            return result
        }
    }

    /**
     * Removes inline markdown from one point and reports where each styled run lands in the
     * plain text. Unterminated markers stay literal, so a half-streamed `**bold` is not eaten.
     */
    fun inline(text: String): Pair<String, List<ThoughtSpan>> {
        val out = StringBuilder(text.length)
        val spans = ArrayList<ThoughtSpan>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '`' -> {
                    val close = text.indexOf('`', i + 1)
                    if (close < 0) { out.append(c); i++ } else {
                        val start = out.length
                        out.append(text, i + 1, close)
                        if (close > i + 1) spans += ThoughtSpan(start, out.length, ThoughtStyle.Code)
                        i = close + 1
                    }
                }
                c == '*' || c == '_' -> {
                    val double = i + 1 < text.length && text[i + 1] == c
                    val marker = if (double) "$c$c" else "$c"
                    val from = i + marker.length
                    val close = text.indexOf(marker, from)
                    // Underscores inside a word (raw_buf, a_b_c) are not emphasis.
                    val wordStart = c == '_' && i > 0 && text[i - 1].isLetterOrDigit()
                    val wordEnd = c == '_' && close >= 0 && close + 1 < text.length && text[close + 1].isLetterOrDigit()
                    if (close < 0 || close == from || text[from].isWhitespace() || wordStart || wordEnd) {
                        out.append(marker); i = from
                    } else {
                        val start = out.length
                        val (plain, inner) = inline(text.substring(from, close))
                        out.append(plain)
                        spans += ThoughtSpan(start, out.length, if (double) ThoughtStyle.Bold else ThoughtStyle.Italic)
                        inner.forEach { spans += ThoughtSpan(start + it.start, start + it.end, it.style) }
                        i = close + marker.length
                    }
                }
                c == '[' -> {
                    val close = text.indexOf("](", i + 1)
                    val end = if (close >= 0) text.indexOf(')', close + 2) else -1
                    if (close < 0 || end < 0) { out.append(c); i++ } else {
                        out.append(text, i + 1, close)
                        i = end + 1
                    }
                }
                c == '~' && i + 1 < text.length && text[i + 1] == '~' -> {
                    val close = text.indexOf("~~", i + 2)
                    if (close < 0) { out.append(c); i++ } else {
                        out.append(text, i + 2, close)
                        i = close + 2
                    }
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString() to spans
    }
}

internal enum class ThoughtKind { Bullet, Number, Code }

/** [number] is the literal list marker ("1.") of a numbered point, null for every other kind. */
internal data class ThoughtItem(val kind: ThoughtKind, val number: String?, val text: String)

internal enum class ThoughtStyle { Code, Bold, Italic }

/** A styled run of [ThoughtText.inline]'s plain text, as [start, end). */
internal data class ThoughtSpan(val start: Int, val end: Int, val style: ThoughtStyle)
