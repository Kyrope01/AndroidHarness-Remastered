package com.kyrope.ahr.agent

import com.kyrope.ahr.core.ChatExperience
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The image tools are described, never ordered, so a vision model never inspects needlessly. */
class ImageToolGuideTest {
    @Test fun theGuideDescribesTheToolsWithoutTellingTheModelToReachForThem() {
        val guide = ChatExperience.imageToolGuide
        assertTrue(guide.contains("already visible to models with image input"))
        for (command in listOf("Inspect the image", "Zoom into", "Always zoom", "Use zoom", "Call view_chat_image")) {
            assertFalse("'$command' should not appear", guide.contains(command))
        }
    }

    @Test fun theImageSettingIsDescribedRatherThanPrescribed() {
        for (frequency in com.kyrope.ahr.data.ImageFrequency.entries) {
            val prompt = ChatExperience.imageFrequencyPrompt(frequency)
            assertFalse("'$frequency' must not command", prompt.contains("must call"))
            assertFalse(prompt.contains("To find it, call"))
        }
    }
}
