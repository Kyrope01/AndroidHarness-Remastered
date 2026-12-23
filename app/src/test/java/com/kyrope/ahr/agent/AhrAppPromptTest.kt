package com.kyrope.ahr.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hidden prompt names AHR and points at the hidden docs instead of carrying app instructions itself. */
class AhrAppPromptTest {
    @Test fun hiddenPromptOnlyCarriesTheNameAndDocCommands() {
        val prompt = AhrAppPrompt.BASE
        assertTrue(prompt.contains("AHR"))
        assertTrue(prompt.contains("app_docs"))
        assertTrue(prompt.contains("action=\"list\""))
        assertTrue(prompt.contains("action=\"read\""))
        assertFalse(prompt.contains("general-purpose"))
        assertFalse(prompt.contains("When asked what app this is"))
        assertFalse(prompt.contains("Chat supports ordinary Markdown"))
        assertTrue("the hidden prompt stays tiny", prompt.length < 250)
    }

    @Test fun hiddenPromptNeverOrdersTheModelToUseATool() {
        val prompt = AhrAppPrompt.BASE
        for (command in listOf("Call the ", "Always use", "Never use", "You must use")) {
            assertFalse("'$command' should not appear", prompt.contains(command))
        }
    }
}
