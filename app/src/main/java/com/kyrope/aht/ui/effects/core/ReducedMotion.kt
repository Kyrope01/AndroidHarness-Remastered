/*
 * Reduced-motion check for the beam effects, vendored from Kraft (commit f68489c) and merged
 * into one Android implementation like the orbs did. Copyright (c) 2026 Burak Karaduman.
 * Licensed under the MIT License; see app/src/main/assets/licenses/kraft.txt.
 * Libraries.dev (https://github.com/Jakubantalik/Libraries.dev), Copyright (c) 2026
 * Jakub Antalik, MIT License.
 * Changes: package renamed; only the Android implementation, reading the same
 * ANIMATOR_DURATION_SCALE the rest of the app uses for reduced motion.
 */
package com.kyrope.aht.ui.effects.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Android's "Remove animations" accessibility switch sets the animator duration scale to 0. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
}
