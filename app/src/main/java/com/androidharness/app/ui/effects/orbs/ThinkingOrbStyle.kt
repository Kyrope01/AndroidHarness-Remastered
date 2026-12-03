package com.androidharness.app.ui.effects.orbs

import com.androidharness.app.data.ThinkingOrbStyle

/** The orb a saved style stands for. */
internal val ThinkingOrbStyle.state: OrbState
    get() = when (this) {
        ThinkingOrbStyle.ORBITS -> OrbState.Working
        ThinkingOrbStyle.GLOBE -> OrbState.Searching
        ThinkingOrbStyle.RUBIK -> OrbState.Solving
        ThinkingOrbStyle.WAVE -> OrbState.Listening
        ThinkingOrbStyle.WEB -> OrbState.Connecting
        ThinkingOrbStyle.BRAID -> OrbState.Weaving
        ThinkingOrbStyle.RIBBON -> OrbState.Composing
        ThinkingOrbStyle.RING -> OrbState.Breathing
        ThinkingOrbStyle.MORPH -> OrbState.Shaping
    }
