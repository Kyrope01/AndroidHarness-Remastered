package com.kyrope.ahr.ui.chat.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every visit to the new-chat screen shows another line. */
class GreetingsRotationTest {
    @Test fun everySeedGivesALine() {
        for (seed in 0..200) {
            val line = Greetings.pick("Sam", seed)
            assertTrue("seed $seed", line.isNotBlank())
            assertTrue("seed $seed", !line.contains("%s"))
        }
    }

    @Test fun consecutiveVisitsShowDifferentLines() {
        val lines = (0..40).map { Greetings.pick("Sam", it) }
        // Two visits in a row never repeat the same line.
        lines.zipWithNext().forEach { (first, second) ->
            assertNotEquals("'$first' repeated", first, second)
        }
    }

    @Test fun aFreshSeedIsDifferentEveryTime() {
        val seeds = (0..50).map { Greetings.nextSeed() }
        assertEquals(seeds.size, seeds.toSet().size)
    }

    @Test fun theNameIsKeptOutWhenTheUserHasNone() {
        for (seed in 0..40) {
            val line = Greetings.pick(null, seed)
            assertTrue("seed $seed: $line", !line.contains("Sam"))
            assertTrue("seed $seed: $line", !line.contains("%s"))
        }
    }
}
