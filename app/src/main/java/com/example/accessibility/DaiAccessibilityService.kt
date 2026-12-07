package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.bridge.ScreenObservation
import com.example.bridge.VisibleTextItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class DaiAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        captureSnapshot()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == packageName) return // Do not overwrite external target context when inspecting own app unless empty
        captureSnapshot(pkg)
    }

    override fun onInterrupt() {
        _isConnected.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
    }

    fun captureSnapshot(overridePackage: String? = null): ScreenObservation? {
        val root = rootInActiveWindow ?: return null
        val items = mutableListOf<VisibleTextItem>()
        collectNodes(root, items, depth = 0)
        val dm = resources.displayMetrics
        val obs = ScreenObservation(
            observationId = "a11y_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = dm.widthPixels,
            heightPx = dm.heightPixels,
            sourceTypes = listOf("ACCESSIBILITY"),
            packageName = overridePackage ?: root.packageName?.toString().orEmpty(),
            windowTitle = root.window?.title?.toString().orEmpty(),
            visibleItems = items.take(80),
            captureLimitations = if (items.isEmpty()) listOf("Active window exposed no readable accessibility nodes.") else emptyList()
        )
        _latestObservation.value = obs
        return obs
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<VisibleTextItem>,
        depth: Int
    ) {
        if (node == null || depth > 18 || out.size >= 80) return
        val isPwd = node.isPassword
        val text = if (isPwd) "[PROTECTED]" else node.text?.toString().orEmpty().trim()
        val desc = if (isPwd) "" else node.contentDescription?.toString().orEmpty().trim()

        if (text.isNotEmpty() || desc.isNotEmpty() || node.isClickable || node.isEditable) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            out += VisibleTextItem(
                text = text,
                contentDescription = desc,
                className = node.className?.toString().orEmpty(),
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                isClickable = node.isClickable,
                isEditable = node.isEditable,
                isPassword = isPwd,
                source = "ACCESSIBILITY"
            )
        }
        for (i in 0 until node.childCount) {
            collectNodes(node.getChild(i), out, depth + 1)
        }
    }

    fun tapTarget(labelOrDesc: String): Result<String> {
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active accessibility window available."))
        val targetNode = findMatchingNode(root, labelOrDesc.trim())
            ?: return Result.failure(IllegalStateException("No accessible element matched \"$labelOrDesc\"."))
        val clickable = findClickableAncestor(targetNode)
            ?: return Result.failure(IllegalStateException("Matched element \"$labelOrDesc\" is not clickable."))
        val ok = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        return if (ok) {
            Result.success("Tapped \"${clickable.text ?: clickable.contentDescription ?: labelOrDesc}\"")
        } else {
            Result.failure(IllegalStateException("Accessibility click action rejected by target window."))
        }
    }

    fun scrollWindow(direction: String): Result<String> {
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active accessibility window available."))
        val scrollable = findScrollableNode(root)
            ?: return Result.failure(IllegalStateException("No scrollable container found on current screen."))
        val action = if (direction.equals("backward", ignoreCase = true) || direction.equals("up", ignoreCase = true)) {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        val ok = scrollable.performAction(action)
        return if (ok) Result.success("Scrolled $direction") else Result.failure(IllegalStateException("Scroll failed"))
    }

    fun inputText(targetLabel: String, text: String): Result<String> {
        val root = rootInActiveWindow
            ?: return Result.failure(IllegalStateException("No active accessibility window available."))
        val node = findEditableNode(root, targetLabel)
            ?: return Result.failure(IllegalStateException("No editable input field matched \"$targetLabel\"."))
        if (node.isPassword) {
            return Result.failure(IllegalStateException("Password fields are protected from automated input."))
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) Result.success("Entered text into field") else Result.failure(IllegalStateException("Failed to set text"))
    }

    fun navigateBack(): Result<String> {
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        return if (ok) Result.success("Navigated back") else Result.failure(IllegalStateException("Global back failed"))
    }

    private fun findMatchingNode(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (text.contains(query, ignoreCase = true) || desc.contains(query, ignoreCase = true)) {
            return node
        }
        for (i in 0 until node.childCount) {
            findMatchingNode(node.getChild(i), query)?.let { return it }
        }
        return null
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = node
        var hops = 0
        while (cur != null && hops < 6) {
            if (cur.isClickable) return cur
            cur = cur.parent
            hops++
        }
        return null
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            findScrollableNode(node.getChild(i))?.let { return it }
        }
        return null
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?, query: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && !node.isPassword) {
            if (query.isBlank()) return node
            val text = node.text?.toString().orEmpty()
            val hint = node.hintText?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            if (text.contains(query, true) || hint.contains(query, true) || desc.contains(query, true)) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            findEditableNode(node.getChild(i), query)?.let { return it }
        }
        return null
    }

    companion object {
        @Volatile
        private var instance: DaiAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _latestObservation = MutableStateFlow<ScreenObservation?>(null)
        val latestObservation: StateFlow<ScreenObservation?> = _latestObservation.asStateFlow()

        fun currentInstance(): DaiAccessibilityService? = instance
    }
}
