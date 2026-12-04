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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity

/**
 * The AH wordmark for the new-conversation screen, drawn from the same geometry as the
 * app's mark: the A's stem, the H's right leg, and the strap that fuses them into one
 * glyph. The letters are not typeset, so they keep the logo's merged joints.
 *
 * It renders as engraved art — a dim gradient that lifts toward the top — with a bright
 * band sweeping horizontally across it on a loop, the way the OpenCode start screen
 * lights its name. The band is clipped to the monogram's own bounds and never rotated,
 * so it always travels in line with the letters.
 *
 * The sweep is a draw-phase read of an infinite clock: frames repaint, never recompose.
 */
@Composable
fun HarnessWordmark(
    modifier: Modifier = Modifier,
    /** Fraction of the available width the monogram spans. */
    fillFraction: Float = 0.88f,
    animate: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val onDark = scheme.surface.luminance() < 0.5f
    val ink = scheme.onSurface
    // Base engraving: present enough to read as the mark, dim enough to stay background art.
    val topInk = ink.copy(alpha = if (onDark) 0.30f else 0.20f)
    val bottomInk = ink.copy(alpha = if (onDark) 0.12f else 0.08f)
    val crest = if (onDark) Color.White else scheme.primary
    val paths = remember { Mark.paths() }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        // The glyphs span 20 of the 24-unit box; solve the scale so they fill the width.
        val scale = with(density) { maxWidth.toPx() } * fillFraction / Mark.GLYPH_WIDTH
        val boxHeight = with(density) { (Mark.VIEWPORT * scale).toDp() }
        val clock: State<Float> = if (animate) {
            rememberInfiniteTransition(label = "wordmarkSweep").animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(SWEEP_PERIOD_MS, easing = LinearEasing), RepeatMode.Restart),
                label = "wordmarkSweepClock",
            )
        } else remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }

        Canvas(Modifier.fillMaxWidth().height(boxHeight)) {
            // Place the 24-unit box centered in the canvas, at the solved scale.
            val origin = Offset(
                (size.width - Mark.VIEWPORT * scale) / 2f,
                (size.height - Mark.VIEWPORT * scale) / 2f,
            )
            val paint = { brush: Brush ->
                withTransform({
                    translate(origin.x, origin.y)
                    scale(scale, scale, pivot = Offset.Zero)
                }) {
                    paths.forEach { drawPath(it, brush) }
                }
            }

            // Engraving: light from above, settling darker toward the baseline.
            paint(
                Brush.verticalGradient(
                    listOf(topInk, bottomInk),
                    startY = origin.y + Mark.TOP * scale,
                    endY = origin.y + Mark.BOTTOM * scale,
                ),
            )

            // The sweep: windowed passes of the same glyphs, aligned to their own bounds.
            val left = origin.x + Mark.LEFT * scale
            val span = Mark.GLYPH_WIDTH * scale
            val travel = span + span * BAND_OVERSCAN * 2f
            val center = left - span * BAND_OVERSCAN + clock.value * travel
            band(paint, left, span, center, span * 0.24f, crest.copy(alpha = crest.alpha * 0.14f))
            band(paint, left, span, center, span * 0.10f, crest.copy(alpha = crest.alpha * 0.45f))
            band(paint, left, span, center, span * 0.045f, crest.copy(alpha = crest.alpha * 0.9f))
        }
    }
}

/** Paints the monogram clipped to a vertical window centered on [center]. */
private fun DrawScope.band(
    paint: (Brush) -> Unit,
    left: Float,
    span: Float,
    center: Float,
    halfWidth: Float,
    color: Color,
) {
    if (center + halfWidth < left || center - halfWidth > left + span) return
    clipRect(
        left = center - halfWidth,
        top = 0f,
        right = center + halfWidth,
        bottom = size.height,
        clipOp = ClipOp.Intersect,
    ) {
        paint(androidx.compose.ui.graphics.SolidColor(color))
    }
}

/** The merged AH monogram in a 24-unit box, same coordinates as HarnessMark's PromptMark. */
private object Mark {
    const val VIEWPORT = 24f
    const val LEFT = 2f
    const val RIGHT = 22f
    const val TOP = 3.64f
    const val BOTTOM = 20.36f
    const val GLYPH_WIDTH = RIGHT - LEFT

    // A with the shared stem: outer leg, counter opening, stem, shoulder.
    private val A_STEM = floatArrayOf(
        2f, 20.36f, 5.6f, 20.36f, 10.69f, 10.99f, 10.69f, 20.36f,
        13.97f, 20.36f, 13.97f, 3.64f, 10.69f, 3.64f,
    )
    // The H's right leg.
    private val H_LEG = floatArrayOf(18.72f, 3.64f, 22f, 3.64f, 22f, 20.36f, 18.72f, 20.36f)
    // The strap: runs from the A's leg all the way across to the H's leg, fusing the pair.
    private val STRAP = floatArrayOf(4.55f, 15.44f, 5.92f, 12.82f, 22f, 12.82f, 22f, 15.44f)

    fun paths(): List<Path> = listOf(A_STEM, H_LEG, STRAP).map { points ->
        Path().apply {
            var i = 0
            while (i < points.size) {
                if (i == 0) moveTo(points[0], points[1]) else lineTo(points[i], points[i + 1])
                i += 2
            }
            close()
        }
    }
}

private const val SWEEP_PERIOD_MS = 3800

/** How far past each edge the band starts and ends, so the loop never pops. */
private const val BAND_OVERSCAN = 0.5f
