package com.kyrope.ahr.tools

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import com.kyrope.ahr.accessibility.AccessibilityBridge
import com.kyrope.ahr.accessibility.AhrAccessibilityService
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The screen the assistant can see and act on.
 *
 * These tools need the app's accessibility service, which the user turns on in
 * Android's settings. They need no root and no Shizuku, so screen control works
 * on a plain phone.
 */
internal object DeviceUi {
    /** Where the user turns the service on. */
    const val SETTINGS_HINT =
        "Screen control is off. The user turns it on in Settings > Device tools > Screen control, " +
            "by enabling AHR's accessibility service in Android's accessibility settings."

    /** The service, or a failure that says how to turn it on. */
    private fun service(): AhrAccessibilityService =
        AhrAccessibilityService.instance ?: throw ToolFailure(SETTINGS_HINT)

    fun string(args: JsonObject, key: String): String? =
        (args[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.trim()

    fun int(args: JsonObject, key: String): Int? =
        (args[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim()?.toIntOrNull()

    /**
     * The element to act on: by index from the last read, or by its label.
     *
     * The label has its own argument, so "text" can mean the text to type
     * without the two meanings fighting each other.
     */
    fun target(args: JsonObject): AccessibilityNodeInfo? {
        val service = service()
        int(args, "index")?.let { index ->
            val node = service.nodeAt(index)
            if (node == null) throw ToolFailure(
                "There is no element $index on the screen now. Read the screen again and use an index from that list."
            )
            return node
        }
        string(args, "label")?.let { label ->
            val node = service.findByText(label)
            if (node == null) throw ToolFailure(
                "Nothing on the screen says \"$label\". Read the screen again and use a label that is on it."
            )
            return node
        }
        return null
    }

    /** The apps the user can start, from the launcher entries. */
    fun launchableApps(context: android.content.Context): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val flags = PackageManager.MATCH_ALL
        val resolved = runCatching {
            context.packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        }.getOrNull().orEmpty()
        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val label = runCatching { info.loadLabel(context.packageManager).toString() }.getOrNull()?.trim().orEmpty()
            pkg to label
        }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
}

/**
 * Reads the screen the assistant is looking at.
 *
 * This is the read-only half of screen control: the model sees the elements on
 * the screen, the apps it may start, and can wait for something to appear.
 */
class DeviceUiReadTool(private val context: android.content.Context?) : Tool {
    override val name = NAME
    override val description =
        "Read the phone's screen as a list of elements: the app in front, every visible text, button, field and " +
            "list item, with the index, its class and whether it can be clicked, typed into or scrolled. Use this " +
            "before acting on the screen, so you act on the element you meant. Also lists the apps that can be " +
            "started, and waits for text to appear. Needs the app's accessibility service, which the user enables " +
            "in Settings > Device tools > Screen control."
    override val parametersSchema = Schema.obj(
        mapOf(
            "action" to Schema.string(
                "'screen' (default) lists the elements on the screen, 'apps' lists the apps that can be started, " +
                    "and 'wait' waits for text to appear on the screen."
            ),
            "text" to Schema.string(
                "For 'wait': the text to wait for. For 'apps': an optional filter that keeps only apps whose name " +
                    "contains it."
            ),
            "timeout_ms" to Schema.integer("For 'wait': how long to wait, in milliseconds. Default 5000, maximum 30000."),
        ),
        required = listOf("action"),
    )
    override val isReadOnly = true

    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolResult {
        val action = DeviceUi.string(args, "action")?.lowercase() ?: "screen"
        return when (action) {
            "screen", "read", "dump" -> {
                val snapshot = AccessibilityBridge.snapshot()
                    ?: return ToolResult(false, DeviceUi.SETTINGS_HINT)
                ToolResult(true, snapshot.text())
            }
            "apps", "list_apps" -> {
                val filter = DeviceUi.string(args, "text")?.lowercase()
                val ctx = context ?: return ToolResult(false, "The app list is not available in this session.")
                val apps = DeviceUi.launchableApps(ctx)
                    .filter { filter == null || it.second.lowercase().contains(filter) || it.first.lowercase().contains(filter) }
                if (apps.isEmpty()) return ToolResult(true, "No apps matched.")
                ToolResult(true, buildString {
                    append("Apps that can be started (${apps.size}):\n")
                    apps.take(200).forEach { (pkg, label) ->
                        append("- ").append(label).append(" (").append(pkg).append(")\n")
                    }
                })
            }
            "wait", "wait_for" -> {
                val wanted = DeviceUi.string(args, "text")
                    ?: throw ToolFailure("Missing required argument: text")
                val timeout = (DeviceUi.int(args, "timeout_ms") ?: 5_000).coerceIn(200, 30_000)
                val deadline = System.currentTimeMillis() + timeout
                while (System.currentTimeMillis() < deadline) {
                    val snapshot = AccessibilityBridge.snapshot()
                    if (snapshot != null) {
                        val hit = snapshot.elements.firstOrNull {
                            it.text.contains(wanted, ignoreCase = true) || it.description.contains(wanted, ignoreCase = true)
                        }
                        if (hit != null) return ToolResult(true, "Found \"$wanted\" on the screen.\n" + snapshot.text(40))
                    }
                    kotlinx.coroutines.delay(400)
                }
                val last = AccessibilityBridge.snapshot()?.text(40).orEmpty()
                ToolResult(false, "\"$wanted\" did not appear within ${timeout}ms.\n$last")
            }
            else -> throw ToolFailure("Unknown action \"$action\". Use screen, apps or wait.")
        }
    }

    companion object {
        const val NAME = "device_ui_read"
    }
}

/**
 * Acts on the phone's screen: tap, type, scroll, press and start apps.
 *
 * This is the half of screen control that changes something, so it follows the
 * app's approval mode like any other write.
 */
class DeviceUiControlTool : Tool {
    override val name = NAME
    override val description =
        "Control the phone's screen: tap an element, type into a field, clear it, scroll, send a system action " +
            "such as Back, Home or Recents, and start an app. Read the screen with device_ui_read first and use " +
            "the index of the element you mean; label works too when the element's text is unique. For 'type', " +
            "label or index says which field to type into and text says what to type. Needs the app's " +
            "accessibility service, which the user enables in Settings > Device tools > Screen control."
    override val parametersSchema = Schema.obj(
        mapOf(
            "action" to Schema.string(
                "'tap' (default), 'long_press', 'type', 'clear', 'scroll', 'press' or 'launch'."
            ),
            "index" to Schema.integer(
                "The element to act on, as listed by device_ui_read. Use this for anything but 'press' and 'launch'."
            ),
            "label" to Schema.string(
                "The label of the element to act on, when no index is given: the text or content description " +
                    "shown on the screen."
            ),
            "text" to Schema.string(
                "For 'type': the text to type. For 'press': the system action. For 'launch': the app's name or its " +
                    "package name, as listed by device_ui_read."
            ),
            "direction" to Schema.string("For 'scroll': 'forward' (down the page) or 'backward' (up the page)."),
            "x" to Schema.integer("For 'tap' and 'long_press': the screen x, when no element is given."),
            "y" to Schema.integer("For 'tap' and 'long_press': the screen y, when no element is given."),
            "duration_ms" to Schema.integer("For 'long_press': how long to hold, in milliseconds. Default 800."),
        ),
        required = listOf("action"),
    )
    override val isReadOnly = false

    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolResult {
        val action = DeviceUi.string(args, "action")?.lowercase() ?: "tap"
        // The action is checked first, so a call with a wrong action says so
        // instead of blaming the service.
        if (action !in ACTIONS) {
            throw ToolFailure("Unknown action \"$action\". Use tap, long_press, type, clear, scroll, press or launch.")
        }
        val service = AhrAccessibilityService.instance ?: throw ToolFailure(DeviceUi.SETTINGS_HINT)
        return when (action) {
            "tap", "click" -> {
                val node = DeviceUi.target(args)
                val x = DeviceUi.int(args, "x")
                val y = DeviceUi.int(args, "y")
                if (node == null && (x == null || y == null)) {
                    throw ToolFailure("A tap needs an element index, an element label, or both x and y.")
                }
                val done = service.tap(node, x, y)
                if (!done) throw ToolFailure("The screen did not accept that tap.")
                ToolResult(true, after("Tapped ${describe(node)}.", service))
            }
            "long_press", "longpress" -> {
                val node = DeviceUi.target(args)
                val bounds = node?.let { service.boundsOf(it) }
                val x = DeviceUi.int(args, "x") ?: bounds?.centerX()
                val y = DeviceUi.int(args, "y") ?: bounds?.centerY()
                if (x == null || y == null) throw ToolFailure("A long press needs an element index or both x and y.")
                val duration = DeviceUi.int(args, "duration_ms") ?: 800
                if (!service.longPress(x, y, duration.toLong())) throw ToolFailure("The screen did not accept that long press.")
                ToolResult(true, after("Long pressed at $x,$y.", service))
            }
            "type", "set_text", "input_text" -> {
                val text = DeviceUi.string(args, "text")
                    ?: throw ToolFailure("Missing required argument: text")
                val node = DeviceUi.target(args) ?: service.focusedNode()
                if (node == null) {
                    throw ToolFailure(
                        "No field was focused and no element was given. Tap the field first, then type into it by index."
                    )
                }
                if (!service.typeInto(node, text)) {
                    throw ToolFailure("That element did not accept text. It may not be an editable field.")
                }
                ToolResult(true, after("Typed into ${describe(node)}.", service))
            }
            "clear" -> {
                val node = DeviceUi.target(args)
                    ?: throw ToolFailure("Clearing needs the element to clear, by index or by label.")
                if (!service.clear(node)) throw ToolFailure("That element could not be cleared.")
                ToolResult(true, after("Cleared ${describe(node)}.", service))
            }
            "scroll" -> {
                val direction = DeviceUi.string(args, "direction")?.lowercase() ?: "forward"
                val forward = direction !in setOf("backward", "back", "up", "upward")
                val node = DeviceUi.target(args) ?: service.snapshot()?.elements?.firstOrNull { it.scrollable }?.let {
                    service.nodeAt(it.index)
                }
                if (node == null) throw ToolFailure("There is nothing on this screen that can be scrolled.")
                // A row inside a list scrolls through its ancestor, so the element
                // itself does not have to be the scrollable one.
                if (!service.scroll(node, forward)) throw ToolFailure("The screen did not scroll.")
                ToolResult(true, after("Scrolled ${if (forward) "down" else "up"}.", service))
            }
            "press", "key", "global" -> {
                val key = DeviceUi.string(args, "text")?.lowercase()
                    ?: throw ToolFailure("Missing required argument: text: the system action to send.")
                val actionId = when (key) {
                    "back" -> AccessibilityService.GLOBAL_ACTION_BACK
                    "home" -> AccessibilityService.GLOBAL_ACTION_HOME
                    "recents", "recent", "overview", "apps" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                    "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                    "quick_settings", "quicksettings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                    "menu" -> AccessibilityService.GLOBAL_ACTION_MENU
                    else -> throw ToolFailure(
                        "Unknown system action \"$key\". Use back, home, recents, notifications, quick_settings or menu."
                    )
                }
                if (!service.globalAction(actionId)) throw ToolFailure("The system did not accept that action.")
                ToolResult(true, after("Sent $key.", service))
            }
            "launch", "open_app", "start_app" -> {
                val wanted = DeviceUi.string(args, "text")
                    ?: throw ToolFailure("Missing required argument: text: the app's name or package name.")
                // The model's "Chrome" is the app's name; the system wants the package.
                val pkg = service.packageForName(wanted) ?: wanted
                if (!service.launch(pkg)) {
                    throw ToolFailure(
                        "\"$wanted\" could not be started. Use device_ui_read with action \"apps\" for the apps on " +
                            "this phone and their exact package names."
                    )
                }
                ToolResult(true, after("Started $wanted.", service, wait = true))
            }
            else -> throw ToolFailure("Unknown action \"$action\". Use tap, long_press, type, clear, scroll, press or launch.")
        }
    }

    /** What the model hears about the element it acted on. */
    private fun describe(node: AccessibilityNodeInfo?): String =
        node?.text?.toString()?.takeIf { it.isNotBlank() }?.let { "\"$it\"" }
            ?: node?.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { "\"$it\"" }
            ?: "the element"

    /** The screen after the action, so the model sees what changed. */
    private suspend fun after(message: String, service: AhrAccessibilityService, wait: Boolean = false): String {
        if (wait) kotlinx.coroutines.delay(900)
        val snapshot = runCatching { service.snapshot() }.getOrNull()
        return if (snapshot == null) message else "$message\n" + snapshot.text(60)
    }

    companion object {
        const val NAME = "device_ui"
        private val ACTIONS = setOf("tap", "click", "long_press", "longpress", "type", "set_text", "input_text",
            "clear", "scroll", "press", "key", "global", "launch", "open_app", "start_app")
    }
}
