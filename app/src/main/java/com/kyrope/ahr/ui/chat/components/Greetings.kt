package com.kyrope.ahr.ui.chat.components

import java.util.Calendar
import kotlin.math.abs

/**
 * The line on the new-chat screen.
 *
 * It follows the time of day, and the weekday when the day has a mood of its
 * own, with a few lines that fit any hour. A named user gets their name in
 * some of the lines; the others stay general.
 *
 * The line is picked from a seed, so every new conversation gets a different
 * one.
 */
object Greetings {

    /** The part of the day the line belongs to. */
    enum class Part { MORNING, AFTERNOON, EVENING, NIGHT }

    /**
     * The line for [part].
     *
     * `%s` stands for the user's name. A line without a slot stays general.
     */
    fun forPart(part: Part, name: String?, seed: Int = dayIndex()): String {
        val pool = when (part) {
            Part.MORNING -> MORNING
            Part.AFTERNOON -> AFTERNOON
            Part.EVENING -> EVENING
            Part.NIGHT -> NIGHT
        }
        return fill(pool[abs(seed) % pool.size], name)
    }

    /**
     * The line for a weekday, when the day has a mood of its own.
     * Returns null on a day that shares the plain time-of-day line.
     */
    fun forWeekday(dayOfWeek: Int, name: String?, seed: Int = dayIndex()): String? {
        val pool = when (dayOfWeek) {
            Calendar.MONDAY -> MONDAY
            Calendar.TUESDAY -> TUESDAY
            Calendar.WEDNESDAY -> WEDNESDAY
            Calendar.THURSDAY -> THURSDAY
            Calendar.FRIDAY -> FRIDAY
            Calendar.SATURDAY -> SATURDAY
            Calendar.SUNDAY -> SUNDAY
            else -> return null
        }
        return fill(pool[abs(seed) % pool.size], name)
    }

    /**
     * The line for a new conversation.
     *
     * The time of day leads, the weekday gets a share, and a few lines fit
     * any hour. The [seed] decides which one, so every new chat differs.
     */
    fun pick(name: String?, seed: Int): String {
        val who = name?.trim()?.takeIf { it.isNotEmpty() }
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val weekday = calendar.get(Calendar.DAY_OF_WEEK)
        val roll = abs(seed)
        // The step walks the pools, so two consecutive visits never show the
        // same line: three in five follow the time of day, one in five follows
        // the weekday, and the rest fit any hour.
        val pick = when {
            roll % 5 < 3 -> forPart(partNow(hour), who, roll)
            roll % 5 == 3 -> forWeekday(weekday, who, roll) ?: forPart(partNow(hour), who, roll)
            else -> fill(ANYTIME[roll % ANYTIME.size], who)
        }
        return pick
    }

    /**
     * A fresh seed for one visit to the new-chat screen.
     *
     * The counter walks the pools, so every visit shows another line. It starts
     * from the clock, so reopening the app does not land on the same line as
     * the last visit.
     */
    private val counter = java.util.concurrent.atomic.AtomicInteger(
        (System.currentTimeMillis() / 1000L).toInt(),
    )

    /** The seed for the next visit. */
    fun nextSeed(): Int = counter.incrementAndGet()

    /** The part of the day the clock is in. */
    fun partNow(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Part = when (hour) {
        in 5..11 -> Part.MORNING
        in 12..16 -> Part.AFTERNOON
        in 17..21 -> Part.EVENING
        else -> Part.NIGHT
    }

    /** The line without a name. */
    fun generic(part: Part): String = forPart(part, null)

    /** The weekday's line without a name. */
    fun genericWeekday(dayOfWeek: Int): String? = forWeekday(dayOfWeek, null)

    /** Every line a weekday can show, without a name, so a caller can recognise the one it gets. */
    fun weekdayLines(dayOfWeek: Int): List<String> = when (dayOfWeek) {
        Calendar.MONDAY -> MONDAY
        Calendar.TUESDAY -> TUESDAY
        Calendar.WEDNESDAY -> WEDNESDAY
        Calendar.THURSDAY -> THURSDAY
        Calendar.FRIDAY -> FRIDAY
        Calendar.SATURDAY -> SATURDAY
        Calendar.SUNDAY -> SUNDAY
        else -> emptyList()
    }.map { it.replace(", %s", "").replace(" %s", "").replace("%s", "").replace(" ,", ",").trim() }

    /**
     * Puts the name into the line.
     *
     * A line that has a slot takes the name there. A line without a name
     * drops the slot cleanly, so no placeholder ever shows on the screen.
     */
    private fun fill(template: String, name: String?): String {
        if (!template.contains("%s")) return template
        val who = name?.trim()?.takeIf { it.isNotEmpty() }
            ?: return template
                .replace(", %s", "")
                .replace(" %s", "")
                .replace("%s", "")
                .replace(" ,", ",")
                .replace("?.", "?")
                .trim()
        return template.replace("%s", who)
    }

    /** The day of the year, so the line rotates daily. */
    private fun dayIndex(): Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)

    // --- the lines -----------------------------------------------------------

    private val MORNING = listOf(
        "Good morning",
        "Good morning, %s",
        "Coffee and AHR time?",
        "Rise and shine, %s",
        "Top of the morning, %s",
        "Morning, %s",
        "The day is young",
        "Fresh start",
        "Ready when you are",
        "Sun's up",
        "Early bird, %s",
        "A new day, a clean slate",
        "The world's awake",
        "Morning light, good mood",
        "First coffee or first question?",
        "Hello from the other side of the morning",
        "Let us make something good today",
        "Good morning, %s! Nice to see you.",
        "One more day, one more chance",
        "The morning is yours",
    )

    private val AFTERNOON = listOf(
        "Good afternoon",
        "Good afternoon, %s",
        "Afternoon, %s",
        "The day's halfway",
        "Midday glow",
        "Post-lunch, pre-everything",
        "The afternoon shift",
        "Halfway there",
        "Afternoon, %s. How's it going?",
        "A good time to think",
        "Peak focus hours",
        "Hey, %s, mid-afternoon",
        "The day is still young",
        "Good afternoon, %s! What are we working on?",
        "Afternoon, %s",
        "The sun crossed the sky",
    )

    private val EVENING = listOf(
        "Evening",
        "Evening, %s",
        "Good evening",
        "Good evening, %s",
        "How was your day?",
        "How was your day, %s?",
        "The day is winding down",
        "Evening, %s. You made it through.",
        "Golden hour",
        "Unwind mode",
        "The home stretch",
        "Evening, %s! How was your day?",
        "A quieter hour",
        "That satisfying end-of-day feeling",
        "The lights are on, the day's done",
        "Rest your eyes",
        "Good evening, %s. You made it through.",
        "Evening, %s",
        "The evening is yours",
    )

    private val NIGHT = listOf(
        "Hello, night owl",
        "Good evening, night owl",
        "Burning the midnight oil, %s?",
        "Up late, %s?",
        "Still awake, %s?",
        "The quiet hours",
        "Late night, good company",
        "Everything is closed but us",
        "Night mode",
        "Sleep can wait",
        "One more thing?",
        "Hello, night owl. What are you up to?",
        "Up late, %s",
        "The world is quiet now",
        "Still here, %s",
    )

    private val MONDAY = listOf(
        "Happy Monday", "Happy Monday, %s", "Monday, here we go", "A fresh week, %s",
    )

    private val TUESDAY = listOf(
        "Happy Tuesday", "Happy Tuesday, %s", "Tuesday energy", "Tuesday, %s. Let's do this.",
    )

    private val WEDNESDAY = listOf(
        "Happy Wednesday", "Happy Wednesday, %s", "Midweek, %s", "Over the hump, %s",
    )

    private val THURSDAY = listOf(
        "Happy Thursday", "Happy Thursday, %s", "Almost Friday", "Thursday, %s. One more day.",
    )

    private val FRIDAY = listOf(
        "Happy Friday", "Happy Friday, %s", "That Friday feeling", "That Friday feeling, %s",
        "Weekend loading", "Friday, %s. You made it.",
    )

    private val SATURDAY = listOf(
        "Happy Saturday!", "Happy Saturday, %s", "Saturday, %s", "The weekend, %s",
    )

    private val SUNDAY = listOf(
        "Happy Sunday", "Happy Sunday, %s", "Sunday session?", "Sunday session, %s?",
        "Slow Sunday", "Sunday, %s. No rush.",
    )

    private val ANYTIME = listOf(
        "Hey there",
        "Hey there, %s",
        "Hi, how are you?",
        "Hi %s, how are you?",
        "How's it going?",
        "How's it going, %s?",
        "Back at it!",
        "Back at it, %s",
        "%s returns!",
        "What's on your mind?",
        "What's on your mind, %s?",
        "Welcome back, %s",
        "Greetings, whoever you are",
        "Let's chat incognito",
        "Well, hello",
        "Oh, a human",
        "Made it",
        "Where to begin?",
        "Tell me everything",
        "So, what's the plan?",
        "The floor is yours",
        "Curious minds welcome",
        "Hello, %s. Glad you're here.",
        "What are we doing today?",
    )
}
