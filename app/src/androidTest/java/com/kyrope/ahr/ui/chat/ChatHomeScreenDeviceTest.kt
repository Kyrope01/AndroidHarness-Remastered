package com.kyrope.ahr.ui.chat

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kyrope.ahr.ui.chat.components.EmptyState
import com.kyrope.ahr.ui.theme.HarnessTheme
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The new-chat screen: the workspace and agent dropdowns, and no personalisation toggle. */
@RunWith(AndroidJUnit4::class)
class ChatHomeScreenDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun theHomeScreenOffersTheWorkspaceAndAgentDropdownsOnly() {
        ActivityScenario.launch(ChatListTestActivity::class.java).use { scenario ->
            scenario.onActivity { host -> host.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                    HarnessTheme { Surface(Modifier.fillMaxSize()) {
                        EmptyState(
                            hasProvider = true,
                            onAddProvider = {},
                            modifier = Modifier.fillMaxSize(),
                            showWorkspace = true,
                            userName = "Sam",
                            greetingSeed = 1,
                        )
                    } }
                }
            } }
            // Both dropdowns are there.
            await("Workspace")
            await("Choose an agent")
            // The personalisation toggle is gone from the top row.
            assertNull(find("Personalized"))
            assertNull(find("Unpersonalized"))
        }
    }

    private fun nodes(): List<AccessibilityNodeInfo> = buildList {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        fun visit(node: AccessibilityNodeInfo) { add(node); for (i in 0 until node.childCount) node.getChild(i)?.let(::visit) }
        instrumentation.uiAutomation.rootInActiveWindow?.let(::visit)
    }
    private fun find(text: String) = nodes().firstOrNull { it.isVisibleToUser &&
        (it.text?.toString() == text || it.contentDescription?.toString() == text) }
    private fun await(text: String): AccessibilityNodeInfo {
        val until = SystemClock.uptimeMillis() + 15_000
        do { find(text)?.let { return it }; SystemClock.sleep(100) } while (SystemClock.uptimeMillis() < until)
        throw AssertionError("Never found: $text")
    }
}
