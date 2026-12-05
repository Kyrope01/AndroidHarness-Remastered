/*
 * Frozen clock hook for Kraft's beam effects (vendored, commit f68489c).
 * The app never sets this; [com.kyrope.aht.ui.effects.core.rememberEffectTime] runs live.
 * It exists so the beams keep Kraft's own snapshot/testing seam intact.
 * Copyright (c) 2026 Burak Karaduman. Licensed under the MIT License; see
 * app/src/main/assets/licenses/kraft.txt.
 */
package com.kyrope.aht.ui.effects.core

import androidx.compose.runtime.staticCompositionLocalOf

/** Pins every beam clock below it to a fixed engine time in seconds, or `null` to run live. */
val LocalEffectFrozenTime = staticCompositionLocalOf<Double?> { null }
