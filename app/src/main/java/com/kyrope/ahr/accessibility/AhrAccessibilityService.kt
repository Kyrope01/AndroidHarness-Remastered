package com.kyrope.ahr.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * One visible element of the screen, as the model sees it.
 *
 * [index] is the handle the control tool uses to act on this element, so the
 * model reads the screen once and then acts on the exact element it named.
 */
data class ScreenElement(
    val index: Int,
    val text: String,
    val description: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val enabled: Boolean,
    val focused: Boolean,
    val checked: Boolean?,
    val bounds: Rect,
    val depth: Int,
) {
    /** A short label for the model: what it says, or what it is. */
    fun label(): String {
        val spoken = text.ifBlank { description }
        return when {
            spoken.isNotBlank() -> spoken
            className.isNotBlank() -> className.substringAfterLast('.')
            else -> "element"
        }
    }

    /** The line the model reads for this element. */
    fun describe(): String = buildString {
        append(index).append(": ").append(label().replace('\n', ' '))
        if (text.isNotBlank() && description.isNotBlank() && description != text) {
            append(" [").append(description.replace('\n', ' ')).append(']')
        }
        append(" (").append(className.substringAfterLast('.')).append(')')
        val traits = buildList {
            if (clickable) add("clickable")
            if (editable) add("editable")
            if (scrollable) add("scrollable")
            if (focused) add("focused")
            if (enabled.not()) add("disabled")
            checked?.let { add(if (it) "checked" else "unchecked") }
        }
        if (traits.isNotEmpty()) append(' ').append(traits.joinToString(", "))
        append(" at ").append(bounds.left).append(',').append(bounds.top)
            .append(' ').append(bounds.width()).append('x').append(bounds.height())
    }
}

/** The screen as one snapshot, with every element the service could reach. */
data class ScreenSnapshot(
    val packageName: String,
    val elements: List<ScreenElement>,
    val windowTitle: String?,
) {
    /** The text the model reads first: what is on screen, line by line. */
    fun text(limit: Int = 120): String = buildString {
        append("Screen: ").append(packageName)
        windowTitle?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        append('\n')
        if (elements.isEmpty()) {
            append("No elements were exposed on this screen. It may be a canvas, a game or a secure window; " +
                "try the app list, or a global action instead.\n")
            return@buildString
        }
        elements.take(limit).forEach { append(it.describe()).append('\n') }
        if (elements.size > limit) append("… and ").append(elements.size - limit).append(" more elements\n")
    }
}

/**
 * The app's accessibility service: the one route to the screen that needs no
 * root and no Shizuku.
 *
 * The service is what lets the assistant read a screen, tap it, type into it
 * and scroll it. It is enabled by the user in Android's own settings, so the
 * grant is visible and revocable there; nothing here needs a privileged shell.
 */
class AhrAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        connected.value = true
        Log.i(TAG, "Accessibility service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        connected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        connected.value = false
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    /**
     * The screen as it is right now.
     *
     * The active window is walked once, and every node that carries text, a
     * description or an action is kept with its index.
     */
    fun snapshot(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val elements = mutableListOf<ScreenElement>()
        val windowTitle = windows.firstOrNull { it.isActive }?.title?.toString()?.takeIf { it.isNotBlank() }
        collect(root, elements, depth = 0)
        return ScreenSnapshot(root.packageName?.toString().orEmpty(), elements, windowTitle)
    }

    /** Walks the tree, keeping the nodes a person could act on. */
    private fun collect(node: AccessibilityNodeInfo, out: MutableList<ScreenElement>, depth: Int) {
        if (out.size >= MAX_ELEMENTS || depth > MAX_DEPTH) return
        val text = node.text?.toString().orEmpty().trim()
        val description = node.contentDescription?.toString().orEmpty().trim()
        val clickable = node.isClickable
        val editable = node.isEditable
        val scrollable = node.isScrollable
        val focused = node.isFocused
        val enabled = node.isEnabled
        val checked = if (node.isCheckable) node.isChecked else null
        val interesting = text.isNotEmpty() || description.isNotEmpty() || clickable || editable || scrollable || focused
        if (interesting) {
            val rect = Rect().also { node.getBoundsInScreen(it) }
            out += ScreenElement(
                index = out.size,
                text = text,
                description = description,
                className = node.className?.toString().orEmpty(),
                clickable = clickable,
                editable = editable,
                scrollable = scrollable,
                enabled = enabled,
                focused = focused,
                checked = checked,
                bounds = rect,
                depth = depth,
            )
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, out, depth + 1)
            child.recycle()
        }
    }

    /** The node behind an index from the last snapshot. */
    fun nodeAt(index: Int): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val target = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, target, depth = 0)
        return target.getOrNull(index)
    }

    private fun collectNodes(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>, depth: Int) {
        if (out.size >= MAX_ELEMENTS || depth > MAX_DEPTH) return
        val text = node.text?.toString().orEmpty().trim()
        val description = node.contentDescription?.toString().orEmpty().trim()
        if (text.isNotEmpty() || description.isNotEmpty() || node.isClickable || node.isEditable ||
            node.isScrollable || node.isFocused) {
            out += node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectNodes(child, out, depth + 1)
        }
    }

    /** Finds the first node whose text or description matches, case-insensitively. */
    fun findByText(text: String): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val wanted = text.trim()
        if (wanted.isEmpty()) return null
        return find(root, wanted)
    }

    private fun find(node: AccessibilityNodeInfo, wanted: String): AccessibilityNodeInfo? {
        val label = node.text?.toString().orEmpty().trim().ifEmpty { node.contentDescription?.toString().orEmpty().trim() }
        if (label.equals(wanted, ignoreCase = true) || label.contains(wanted, ignoreCase = true)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = find(child, wanted)
            if (found != null) return found
        }
        return null
    }

    /** The node that currently holds the keyboard focus. */
    fun focusedNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        return findFocused(root)
    }

    private fun findFocused(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused && (node.isEditable || node.isClickable)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFocused(child)
            if (found != null) return found
        }
        return null
    }

    /** The node's rectangle on the screen. */
    fun boundsOf(node: AccessibilityNodeInfo): Rect = Rect().also { node.getBoundsInScreen(it) }

    /** Taps a node, or a point on the screen when the element has no action. */
    fun tap(node: AccessibilityNodeInfo?, x: Int? = null, y: Int? = null): Boolean {
        if (node != null) {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        val bounds = node?.let { boundsOf(it) }
        val px = x ?: bounds?.centerX() ?: return false
        val py = y ?: bounds?.centerY() ?: return false
        return tapPoint(px, py)
    }

    /** A long press at a point, for controls that only react to a held touch. */
    fun longPress(x: Int, y: Int, durationMs: Long = 800): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(200, 2_000)))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /** A tap at a point, for parts of the screen that expose no element. */
    fun tapPoint(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /** Writes text into a field, replacing what was there. */
    fun typeInto(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null) return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Empties a field. */
    fun clear(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Scrolls a scrollable element up or down. */
    fun scroll(node: AccessibilityNodeInfo?, forward: Boolean): Boolean {
        if (node == null) return false
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return node.performAction(action)
    }

    /** A system-wide action such as Back, Home or Recents. */
    fun globalAction(action: Int): Boolean = performGlobalAction(action)

    /** Starts an app from its launcher entry. */
    fun launch(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not launch $packageName", e)
            false
        }
    }

    companion object {
        private const val TAG = "AhrAccessibility"
        private const val MAX_ELEMENTS = 400
        private const val MAX_DEPTH = 40

        /** The connected service, or null when the user has not enabled it. */
        @Volatile
        var instance: AhrAccessibilityService? = null
            private set

        /** Whether the service is bound right now. */
        val connected: MutableStateFlow<Boolean> = MutableStateFlow(false)

        /** True when the user turned the service on in Android's settings. */
        fun enabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, AhrAccessibilityService::class.java).flattenToString()
            val enabled = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            }.getOrNull().orEmpty()
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}

/**
 * The app's view of the accessibility service.
 *
 * Everything the tools do goes through here, so the tools never touch an
 * Android service directly and the service can be missing without breaking them.
 */
object AccessibilityBridge {
    /** The screen right now, or null when the service is off. */
    fun snapshot(): ScreenSnapshot? = AhrAccessibilityService.instance?.snapshot()

    /** Whether the assistant can act on the screen at all. */
    fun ready(): Boolean = AhrAccessibilityService.instance != null

    /** Whether the user has enabled the service, even if it is not bound yet. */
    fun enabled(context: Context): Boolean = AhrAccessibilityService.enabledInSettings(context)

    /** The state the settings screen shows. */
    fun state(context: Context): AccessibilityState = when {
        AhrAccessibilityService.instance != null -> AccessibilityState.Connected
        AhrAccessibilityService.enabledInSettings(context) -> AccessibilityState.Enabled
        else -> AccessibilityState.Off
    }
}

/** How far along the screen-control permission is. */
enum class AccessibilityState { Off, Enabled, Connected }
