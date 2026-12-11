package com.kyrope.ahr.ui.chat

import com.kyrope.ahr.data.AppSettings
import com.kyrope.ahr.data.SteeringMode
import com.kyrope.ahr.ui.settings.SettingsPage
import com.kyrope.ahr.ui.settings.settingsDeepLink
import com.kyrope.ahr.ui.settings.settingsDeepLinkAnchor
import com.kyrope.ahr.ui.settings.settingsTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunTipsTest {
    private val settings = AppSettings()

    @Test fun idsAreUnique() {
        assertEquals(RunTips.all.size, RunTips.all.map { it.id }.toSet().size)
    }

    @Test fun turningTipsOffShowsNothing() {
        assertNull(RunTips.next(settings.copy(runTipsEnabled = false)))
    }

    @Test fun rotationVisitsEveryFittingTipBeforeRepeating() {
        val seen = mutableListOf<String>()
        var cursor = 0
        repeat(RunTips.all.size) {
            val (tip, next) = RunTips.next(settings, cursor)!!
            seen += tip.id
            cursor = next
        }
        val fitting = RunTips.all.filter { it.relevant(settings) }.map { it.id }
        assertEquals(fitting.toSet(), seen.toSet())
        assertEquals(fitting, seen.take(fitting.size))
    }

    @Test fun everyTipIsEligibleInTheUnifiedMode() {
        val seen = generateSequence(0) { cursor ->
            RunTips.next(settings, cursor)?.second
        }.take(RunTips.all.size).map { RunTips.next(settings, it)?.first }.mapNotNull { it?.id }.toSet()
        assertTrue("permissions" in seen && "plan" in seen)
        assertTrue("chat_agents" in seen)
    }

    @Test fun tipsForThingsAlreadyOnAreSkipped() {
        val auto = RunTips.all.filter { it.relevant(settings) }.map { it.id }
        assertTrue("steer_auto" in auto && "steer_after" !in auto)
        val after = RunTips.all.filter { it.relevant(settings.copy(steeringMode = SteeringMode.AFTER_TASK, rumbleEnabled = true)) }.map { it.id }
        assertTrue("steer_after" in after && "steer_auto" !in after && "rumble" !in after)
    }

    @Test fun cursorWrapsAround() {
        val (_, next) = RunTips.next(settings, RunTips.all.size - 1)!!
        assertTrue(next in 0 until RunTips.all.size)
        assertNotEquals(null, RunTips.next(settings, -7))
    }

    @Test fun settingsLinksOpenThePageAndControl() {
        for (tip in RunTips.all) {
            val page = tip.page ?: continue
            val target = settingsTarget(page, tip.anchor)
            assertEquals(page, settingsDeepLink(target))
            assertEquals(tip.anchor, settingsDeepLinkAnchor(target))
        }
        assertEquals(SettingsPage.AGENT, settingsDeepLink(settingsTarget(SettingsPage.AGENT)))
        assertNull(settingsDeepLinkAnchor(settingsTarget(SettingsPage.AGENT)))
        assertNull(settingsDeepLink("page:NOPE:0"))
    }
}
