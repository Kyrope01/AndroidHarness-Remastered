/*
 * Thinking orbs, vendored from Kraft (https://github.com/burkido/kraft), commit f68489c.
 * Copyright (c) 2026 Burak Karaduman. Licensed under the MIT License; see
 * app/src/main/assets/licenses/kraft.txt. Kraft ports these effects from
 * Libraries.dev (https://github.com/Jakubantalik/Libraries.dev), Copyright (c) 2026
 * Jakub Antalik, MIT License. Changes: package renamed, frozen-time and frame-rate
 * options removed from the shared clock.
 */
package com.androidharness.app.ui.effects.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos

/**
 * The epoch every effect clock shares: the first frame any effect sees is t = 0.
 *
 * The web libraries all read `performance.now()`, so two identical orbs mounted at different
 * moments still move in phase. Sharing one epoch keeps that property.
 */
object EffectClock {
    private const val NO_EPOCH = Long.MIN_VALUE
    private var epochNanos = NO_EPOCH

    /** Seconds since the epoch at the most recent frame any effect observed. */
    var latestSeconds: Double = 0.0
        private set

    internal fun secondsAt(frameTimeNanos: Long): Double {
        if (epochNanos == NO_EPOCH) epochNanos = frameTimeNanos
        latestSeconds = (frameTimeNanos - epochNanos) / 1e9
        return latestSeconds
    }
}

/** An effect's time in seconds. Read [seconds] only inside draw or layout lambdas. */
@Stable
class EffectTime internal constructor(initialSeconds: Double) {
    private val state = mutableDoubleStateOf(initialSeconds)

    val seconds: Double get() = state.doubleValue

    internal fun publish(seconds: Double) {
        state.doubleValue = seconds
    }
}

/**
 * A frame-driven clock on the shared [EffectClock] epoch.
 *
 * Time advances by `dt · speed`, so speed changes never jump, and it holds still while
 * [running] is false (off-screen, backgrounded, paused, reduced motion) and resumes from where it
 * stopped.
 */
@Composable
fun rememberEffectTime(speed: Double = 1.0, running: Boolean = true): EffectTime {
    val time = remember { EffectTime(EffectClock.latestSeconds * speed) }
    val currentSpeed by rememberUpdatedState(speed)
    LaunchedEffect(time, running) {
        if (!running) return@LaunchedEffect
        var seconds = time.seconds
        var lastFrame = Long.MIN_VALUE
        var fresh = seconds == 0.0
        while (true) {
            withFrameNanos { now ->
                val global = EffectClock.secondsAt(now)
                if (fresh) {
                    seconds = global * currentSpeed
                    fresh = false
                } else if (lastFrame != Long.MIN_VALUE) {
                    seconds += (now - lastFrame) / 1e9 * currentSpeed
                }
                lastFrame = now
                time.publish(seconds)
            }
        }
    }
    return time
}

/** JavaScript's `Math.round`: halves go up, unlike Kotlin's roundToLong for negative values. */
fun jsRound(x: Double): Double = kotlin.math.floor(x + 0.5)
