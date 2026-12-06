/*
 * Thinking orbs, vendored from Kraft (https://github.com/burkido/kraft), commit f68489c.
 * Copyright (c) 2026 Burak Karaduman. Licensed under the MIT License; see
 * app/src/main/assets/licenses/kraft.txt. Kraft ports these effects from
 * Libraries.dev (https://github.com/Jakubantalik/Libraries.dev), Copyright (c) 2026
 * Jakub Antalik, MIT License. Changes: package renamed, the Android reduced-motion
 * actual merged into one file; the reduced-motion freeze itself was removed.
 */
package com.kyrope.ahr.ui.effects.core

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf

/** The web libraries' `theme` prop: `auto` follows the host, `dark` / `light` pin one. */
enum class EffectTheme { Auto, Light, Dark }

/** What [EffectTheme.Auto] resolves to below this point; `null` falls back to the system setting. */
val LocalEffectDarkTheme = compositionLocalOf<Boolean?> { null }

@Composable
@ReadOnlyComposable
fun EffectTheme.isDark(): Boolean = when (this) {
    EffectTheme.Dark -> true
    EffectTheme.Light -> false
    EffectTheme.Auto -> LocalEffectDarkTheme.current ?: isSystemInDarkTheme()
}
