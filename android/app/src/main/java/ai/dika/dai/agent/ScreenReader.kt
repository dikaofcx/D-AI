package ai.dika.dai.agent

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import ai.dika.dai.core.Bounds
import ai.dika.dai.core.Observation
import ai.dika.dai.core.TextItem
import java.util.ArrayDeque
import java.util.UUID

/**
 * Turns the live accessibility tree into a grounded [Observation].
 *
 * Node ids in the observation are snapshot-local ("n0", "n1", …) and map to the
 * bounds captured at the same moment, so an action can be re-targeted even if
 * the app rebuilt its view hierarchy in between.
 */
class ScreenReader(private val service: DaiAccessibilityService) {

    @Volatile
    private var lastBounds: Map<String, Rect> = emptyMap()

    @Volatile
    private var lastEditableId: String? = null

    fun observe(): Observation {
        val root = service.rootInActiveWindow
        val metrics = service.resources.displayMetrics
        if (root == null) {
            lastBounds = emptyMap()
            return Observation(
                observationId = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                displayWidth = metrics.widthPixels,
                displayHeight = metrics.heightPixels,
                sourceTypes = listOf("accessibility"),
                limitations = listOf("no active window"),
            )
        }

        val items = mutableListOf<TextItem>()
        val bounds = mutableMapOf<String, Rect>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        var clickableSeen = false

        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            val rect = Rect().also { node.getBoundsInScreen(it) }
            val id = "n$visited"
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = if (android.os.Build.VERSION.SDK_INT >= 26) {
                node.hintText?.toString()?.trim().orEmpty()
            } else {
                ""
            }
            val editable = isEditable(node)
            val label = text.ifBlank { description }.ifBlank { hint }
            val visible = rect.width() > 0 && rect.height() > 0 && rect.bottom > 0 && rect.top < metrics.heightPixels

            if (label.isNotBlank() && (visible || node.isFocused)) {
                items.add(
                    TextItem(
                        text = label,
                        bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
                        source = "accessibility",
                        clickable = node.isClickable || node.isFocusable,
                        nodeId = id,
                        contentDescription = description.ifBlank { null },
                        editable = editable,
                    )
                )
                bounds[id] = Rect(rect)
                if (editable) lastEditableId = id
                if (node.isClickable) clickableSeen = true
            }

            if (depth < MAX_DEPTH) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { child -> queue.add(child to depth + 1) }
                }
            }
        }

        lastBounds = bounds
        val title = runCatching {
            service.windows.firstOrNull { it.isActive }?.title?.toString()
        }.getOrNull()

        return Observation(
            observationId = UUID.randomUUID().toString(),
            timestamp = System.currentTimeMillis(),
            displayWidth = metrics.widthPixels,
            displayHeight = metrics.heightPixels,
            packageName = root.packageName?.toString(),
            windowTitle = title,
            sourceTypes = listOf("accessibility"),
            texts = items.take(MAX_ITEMS),
            limitations = buildList {
                if (!clickableSeen) add("no clickable controls were exposed")
                if (visited >= MAX_NODES) add("the tree was truncated after $MAX_NODES nodes")
            },
        )
    }

    fun boundsFor(id: String?): Rect? = id?.let { lastBounds[it] }

    fun editableBounds(): Rect? = boundsFor(lastEditableId)

    fun findText(predicate: (TextItem) -> Boolean): TextItem? =
        observe().texts.firstOrNull(predicate)

    fun setTextOnFocused(text: String): Boolean {
        val focused = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scroll(forward: Boolean): Boolean {
        val root = service.rootInActiveWindow ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) {
                val action = if (forward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                if (node.performAction(action)) return true
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return false
    }

    fun focusInputAt(rect: Rect): Boolean {
        service.rootInActiveWindow ?: return false
        return service.tap(rect.centerX(), rect.centerY())
    }

    private fun isEditable(node: AccessibilityNodeInfo): Boolean {
        if (node.isEditable) return true
        val className = node.className?.toString().orEmpty()
        return className.contains("EditText") || className.contains("TextField")
    }

    private companion object {
        const val MAX_NODES = 600
        const val MAX_ITEMS = 160
        const val MAX_DEPTH = 24
    }
}
