package com.kyrope.ahr.ui.chat.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** The line under the mark follows the time of day and the weekday. */
class GreetingsTest {
    @Test fun thePartOfTheDayFollowsTheClock() {
        assertEquals(Greetings.Part.MORNING, Greetings.partNow(5))
        assertEquals(Greetings.Part.MORNING, Greetings.partNow(11))
        assertEquals(Greetings.Part.AFTERNOON, Greetings.partNow(12))
        assertEquals(Greetings.Part.AFTERNOON, Greetings.partNow(16))
        assertEquals(Greetings.Part.EVENING, Greetings.partNow(17))
        assertEquals(Greetings.Part.EVENING, Greetings.partNow(21))
        assertEquals(Greetings.Part.NIGHT, Greetings.partNow(22))
        assertEquals(Greetings.Part.NIGHT, Greetings.partNow(4))
    }

    @Test fun aNamedUserGetsTheirNameInTheLinesThatHaveASlot() {
        // Some lines greet by name and some stay general, so the name shows
        // often but the screen never reads like a form.
        val lines = (0..40).map { Greetings.pick("Sam", it) }
        assertTrue(lines.any { it.contains("Sam") })
        assertTrue(lines.any { !it.contains("Sam") })
        assertTrue(lines.none { it.contains("%s") })
    }

    @Test fun anUnnamedUserGetsALineWithoutAName() {
        for (part in Greetings.Part.entries) {
            val line = Greetings.forPart(part, null)
            assertFalse("no placeholder should be left: $line", line.contains("%s"))
            assertTrue(line.isNotBlank())
        }
        val line = Greetings.forPart(Greetings.Part.MORNING, "   ")
        assertFalse(line.contains("%s"))
    }

    @Test fun aBlankNameNeverLeaksAPlaceholder() {
        for (part in Greetings.Part.entries) {
            assertFalse(Greetings.forPart(part, "").contains("%s"))
        }
    }

    @Test fun theWeekdayHasItsOwnLineOnTheDaysThatHaveOne() {
        // The weekday line rotates through that day's own lines, so it does not
        // always name the day; it always comes from that day's set.
        for (day in listOf(Calendar.MONDAY, Calendar.FRIDAY, Calendar.SUNDAY)) {
            val line = Greetings.genericWeekday(day)!!
            assertTrue("day $day: $line", line in Greetings.weekdayLines(day))
        }
    }

    @Test fun everyWeekdayHasItsOwnLine() {
        for (day in listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
            Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY)) {
            assertTrue("day $day", Greetings.genericWeekday(day)!!.isNotBlank())
        }
    }

    @Test fun thePoolRotatesSoAWeekOfLinesDoesNotRepeatOneEntry() {
        val today = Calendar.getInstance()
        val week = (0..6).map { offset ->
            Greetings.pick(null, offset)
        }
        assertTrue(week.toSet().size >= 3)
    }
}
