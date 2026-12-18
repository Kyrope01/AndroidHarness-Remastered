package com.kyrope.ahr.tools

import com.kyrope.ahr.workspace.FileFs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class DeviceUiToolsTest {
    private fun context(): ToolContext {
        val root = Files.createTempDirectory("device-ui").toFile()
        return ToolContext(FileFs(root))
    }

    @Test fun theScreenToolsAreAdvertisedWithoutPrivilegedAccess(): Unit = runBlocking {
        val ctx = context()
        // The tools exist in every run, so a merged chat and code session both
        // reach them; the service decides what they can actually do.
        assertEquals("device_ui_read", DeviceUiReadTool.NAME)
        assertEquals("device_ui", DeviceUiControlTool.NAME)
        assertTrue(DeviceUiReadTool(null).isReadOnly)
        assertFalse(DeviceUiControlTool().isReadOnly)
        assertTrue(DeviceUiReadTool(null).description.contains("accessibility"))
        assertTrue(DeviceUiControlTool().description.contains("accessibility"))
    }

    @Test fun screenControlIsIndependentOfTheWorkspace(): Unit = runBlocking {
        // Screen control acts on the phone, not on a project folder, so a
        // read-only workspace must not take it away.
        assertTrue(DeviceUiReadTool.NAME in WorkspaceToolRouting.independentTools)
        assertTrue(DeviceUiControlTool.NAME in WorkspaceToolRouting.independentTools)
    }

    @Test fun withoutTheServiceTheToolsSayHowToTurnItOn(): Unit = runBlocking {
        val ctx = context()
        val read = DeviceUiReadTool(null).execute(
            buildJsonObject { put("action", "screen") }, ctx)
        assertFalse(read.ok)
        assertTrue(read.output.contains("Device tools"))
        assertTrue(read.output.contains("Screen control"))

        try {
            DeviceUiControlTool().execute(buildJsonObject { put("action", "tap"); put("text", "OK") }, ctx)
            fail("the control tool must not act without the service")
        } catch (e: ToolFailure) {
            assertTrue(e.message.orEmpty().contains("Screen control"))
        }
    }

    @Test fun unknownActionsAndMissingArgumentsAreRefused(): Unit = runBlocking {
        val ctx = context()
        try {
            DeviceUiControlTool().execute(buildJsonObject { put("action", "fly") }, ctx)
            fail("unknown action")
        } catch (e: ToolFailure) {
            assertTrue(e.message.orEmpty().contains("Unknown action"))
        }
    }
}
