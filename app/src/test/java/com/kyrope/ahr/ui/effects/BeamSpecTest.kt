package com.kyrope.ahr.ui.effects

import com.kyrope.ahr.ui.effects.beam.BeamSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the vendored BorderBeam spec: the assistant's glow styles are only ever as good as the
 * bundled beam-spec.json, which is copied out of Kraft's Gradle resources at vendoring time.
 */
class BeamSpecTest {

    private val bytes = File("src/main/assets/beam-spec.json").readBytes()

    @Test
    fun `bundled beam spec decodes`() {
        val spec = BeamSpec.load(bytes)
        listOf("sm", "md", "line", "pulse-outside", "pulse-inner").forEach { size ->
            assertNotNull("sizePresets[\"$size\"]", spec.sizePresets[size])
            assertNotNull("sizeThemePresets[\"$size\"][\"dark\"]", spec.sizeThemePresets[size]?.get("dark"))
            assertNotNull("sizeThemePresets[\"$size\"][\"light\"]", spec.sizeThemePresets[size]?.get("light"))
        }
        listOf("colorful", "mono", "ocean", "sunset").forEach { palette ->
            assertTrue("palette $palette", spec.palettes.border[palette]!!.border.isNotEmpty())
        }
        assertEquals("palette selection used by the assistant glow", setOf("colorful", "mono", "ocean", "sunset"),
            spec.palettes.border.keys)
        assertEquals(setOf("dark", "light"), spec.pulse.outside.keys)
        assertEquals(setOf("dark", "light"), spec.pulse.inner.keys)
        assertEquals(setOf("pulse-outside", "pulse-inner"), spec.pulse.huePeriod.keys)
        assertEquals(setOf("colorful", "mono", "ocean", "sunset"), spec.line.bloomGradients.keys)
        assertEquals(setOf("dark", "light"), spec.rotate.whiteGradientStops.keys)
    }
}
