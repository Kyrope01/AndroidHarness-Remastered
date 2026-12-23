package com.kyrope.ahr.tools

import com.kyrope.ahr.workspace.FileFs
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppDocsToolTest {
    private fun assets(): Map<String, String> {
        val root = File("src/main/assets/ahr-docs")
        return root.listFiles().orEmpty().filter { it.extension == "md" }
            .associate { it.nameWithoutExtension to it.readText() }
    }

    @Test fun hiddenDocsShipInsideTheAppAndAreNeverInThePrompt() {
        val docs = assets()
        assertTrue(docs.keys.containsAll(listOf("overview", "guide", "responses", "chat")))
        assertTrue(docs.getValue("overview").contains("AHR is a private AI chat and workspace app"))
        assertTrue(docs.getValue("responses").contains("RICH CONVERSATION RESPONSES"))
        assertTrue(docs.getValue("guide").contains("PLAN MODE"))
        val prompt = com.kyrope.ahr.agent.AhrAppPrompt.BASE
        assertFalse(prompt.contains("private AI chat"))
        assertFalse(prompt.contains("RICH CONVERSATION RESPONSES"))
        assertTrue(prompt.contains("app_docs"))
    }

    @Test fun appDocsListsAndReadsHiddenDocumentsIncludingRuntimeSessionNotes() = kotlinx.coroutines.runBlocking {
        val tool = AppDocsTool(assets())
        val ctx = ToolContext(FileFs(File(".")), appDocs = mapOf("session" to "# Session context\nLive workspace notes."))
        val list = tool.execute(buildJsonObject { put("action", "list") }, ctx)
        assertTrue(list.ok)
        assertTrue(list.output.contains("overview"))
        assertTrue(list.output.contains("session"))
        assertTrue(list.output.contains("responses"))
        val read = tool.execute(buildJsonObject { put("action", "read"); put("name", "responses") }, ctx)
        assertTrue(read.ok)
        assertTrue(read.output.contains("RICH CONVERSATION RESPONSES"))
        val session = tool.execute(buildJsonObject { put("action", "read"); put("name", "session") }, ctx)
        assertTrue(session.ok)
        assertTrue(session.output.contains("Live workspace notes"))
    }

    @Test fun missingDocumentFailsWithoutInventingContent() = kotlinx.coroutines.runBlocking {
        val tool = AppDocsTool(assets())
        val result = tool.execute(buildJsonObject { put("action", "read"); put("name", "nope") }, ToolContext(FileFs(File("."))))
        assertFalse(result.ok)
        assertTrue(result.output.contains("No document named"))
    }
}
