package com.kyrope.aht.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.kyrope.aht.ui.theme.GoogleSans

/**
 * The AH wordmark for the new-conversation screen: "AH" set enormous in Google Sans
 * Black, drawn dim and engraved, with a bright band sweeping across it on a loop the
 * way the OpenCode start screen lights its name. The band is three clipped passes of
 * the same glyphs (wide and faint, narrower and stronger, a slim crest), rotated a
 * little so it reads as a light beam rather than a wipe.
 *
 * The sweep is a draw-phase read of an infinite clock: a frame repaints, never
 * recomposes, and nothing here allocates per frame beyond the clip rectangles.
 */
@Composable
fun HarnessWordmark(
    modifier: Modifier = Modifier,
    text: String = "AH",
    /** Fraction of the available width the letters fill. */
    fillFraction: Float = 0.86f,
    animate: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val onDark = scheme.surface.luminance() < 0.5f
    val ink = scheme.onSurface
    val body = ink.copy(alpha = if (onDark) 0.20f else 0.14f)
    val crest = if (onDark) Color.White else scheme.primary

    val measurer = rememberTextMeasurer(cacheSize = 2)
    val style = remember {
        TextStyle(fontFamily = GoogleSans, fontWeight = FontWeight.Black)
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val target = with(density) { maxWidth.toPx() } * fillFraction
        val layout = remember(target, text, style) {
            val probe = measurer.measure(text, style.copy(fontSize = 100.sp))
            val scale = if (probe.size.width > 0) target / probe.size.width else 1f
            measurer.measure(text, style.copy(fontSize = (100f * scale).sp))
        }
        val clock: State<Float> = if (animate) {
            rememberInfiniteTransition(label = "wordmarkSweep").animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(SWEEP_PERIOD_MS, easing = LinearEasing), RepeatMode.Restart),
                label = "wordmarkSweepClock",
            )
        } else remember { androidx.compose.runtime.mutableFloatStateOf(0.62f) }
        val heightDp = with(density) { layout.size.height.toDp() }

        Canvas(Modifier.fillMaxWidth().height(heightDp)) {
            val left = (size.width - layout.size.width) / 2f
            drawText(layout, color = body, topLeft = Offset(left, 0f))
            // Wide, soft, then a slim crest: the same glyphs painted through three windows.
            val halfBand = size.width * 0.20f
            val travel = size.width + halfBand * 4f
            val center = clock.value * travel - halfBand * 2f
            rotate(degrees = -14f, pivot = Offset(size.width / 2f, size.height / 2f)) {
                band(layout, left, center, halfBand, crest.copy(alpha = 0.10f))
                band(layout, left, center, halfBand * 0.62f, crest.copy(alpha = 0.22f))
                band(layout, left, center, halfBand * 0.26f, crest.copy(alpha = 0.85f))
            }
        }
    }
}

/** Repaints [layout] clipped to a vertical window centered on [center]. */
private fun DrawScope.band(
    layout: androidx.compose.ui.text.TextLayoutResult,
    left: Float,
    center: Float,
    halfWidth: Float,
    color: Color,
) {
    val from = center - halfWidth
    val to = center + halfWidth
    if (to < 0f || from > size.width) return
    clipRect(
        left = from,
        top = 0f,
        right = to,
        bottom = size.height,
        clipOp = ClipOp.Intersect,
    ) {
        drawText(layout, color = color, topLeft = Offset(left, 0f))
    }
}

private const val SWEEP_PERIOD_MS = 3600
