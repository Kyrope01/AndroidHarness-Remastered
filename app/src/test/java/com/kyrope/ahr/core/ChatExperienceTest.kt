package com.kyrope.ahr.core

import org.junit.Assert.*
import org.junit.Test

class ChatExperienceTest {
    @Test fun titlesUseTheUsersWordsWithoutAttachmentBodies() {
        assertEquals("Help me brainstorm an idea", ChatExperience.title("  Help me\nbrainstorm an idea  "))
        assertEquals("Review this", ChatExperience.title("Review this\n\n[Attached file: notes.txt (text/plain, 12 B)]\n```\nprivate text\n```"))
        assertEquals(72, ChatExperience.title("x".repeat(100)).length)
    }

    @Test fun chatModelLabelsDropProviderPrefixes() {
        assertEquals("deepseek-v4", ChatExperience.modelLabel("deepseek/deepseek-v4"))
        assertEquals("llama-3.1-70b", ChatExperience.modelLabel("meta-llama/llama-3.1-70b"))
        assertEquals("gpt-5", ChatExperience.modelLabel("gpt-5"))
        assertNull(ChatExperience.modelLabel(null))
        assertNull(ChatExperience.modelLabel("/"))
    }

    @Test fun answerHasImageSeesMarkdownBareAndComponentPictures() {
        assertTrue(ChatExperience.answerHasImage("Intro\n\n![Eiffel Tower](https://example.com/tower.jpg)"))
        assertTrue(ChatExperience.answerHasImage("![Upload](harness-image:img_1)"))
        assertTrue(ChatExperience.answerHasImage("Look:\nhttps://example.com/photo.webp\n"))
        assertTrue(ChatExperience.answerHasImage("```harness-ui\n{\"type\":\"profile\",\"name\":\"A\",\"image\":\"https://example.com/a.png\"}\n```"))
        assertTrue(ChatExperience.answerHasImage("```harness-ui\n{\"type\": \"gallery\",\"images\":[]}\n```"))
        assertFalse(ChatExperience.answerHasImage("Plain answer with a [link](https://example.com/page)."))
    }

    @Test fun alwaysImagePromptStatesThePictureSetting() {
        val always = ChatExperience.imageFrequencyPrompt(com.kyrope.ahr.data.ImageFrequency.ALWAYS)
        assertTrue(always.contains("images set to Always"))
        assertTrue(always.contains("first answer in a chat carries one"))
        assertFalse(ChatExperience.imageToolGuide.contains("skip decorative pictures"))
    }

    @Test fun imageFrequencyPromptStatesTheChatSetting() {
        val none = ChatExperience.imageFrequencyPrompt(com.kyrope.ahr.data.ImageFrequency.NONE)
        assertTrue(none.contains("images turned off"))
        assertTrue(none.contains("no Markdown image syntax"))
        assertTrue(ChatExperience.imageFrequencyPrompt(com.kyrope.ahr.data.ImageFrequency.LESS).contains("Rare"))
        assertTrue(ChatExperience.imageFrequencyPrompt(com.kyrope.ahr.data.ImageFrequency.ALWAYS).contains("at least one relevant picture"))
        assertEquals(
            com.kyrope.ahr.data.ImageFrequency.MORE,
            ChatExperience.effectiveImageFrequency(
                com.kyrope.ahr.data.ImageFrequency.DEFAULT,
                com.kyrope.ahr.data.ImageFrequency.MORE,
            ),
        )
        assertEquals(
            com.kyrope.ahr.data.ImageFrequency.NONE,
            ChatExperience.effectiveImageFrequency(
                com.kyrope.ahr.data.ImageFrequency.NONE,
                com.kyrope.ahr.data.ImageFrequency.ALWAYS,
            ),
        )
    }

    @Test fun enabledImageFrequenciesLeaveImageCountAndPlacementToTheRequest() {
        for (frequency in com.kyrope.ahr.data.ImageFrequency.entries.filter { it != com.kyrope.ahr.data.ImageFrequency.NONE }) {
            val prompt = ChatExperience.imageFrequencyPrompt(frequency)
            assertTrue(prompt.contains("The count and placement the user asked for still apply"))
            assertTrue(prompt.contains("Pictures may sit before, between or after prose"))
            assertFalse(prompt.contains("One image is usually enough"))
            assertFalse(prompt.contains("two or three representative pictures"))
            assertFalse(prompt.contains("do not add galleries"))
        }
        assertFalse(ChatExperience.IMAGE_NUDGE.contains("near the top"))
    }

    @Test fun researchOffAllowsReadingLinksWithoutEncouragingSearch() {
        val prompt = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.OFF)
        assertTrue(prompt.contains("web_search tool is disabled"))
        assertTrue(prompt.contains("still read links"))
        assertFalse(prompt.contains("source budget"))
    }

    @Test fun researchDepthPromptStatesTheTurnBudget() {
        val instant = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.INSTANT)
        assertTrue(instant.contains("at most 5 distinct sources"))
        assertTrue(instant.contains("enforces this turn's source budget"))
        assertTrue(instant.contains("one quick search"))

        val deep = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.DEEP)
        assertTrue(deep.contains("up to 20 distinct sources"))

        val research = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.DEEP_RESEARCH)
        assertTrue(research.contains("until the 50-source budget is used"))
        assertTrue(research.contains("keep searching"))

        val max = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.MAX_RESEARCH)
        assertTrue(max.contains("until the 100-source budget is used"))
        assertTrue(max.contains("keep searching"))

        val auto = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.AUTO)
        assertTrue(auto.contains("no fixed source limit"))
        assertFalse(auto.contains("enforces this turn's source budget"))
    }

    @Test fun customResearchPromptRequiresTheExactWholeNumber() {
        val prompt = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.CUSTOM, 25)
        assertTrue(prompt.contains("must perform 20 searches this turn"))
        assertTrue(prompt.contains("exact required number"))
        assertTrue(prompt.contains("at most 25 web_search calls"))
        assertFalse(prompt.contains("80%"))
    }

    @Test fun researchPromptPlansAnglesUpFrontAndPrefersPrimarySources() {
        val auto = ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.AUTO)
        assertTrue(auto.contains("Go as deep as the question needs"))
        assertTrue(auto.contains("send all of their web_search calls in one message"))
        assertTrue(auto.contains("Prefer primary sources"))
        assertTrue(auto.contains("web_fetch with find"))
        assertTrue(ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.DEEP_RESEARCH)
            .contains("send all of their web_search calls in one message"))
        // Instant is one quick search, so it is not told to plan several angles.
        assertFalse(ChatExperience.researchDepthPrompt(com.kyrope.ahr.data.SearchDepth.INSTANT)
            .contains("send all of their web_search calls in one message"))
    }
}
