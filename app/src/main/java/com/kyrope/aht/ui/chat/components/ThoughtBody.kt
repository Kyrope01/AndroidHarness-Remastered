package com.kyrope.aht.ui.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyrope.aht.ui.theme.HarnessMono
import com.kyrope.aht.ui.theme.LocalChatLayout
import kotlin.math.roundToInt
import com.kyrope.aht.ui.theme.HarnessRoundedShape

/*
 * Geometry of a thinking body. The rail runs under the right half of the header orb; a marker
 * (bullet or tool icon) sits on it with a break in the line, and text starts a little to its right.
 */
internal val ThoughtRailX = 8.dp
internal val ThoughtTextX = 23.dp
private val ThoughtRailGap = 14.dp
private val ThoughtNumberGap = 5.dp

/** Space above a point of reasoning, and above a web or tool row. */
internal val ThoughtPointSpacing = 6.dp
internal val ThoughtToolSpacing = 12.dp

/** Reasoning is supporting evidence: one step below the answer's size, with the reader's line spacing. */
@Composable
internal fun thoughtBodyStyle(): TextStyle = MaterialTheme.typography.bodyMedium.let {
    it.copy(lineHeight = it.fontSize * LocalChatLayout.current.lineSpacing)
}

/**
 * The ink of everything in a thinking body: the points, the commentary and the web rows. Reasoning
 * is supporting text, so it sits a little below the answer in contrast — the variant ink at 80%
 * over whatever is behind it. That reads as darker in a dark theme and as a softer grey in a light
 * one, so the thinking recedes in both.
 */
@Composable
internal fun thoughtTextColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)

/** Height of one line of reasoning, so a marker can sit on the first line's centre. */
@Composable
internal fun thoughtLineHeight(): Dp = with(LocalDensity.current) { thoughtBodyStyle().lineHeight.toDp() }

/**
 * One row of a thinking body: an optional marker on the rail, then the row's content.
 * [spacing] is the room above the row, and the rail runs through it so consecutive rows join up.
 */
@Composable
internal fun ThoughtRow(
    marker: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val lineHeight = thoughtLineHeight()
    val rail = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.fillMaxWidth().drawBehind {
        // A marker breaks the rail above and below itself; the first row has no rail above it.
        val start = if (marker == null) 0f
            else (spacing.toPx() + lineHeight.toPx() / 2 + ThoughtRailGap.toPx()).roundToInt().toFloat()
        if (size.height <= start) return@drawBehind
        val left = (ThoughtRailX.toPx() - 0.5.dp.toPx()).roundToInt().toFloat()
        val right = (ThoughtRailX.toPx() + 0.5.dp.toPx()).roundToInt().toFloat()
        drawRect(rail, Offset(left, start), Size(right - left, size.height - start))
    }) {
        if (spacing > 0.dp) Spacer(Modifier.height(spacing))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(ThoughtRailX * 2).height(lineHeight), contentAlignment = Alignment.Center) { marker?.invoke() }
            Spacer(Modifier.width(ThoughtTextX - ThoughtRailX * 2))
            content()
        }
    }
}

/** A bullet, a numbered point or a code block of a reasoning transcript. */
@Composable
internal fun ThoughtPoint(item: ThoughtItem, widestNumber: String, modifier: Modifier = Modifier, spacing: Dp = 0.dp) {
    val style = thoughtBodyStyle()
    val color = thoughtTextColor()
    when (item.kind) {
        ThoughtKind.Bullet -> ThoughtRow({ BulletDot() }, modifier, spacing) {
            ReasoningText(item.text, style, color, Modifier.weight(1f))
        }
        ThoughtKind.Number -> ThoughtRow(null, modifier, spacing) {
            NumberMarker(item.number.orEmpty(), widestNumber, style, color)
            ReasoningText(item.text, style, color, Modifier.weight(1f))
        }
        ThoughtKind.Code -> ThoughtRow(null, modifier, spacing) {
            Text(item.text, Modifier.weight(1f), style = style.copy(fontFamily = HarnessMono), color = color)
        }
    }
}

@Composable
private fun BulletDot() {
    Box(Modifier.size(5.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .85f), HarnessRoundedShape))
}

/**
 * The list number hangs left of the text column, so wrapped lines align under the point itself.
 * Every number of one transcript reserves the width of its widest ("10." over "9."), so the
 * points line up.
 */
@Composable
private fun NumberMarker(number: String, widest: String, style: TextStyle, color: Color) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val width = remember(widest, style, density) {
        with(density) { measurer.measure(AnnotatedString(widest.ifEmpty { number }), style).size.width.toDp() }
    }
    Text(number, Modifier.width(width + ThoughtNumberGap), style = style, color = color)
}

/** Reasoning text with its inline markdown: bold, italic and code in small rounded chips. */
@Composable
internal fun ReasoningText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val (plain, spans) = remember(text) { ThoughtText.inline(text) }
    val annotated = remember(plain, spans) {
        buildAnnotatedString {
            append(plain)
            spans.forEach { span ->
                addStyle(
                    when (span.style) {
                        ThoughtStyle.Code -> SpanStyle(fontFamily = HarnessMono, fontSize = style.fontSize * CodeScale)
                        ThoughtStyle.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
                        ThoughtStyle.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
                    },
                    span.start, span.end,
                )
            }
        }
    }
    val code = remember(spans) { spans.filter { it.style == ThoughtStyle.Code } }
    val chip = MaterialTheme.colorScheme.surfaceContainerHigh
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        annotated,
        modifier.drawBehind { layout?.let { drawCodeChips(it, code, chip, style) } },
        style = style,
        color = color,
        onTextLayout = { layout = it },
    )
}

/** Code is set a little smaller than the prose around it, as in the reference. */
private const val CodeScale = 0.86f

/** Rounded chip behind every line a code span covers, following the text's own line breaks. */
private fun DrawScope.drawCodeChips(layout: TextLayoutResult, code: List<ThoughtSpan>, color: Color, style: TextStyle) {
    if (code.isEmpty()) return
    val height = style.fontSize.toPx() * CodeScale * 1.7f
    val radius = CornerRadius(6.dp.toPx())
    val padding = 5.dp.toPx()
    for (line in 0 until layout.lineCount) {
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line, visibleEnd = true)
        for (span in code) {
            val from = maxOf(span.start, start)
            val to = minOf(span.end, end)
            if (from >= to) continue
            // A chip never hangs outside the text column, even at the start or end of a line.
            val left = (layout.getBoundingBox(from).left - padding).coerceAtLeast(0f)
            val right = (layout.getBoundingBox(to - 1).right + padding).coerceAtMost(layout.size.width.toFloat())
            val middle = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2
            drawRoundRect(color, Offset(left, middle - height / 2), Size(right - left, height), radius)
        }
    }
}
