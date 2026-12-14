package com.kyrope.ahr.ui.chat

import org.junit.Test

class ProbeTest {
    @Test fun probe() {
        val samples = listOf(
            "Sure. Here is what I found:\n\nThe build works.\n\nMore detail here.",
            "Yes\n\nThe rest of the response is long enough to fill a line comfortably.",
            "**Done.**\n\nThe build passes and the tests are green.",
            "Here.\n\nSecond paragraph with plenty of words to fill the line.",
            "One\nTwo\nThree\n\nAnother paragraph.",
            "```harness-ui\n{\"type\":\"text\",\"text\":\"Hi\"}\n```\n\nAfter the component.",
        )
        for (s in samples) {
            val parts = com.kyrope.ahr.core.response.RichResponse.parse(s)
            println("=== SAMPLE: ${s.take(40).replace("\n", "\\n")}")
            parts.forEach { println("   $it".take(120)) }
        }
    }
}
