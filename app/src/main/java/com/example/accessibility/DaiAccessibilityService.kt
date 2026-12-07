package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.bridge.ScreenObservation
import com.example.bridge.VisibleTextItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

class DaiAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastSnapshotMs: Long = 0L
    @Volatile
    private var lastSnapshotPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        captureSnapshot()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == packageName) return
        val now = System.currentTimeMillis()
        // Throttle rapid scroll/layout accessibility bursts on low-RAM/low-CPU devices
        if (pkg == lastSnapshotPackage && (now - lastSnapshotMs) < 350L) return
        lastSnapshotPackage = pkg
        lastSnapshotMs = now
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

    private fun resolveCandidateRoots(preferExternal: Boolean = true): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            windows
                ?.sortedByDescending { it.layer }
                ?.forEach { win ->
                    val isRelevantType = win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                        win.type == AccessibilityWindowInfo.TYPE_SYSTEM
                    val root = runCatching { win.root }.getOrNull() ?: return@forEach
                    val rootPkg = runCatching { root.packageName?.toString() }.getOrNull()
                    if (isRelevantType && (!preferExternal || rootPkg != packageName)) {
                        roots += root
                    }
                }
        }
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        val activePkg = runCatching { activeRoot?.packageName?.toString() }.getOrNull()
        if (activeRoot != null && (!preferExternal || activePkg != packageName) && activeRoot !in roots) {
            roots += activeRoot
        }
        if (roots.isEmpty() && activeRoot != null) {
            roots += activeRoot
        }
        return roots
    }

    private fun resolveTargetRoot(preferExternal: Boolean = true): AccessibilityNodeInfo? {
        return resolveCandidateRoots(preferExternal).firstOrNull()
    }

    fun captureSnapshot(overridePackage: String? = null): ScreenObservation? {
        val root = resolveTargetRoot(preferExternal = true) ?: return null
        val items = mutableListOf<VisibleTextItem>()
        collectNodes(root, items, depth = 0)
        val dm = resources.displayMetrics
        val pkgName = overridePackage?.takeIf { it != packageName }
            ?: runCatching { root.packageName?.toString() }.getOrNull().orEmpty()
        val winTitle = runCatching { root.window?.title?.toString() }.getOrNull().orEmpty()
        val obs = ScreenObservation(
            observationId = "a11y_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = dm.widthPixels,
            heightPx = dm.heightPixels,
            sourceTypes = listOf("ACCESSIBILITY"),
            packageName = pkgName,
            windowTitle = winTitle,
            visibleItems = items.take(80),
            captureLimitations = if (items.isEmpty()) listOf("Active window exposed no readable accessibility nodes.") else emptyList()
        )
        _latestObservation.value = obs
        return obs
    }

    suspend fun takeStealthScreenshotBitmap(maxWidthPx: Int = 960): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine { cont ->
                try {
                    takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        mainExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(screenshot: ScreenshotResult) {
                                var hwBitmap: Bitmap? = null
                                val softwareBitmap = try {
                                    val buffer = screenshot.hardwareBuffer
                                    hwBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                    val copied = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                    if (copied != null && copied.width > maxWidthPx) {
                                        val ratio = maxWidthPx.toFloat() / copied.width.toFloat()
                                        val targetH = (copied.height * ratio).toInt().coerceAtLeast(1)
                                        val scaled = Bitmap.createScaledBitmap(copied, maxWidthPx, targetH, true)
                                        if (scaled !== copied && !copied.isRecycled) copied.recycle()
                                        scaled
                                    } else {
                                        copied
                                    }
                                } catch (_: Throwable) {
                                    null
                                } finally {
                                    runCatching { screenshot.hardwareBuffer.close() }
                                    if (hwBitmap != null && !hwBitmap.isRecycled) {
                                        hwBitmap.recycle()
                                    }
                                }
                                if (cont.isActive) cont.resume(softwareBitmap)
                            }

                            override fun onFailure(errorCode: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<VisibleTextItem>,
        depth: Int
    ) {
        if (node == null || depth > 18 || out.size >= 80) return
        val isPwd = runCatching { node.isPassword }.getOrDefault(false)
        val text = if (isPwd) "[PROTECTED]" else runCatching { node.text?.toString() }.getOrNull().orEmpty().trim()
        val desc = if (isPwd) "" else runCatching { node.contentDescription?.toString() }.getOrNull().orEmpty().trim()
        val hint = if (isPwd) "" else runCatching { node.hintText?.toString() }.getOrNull().orEmpty().trim()
        val displayLabel = text.ifBlank { hint }
        val isClickable = runCatching { node.isClickable }.getOrDefault(false)
        val isEditable = runCatching { node.isEditable }.getOrDefault(false)

        if (displayLabel.isNotEmpty() || desc.isNotEmpty() || isClickable || isEditable) {
            val rect = Rect()
            runCatching { node.getBoundsInScreen(rect) }
            out += VisibleTextItem(
                text = displayLabel,
                contentDescription = desc,
                className = runCatching { node.className?.toString() }.getOrNull().orEmpty(),
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom,
                isClickable = isClickable,
                isEditable = isEditable,
                isPassword = isPwd,
                source = "ACCESSIBILITY"
            )
        }
        val count = runCatching { node.childCount }.getOrDefault(0).coerceAtMost(48)
        for (i in 0 until count) {
            if (out.size >= 80) break
            val child = runCatching { node.getChild(i) }.getOrNull()
            collectNodes(child, out, depth + 1)
        }
    }

    private fun humanJitter(coord: Float, maxLimit: Float, radiusPx: Float = 1.8f): Float {
        val delta = (kotlin.random.Random.nextFloat() * 2f - 1f) * radiusPx
        return (coord + delta).coerceIn(2f, maxLimit.coerceAtLeast(3f))
    }

    private fun humanDuration(baseMs: Long, spreadMs: Long = 24L): Long {
        val offset = kotlin.random.Random.nextLong(-spreadMs / 2, spreadMs / 2 + 1)
        return (baseMs + offset).coerceAtLeast(45L)
    }

    private fun buildHumanArcPath(sx: Float, sy: Float, ex: Float, ey: Float): Path {
        val dx = ex - sx
        val dy = ey - sy
        val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        // Perpendicular natural thumb-arc offset proportional to swipe length, capped gently
        val arcMag = (dist * 0.045f).coerceIn(3f, 24f)
        val sign = if (kotlin.random.Random.nextBoolean()) 1f else -1f
        val perpX = (-dy / dist) * arcMag * sign
        val perpY = (dx / dist) * arcMag * sign
        val ctrlX = (sx + ex) * 0.5f + perpX
        val ctrlY = (sy + ey) * 0.5f + perpY
        return Path().apply {
            moveTo(sx, sy)
            quadTo(ctrlX, ctrlY, ex, ey)
        }
    }

    suspend fun tapTarget(labelOrCoords: String): Result<String> {
        val trimmed = labelOrCoords.trim()
        parseCoordinates(trimmed)?.let { (cx, cy) ->
            return tapCoordinates(cx, cy)
        }

        val roots = resolveCandidateRoots(preferExternal = true)
        if (roots.isEmpty()) {
            return Result.failure(IllegalStateException("No active accessibility window available."))
        }

        val targetNode = findMatchingNodeAcrossWindows(roots, trimmed)
            ?: return Result.failure(IllegalStateException("No accessible element matched \"$trimmed\"."))

        val clickable = findClickableAncestor(targetNode)
        if (clickable != null && runCatching { clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) {
            return Result.success("Tapped \"${clickable.text ?: clickable.contentDescription ?: trimmed}\"")
        }

        val rect = Rect()
        runCatching { (clickable ?: targetNode).getBoundsInScreen(rect) }
        if (rect.isEmpty || rect.width() <= 0 || rect.height() <= 0) {
            return Result.failure(IllegalStateException("Matched element \"$trimmed\" has empty screen bounds."))
        }
        return tapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat()).map {
            "Human-tapped \"$trimmed\" at (${rect.centerX()}, ${rect.centerY()})"
        }
    }

    suspend fun tapCoordinates(x: Float, y: Float): Result<String> {
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - 2).toFloat()
        val maxY = (dm.heightPixels - 2).toFloat()
        val safeX = humanJitter(x, maxX, 1.5f)
        val safeY = humanJitter(y, maxY, 1.5f)
        val liftX = humanJitter(safeX, maxX, 0.8f)
        val liftY = humanJitter(safeY, maxY, 0.8f)
        val path = Path().apply {
            moveTo(safeX, safeY)
            lineTo(liftX, liftY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, humanDuration(68L, 20L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = awaitGestureDispatch(gesture)
        return if (ok) {
            Result.success("Tapped screen at (${safeX.toInt()}, ${safeY.toInt()})")
        } else {
            Result.failure(IllegalStateException("Touch gesture tap failed at (${safeX.toInt()}, ${safeY.toInt()})."))
        }
    }

    suspend fun doubleTapTarget(labelOrCoords: String): Result<String> {
        val trimmed = labelOrCoords.trim()
        parseCoordinates(trimmed)?.let { (cx, cy) ->
            return doubleTapCoordinates(cx, cy)
        }
        val roots = resolveCandidateRoots(preferExternal = true)
        if (roots.isEmpty()) {
            return Result.failure(IllegalStateException("No active accessibility window available."))
        }
        val targetNode = findMatchingNodeAcrossWindows(roots, trimmed)
            ?: return Result.failure(IllegalStateException("No accessible element matched \"$trimmed\" for double-tap."))
        val rect = Rect()
        runCatching { (findClickableAncestor(targetNode) ?: targetNode).getBoundsInScreen(rect) }
        if (rect.isEmpty || rect.width() <= 0 || rect.height() <= 0) {
            return Result.failure(IllegalStateException("Matched element \"$trimmed\" has empty bounds for double-tap."))
        }
        return doubleTapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat()).map {
            "Double-tapped \"$trimmed\" at (${rect.centerX()}, ${rect.centerY()})"
        }
    }

    suspend fun doubleTapCoordinates(x: Float, y: Float): Result<String> {
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - 2).toFloat()
        val maxY = (dm.heightPixels - 2).toFloat()
        val x1 = humanJitter(x, maxX, 1.4f)
        val y1 = humanJitter(y, maxY, 1.4f)
        val x2 = humanJitter(x, maxX, 2.0f)
        val y2 = humanJitter(y, maxY, 2.0f)
        val p1 = Path().apply { moveTo(x1, y1) }
        val p2 = Path().apply { moveTo(x2, y2) }
        val d1 = humanDuration(58L, 14L)
        val gap = humanDuration(78L, 18L)
        val d2 = humanDuration(60L, 14L)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p1, 0L, d1))
            .addStroke(GestureDescription.StrokeDescription(p2, d1 + gap, d2))
            .build()
        val ok = awaitGestureDispatch(gesture)
        return if (ok) {
            Result.success("Double-tapped screen at (${x1.toInt()}, ${y1.toInt()})")
        } else {
            Result.failure(IllegalStateException("Double-tap gesture failed at (${x1.toInt()}, ${y1.toInt()})."))
        }
    }

    suspend fun longPressTarget(labelOrCoords: String): Result<String> {
        val trimmed = labelOrCoords.trim()
        parseCoordinates(trimmed)?.let { (cx, cy) ->
            return longPressCoordinates(cx, cy)
        }

        val roots = resolveCandidateRoots(preferExternal = true)
        if (roots.isEmpty()) {
            return Result.failure(IllegalStateException("No active accessibility window available."))
        }

        val targetNode = findMatchingNodeAcrossWindows(roots, trimmed)
            ?: return Result.failure(IllegalStateException("No accessible element matched \"$trimmed\" for long-press."))

        val longClickable = findLongClickableAncestor(targetNode)
        if (longClickable != null && runCatching { longClickable.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) }.getOrDefault(false)) {
            return Result.success("Long-pressed \"${longClickable.text ?: longClickable.contentDescription ?: trimmed}\"")
        }

        val rect = Rect()
        runCatching { (longClickable ?: targetNode).getBoundsInScreen(rect) }
        if (rect.isEmpty || rect.width() <= 0 || rect.height() <= 0) {
            return Result.failure(IllegalStateException("Matched element \"$trimmed\" has empty bounds for long-press."))
        }
        return longPressCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat()).map {
            "Gesture long-pressed \"$trimmed\" at (${rect.centerX()}, ${rect.centerY()})"
        }
    }

    suspend fun longPressCoordinates(x: Float, y: Float): Result<String> {
        val dm = resources.displayMetrics
        val safeX = humanJitter(x, (dm.widthPixels - 2).toFloat(), 1.2f)
        val safeY = humanJitter(y, (dm.heightPixels - 2).toFloat(), 1.2f)
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, humanDuration(640L, 60L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = awaitGestureDispatch(gesture)
        return if (ok) {
            Result.success("Long-pressed screen at (${safeX.toInt()}, ${safeY.toInt()})")
        } else {
            Result.failure(IllegalStateException("Touch gesture long-press failed at (${safeX.toInt()}, ${safeY.toInt()})."))
        }
    }

    suspend fun dragTargetOrCoords(spec: String): Result<String> {
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - 2).toFloat()
        val maxY = (dm.heightPixels - 2).toFloat()

        val pairMatch = Regex("""(\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)\s*(?:->|to)\s*(\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
            .find(spec.trim())
        val (sx, sy, ex, ey) = if (pairMatch != null) {
            listOf(
                pairMatch.groupValues[1].toFloat().coerceIn(2f, maxX),
                pairMatch.groupValues[2].toFloat().coerceIn(2f, maxY),
                pairMatch.groupValues[3].toFloat().coerceIn(2f, maxX),
                pairMatch.groupValues[4].toFloat().coerceIn(2f, maxY)
            )
        } else {
            val parts = spec.split(Regex("""\s*(?:->|\bto\b|\bke\b)\s*""", RegexOption.IGNORE_CASE), limit = 2)
            if (parts.size < 2) {
                return Result.failure(IllegalArgumentException("Drag target needs source and destination (e.g. \"Item A -> Trash\" or \"200,800 -> 200,300\")."))
            }
            val root = resolveTargetRoot(preferExternal = true)
                ?: return Result.failure(IllegalStateException("No active accessibility window available for drag."))
            val srcCenter = resolveLabelOrPoint(root, parts[0].trim(), maxX, maxY)
                ?: return Result.failure(IllegalStateException("Drag source \"${parts[0].trim()}\" not found."))
            val dstCenter = resolveLabelOrPoint(root, parts[1].trim(), maxX, maxY)
                ?: return Result.failure(IllegalStateException("Drag destination \"${parts[1].trim()}\" not found."))
            listOf(srcCenter.first, srcCenter.second, dstCenter.first, dstCenter.second)
        }

        val path = buildHumanArcPath(sx, sy, ex, ey)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, humanDuration(520L, 60L)))
            .build()
        val ok = awaitGestureDispatch(gesture)
        return if (ok) {
            Result.success("Dragged (${sx.toInt()},${sy.toInt()}) -> (${ex.toInt()},${ey.toInt()})")
        } else {
            Result.failure(IllegalStateException("Drag gesture failed ($spec)."))
        }
    }

    private fun resolveLabelOrPoint(
        root: AccessibilityNodeInfo,
        token: String,
        maxX: Float,
        maxY: Float
    ): Pair<Float, Float>? {
        parseCoordinates(token)?.let { (cx, cy) ->
            return cx.coerceIn(2f, maxX) to cy.coerceIn(2f, maxY)
        }
        val node = findMatchingNode(root, token, exactFirst = true)
            ?: findMatchingNode(root, token, exactFirst = false)
            ?: return null
        val rect = Rect()
        runCatching { node.getBoundsInScreen(rect) }
        if (rect.isEmpty) return null
        return rect.centerX().toFloat().coerceIn(2f, maxX) to rect.centerY().toFloat().coerceIn(2f, maxY)
    }

    suspend fun swipeGesture(spec: String): Result<String> {
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - 2).toFloat()
        val maxY = (dm.heightPixels - 2).toFloat()
        val pairMatch = Regex("""(\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)\s*(?:->|to|-)\s*(\d+(?:\.\d+)?)\s*,\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
            .find(spec.trim())
        val (sx, sy, ex, ey) = if (pairMatch != null) {
            listOf(
                pairMatch.groupValues[1].toFloat().coerceIn(2f, maxX),
                pairMatch.groupValues[2].toFloat().coerceIn(2f, maxY),
                pairMatch.groupValues[3].toFloat().coerceIn(2f, maxX),
                pairMatch.groupValues[4].toFloat().coerceIn(2f, maxY)
            )
        } else {
            val dir = spec.trim().lowercase()
            val cx = dm.widthPixels * 0.5f
            val cy = dm.heightPixels * 0.5f
            when {
                dir.contains("down") || dir.contains("bawah") -> listOf(humanJitter(cx, maxX, 10f), dm.heightPixels * 0.25f, humanJitter(cx, maxX, 10f), dm.heightPixels * 0.78f)
                dir.contains("left") || dir.contains("kiri") -> listOf(dm.widthPixels * 0.85f, humanJitter(cy, maxY, 10f), dm.widthPixels * 0.15f, humanJitter(cy, maxY, 10f))
                dir.contains("right") || dir.contains("kanan") -> listOf(dm.widthPixels * 0.15f, humanJitter(cy, maxY, 10f), dm.widthPixels * 0.85f, humanJitter(cy, maxY, 10f))
                else -> listOf(humanJitter(cx, maxX, 10f), dm.heightPixels * 0.78f, humanJitter(cx, maxX, 10f), dm.heightPixels * 0.25f)
            }
        }
        val path = buildHumanArcPath(sx, sy, ex, ey)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, humanDuration(275L, 45L)))
            .build()
        val ok = awaitGestureDispatch(gesture)
        return if (ok) {
            Result.success("Swiped (${sx.toInt()},${sy.toInt()}) -> (${ex.toInt()},${ey.toInt()})")
        } else {
            Result.failure(IllegalStateException("Swipe gesture failed ($spec)."))
        }
    }

    suspend fun scrollWindow(direction: String): Result<String> {
        val dir = direction.trim().lowercase()
        val root = resolveTargetRoot(preferExternal = true)
        val isHorizontal = dir == "left" || dir == "kiri" || dir == "right" || dir == "kanan"
        val isBackward = dir == "backward" || dir == "up" || dir == "atas"

        if (!isHorizontal && root != null) {
            val scrollable = findScrollableNode(root)
            if (scrollable != null) {
                val action = if (isBackward) {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
                if (runCatching { scrollable.performAction(action) }.getOrDefault(false)) {
                    return Result.success("Scrolled $direction")
                }
            }
        }

        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - 2).toFloat()
        val maxY = (dm.heightPixels - 2).toFloat()
        val cx = dm.widthPixels * 0.5f
        val cy = dm.heightPixels * 0.5f
        val (startX, startY, endX, endY) = when (dir) {
            "up", "backward", "atas" -> listOf(humanJitter(cx, maxX, 12f), dm.heightPixels * 0.30f, humanJitter(cx, maxX, 12f), dm.heightPixels * 0.74f)
            "left", "kiri" -> listOf(dm.widthPixels * 0.22f, humanJitter(cy, maxY, 12f), dm.widthPixels * 0.80f, humanJitter(cy, maxY, 12f))
            "right", "kanan" -> listOf(dm.widthPixels * 0.80f, humanJitter(cy, maxY, 12f), dm.widthPixels * 0.22f, humanJitter(cy, maxY, 12f))
            else -> listOf(humanJitter(cx, maxX, 12f), dm.heightPixels * 0.74f, humanJitter(cx, maxX, 12f), dm.heightPixels * 0.28f)
        }
        val path = buildHumanArcPath(startX, startY, endX, endY)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, humanDuration(310L, 45L)))
            .build()
        val ok = awaitGestureDispatch(gesture)
        return if (ok) {
            Result.success("Human-scrolled $direction")
        } else {
            Result.failure(IllegalStateException("Scroll gesture failed ($direction)."))
        }
    }

    suspend fun inputText(targetLabel: String, text: String): Result<String> {
        val root = resolveTargetRoot(preferExternal = true)
            ?: return Result.failure(IllegalStateException("No active accessibility window available."))
        val node = findEditableNode(root, targetLabel.trim())
            ?: return Result.failure(IllegalStateException("No editable input field matched \"$targetLabel\"."))
        if (runCatching { node.isPassword }.getOrDefault(false)) {
            return Result.failure(IllegalStateException("Password fields are protected from automated input."))
        }
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        if (!runCatching { node.isFocused }.getOrDefault(false)) {
            val rect = Rect()
            runCatching { node.getBoundsInScreen(rect) }
            if (!rect.isEmpty) {
                tapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat())
            } else {
                runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            }
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        return if (ok) Result.success("Entered text into field") else Result.failure(IllegalStateException("Failed to set text"))
    }

    suspend fun clearInputText(targetLabel: String): Result<String> {
        val root = resolveTargetRoot(preferExternal = true)
            ?: return Result.failure(IllegalStateException("No active accessibility window available."))
        val node = findEditableNode(root, targetLabel.trim())
            ?: return Result.failure(IllegalStateException("No editable input field matched \"$targetLabel\"."))
        if (runCatching { node.isPassword }.getOrDefault(false)) {
            return Result.failure(IllegalStateException("Password fields are protected from automated edits."))
        }
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        val ok = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        return if (ok) Result.success("Cleared input field") else Result.failure(IllegalStateException("Failed to clear input field"))
    }

    suspend fun pressEnterOrSubmit(): Result<String> {
        val root = resolveTargetRoot(preferExternal = true)
            ?: return Result.failure(IllegalStateException("No active accessibility window available."))
        val focusedInput = findFocusedOrEditableNode(root)
        if (focusedInput != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val imeOk = runCatching {
                focusedInput.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }.getOrDefault(false)
            if (imeOk) {
                return Result.success("Submitted active input via IME Enter")
            }
        }
        val submitLabels = listOf("Search", "Send", "Submit", "Go", "Done", "Cari", "Kirim", "Selesai")
        for (label in submitLabels) {
            val candidate = findMatchingNode(root, label, exactFirst = true)
            if (candidate != null) {
                val clickable = findClickableAncestor(candidate)
                if (clickable != null && runCatching { clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) {
                    return Result.success("Pressed \"$label\" submit button")
                }
            }
        }
        return Result.failure(IllegalStateException("No active IME Enter action or submit button found."))
    }

    fun navigateBack(): Result<String> {
        val ok = runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }.getOrDefault(false)
        return if (ok) Result.success("Navigated back") else Result.failure(IllegalStateException("Global back failed"))
    }

    fun navigateHome(): Result<String> {
        val ok = runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
        return if (ok) Result.success("Navigated Home") else Result.failure(IllegalStateException("Global home failed"))
    }

    fun openRecents(): Result<String> {
        val ok = runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }.getOrDefault(false)
        return if (ok) Result.success("Opened recent apps") else Result.failure(IllegalStateException("Open recents failed"))
    }

    fun openNotificationsPanel(quickSettings: Boolean = false): Result<String> {
        val action = if (quickSettings) GLOBAL_ACTION_QUICK_SETTINGS else GLOBAL_ACTION_NOTIFICATIONS
        val label = if (quickSettings) "quick settings" else "notifications"
        val ok = runCatching { performGlobalAction(action) }.getOrDefault(false)
        return if (ok) Result.success("Opened $label panel") else Result.failure(IllegalStateException("Failed to open $label"))
    }

    fun performSystemGlobalAction(mode: String): Result<String> {
        val normalized = mode.trim().lowercase()
        val action = when (normalized) {
            "screenshot", "capture" -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_TAKE_SCREENSHOT
                } else {
                    return Result.failure(IllegalStateException("Accessibility screenshot requires Android 9+."))
                }
            }
            "power", "power_dialog", "power_menu" -> GLOBAL_ACTION_POWER_DIALOG
            "split", "split_screen" -> GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN
            "lock", "lock_screen" -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_LOCK_SCREEN
                } else {
                    return Result.failure(IllegalStateException("Accessibility screen lock requires Android 9+."))
                }
            }
            "dismiss_notifications", "close_notifications" -> {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE
                } else {
                    GLOBAL_ACTION_BACK
                }
            }
            else -> return Result.failure(IllegalArgumentException("Unsupported system global action \"$mode\"."))
        }
        val ok = runCatching { performGlobalAction(action) }.getOrDefault(false)
        return if (ok) {
            Result.success("Executed system global action: $normalized")
        } else {
            Result.failure(IllegalStateException("System global action \"$normalized\" was rejected by the device."))
        }
    }

    private suspend fun awaitGestureDispatch(gesture: GestureDescription): Boolean {
        return suspendCancellableCoroutine { cont ->
            val dispatched = runCatching {
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    mainHandler
                )
            }.getOrDefault(false)
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    private fun parseCoordinates(raw: String): Pair<Float, Float>? {
        val match = Regex("""^(?:x\s*=\s*)?(\d+(?:\.\d+)?)\s*[,;]\s*(?:y\s*=\s*)?(\d+(?:\.\d+)?)$""", RegexOption.IGNORE_CASE)
            .find(raw.trim()) ?: return null
        val x = match.groupValues[1].toFloatOrNull() ?: return null
        val y = match.groupValues[2].toFloatOrNull() ?: return null
        return x to y
    }

    private fun normalizeForMatch(raw: String): String {
        return raw
            .lowercase()
            .replace(Regex("[\u00A0\u2010-\u2015]"), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun findMatchingNodeAcrossWindows(
        roots: List<AccessibilityNodeInfo>,
        query: String
    ): AccessibilityNodeInfo? {
        for (root in roots) {
            findMatchingNode(root, query, exactFirst = true, fuzzyFallback = false)?.let { return it }
        }
        for (root in roots) {
            findMatchingNode(root, query, exactFirst = false, fuzzyFallback = false)?.let { return it }
        }
        for (root in roots) {
            findMatchingNode(root, query, exactFirst = false, fuzzyFallback = true)?.let { return it }
        }
        return null
    }

    private fun findMatchingNode(
        node: AccessibilityNodeInfo?,
        query: String,
        exactFirst: Boolean,
        fuzzyFallback: Boolean = false,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (node == null || query.isBlank() || depth > 18) return null
        val text = runCatching { node.text?.toString() }.getOrNull().orEmpty().trim()
        val desc = runCatching { node.contentDescription?.toString() }.getOrNull().orEmpty().trim()
        val hint = runCatching { node.hintText?.toString() }.getOrNull().orEmpty().trim()
        val resId = runCatching { node.viewIdResourceName?.substringAfterLast("/") }.getOrNull().orEmpty()

        val matched = when {
            exactFirst -> {
                text.equals(query, true) || desc.equals(query, true) || hint.equals(query, true) || resId.equals(query, true)
            }
            !fuzzyFallback -> {
                text.contains(query, true) || desc.contains(query, true) || hint.contains(query, true) || resId.contains(query, true)
            }
            else -> {
                val normQuery = normalizeForMatch(query)
                val queryTokens = normQuery.split(" ").filter { it.length >= 2 }
                if (normQuery.isBlank()) {
                    false
                } else {
                    listOf(text, desc, hint, resId).any { candidate ->
                        val normCand = normalizeForMatch(candidate)
                        normCand.isNotBlank() && (
                            normCand.contains(normQuery) ||
                                (queryTokens.size >= 2 && queryTokens.all { tok -> normCand.contains(tok) })
                            )
                    }
                }
            }
        }
        if (matched) return node

        val count = runCatching { node.childCount }.getOrDefault(0).coerceAtMost(48)
        for (i in 0 until count) {
            findMatchingNode(runCatching { node.getChild(i) }.getOrNull(), query, exactFirst, fuzzyFallback, depth + 1)?.let { return it }
        }
        return null
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = node
        var hops = 0
        while (cur != null && hops < 6) {
            if (runCatching { cur.isClickable }.getOrDefault(false)) return cur
            cur = runCatching { cur.parent }.getOrNull()
            hops++
        }
        return null
    }

    private fun findLongClickableAncestor(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = node
        var hops = 0
        while (cur != null && hops < 6) {
            if (runCatching { cur.isLongClickable }.getOrDefault(false)) return cur
            cur = runCatching { cur.parent }.getOrNull()
            hops++
        }
        return null
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 18) return null
        if (runCatching { node.isScrollable }.getOrDefault(false)) return node
        val count = runCatching { node.childCount }.getOrDefault(0).coerceAtMost(48)
        for (i in 0 until count) {
            findScrollableNode(runCatching { node.getChild(i) }.getOrNull(), depth + 1)?.let { return it }
        }
        return null
    }

    private fun findFocusedOrEditableNode(node: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 18) return null
        val isEdit = runCatching { node.isEditable }.getOrDefault(false)
        val isPwd = runCatching { node.isPassword }.getOrDefault(false)
        val isFoc = runCatching { node.isFocused }.getOrDefault(false)
        if (isEdit && !isPwd && isFoc) return node
        val count = runCatching { node.childCount }.getOrDefault(0).coerceAtMost(48)
        for (i in 0 until count) {
            findFocusedOrEditableNode(runCatching { node.getChild(i) }.getOrNull(), depth + 1)?.let { return it }
        }
        return findEditableNode(node, "input", depth)
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?, query: String, depth: Int = 0): AccessibilityNodeInfo? {
        if (node == null || depth > 18) return null
        val isEdit = runCatching { node.isEditable }.getOrDefault(false)
        val isPwd = runCatching { node.isPassword }.getOrDefault(false)
        if (isEdit && !isPwd) {
            if (query.isBlank() || query.equals("input", true) || query.equals("active field", true) || query.equals("active_field", true)) {
                return node
            }
            val text = runCatching { node.text?.toString() }.getOrNull().orEmpty()
            val hint = runCatching { node.hintText?.toString() }.getOrNull().orEmpty()
            val desc = runCatching { node.contentDescription?.toString() }.getOrNull().orEmpty()
            val resId = runCatching { node.viewIdResourceName?.substringAfterLast("/") }.getOrNull().orEmpty()
            if (text.contains(query, true) || hint.contains(query, true) || desc.contains(query, true) || resId.contains(query, true)) {
                return node
            }
        }
        val count = runCatching { node.childCount }.getOrDefault(0).coerceAtMost(48)
        for (i in 0 until count) {
            findEditableNode(runCatching { node.getChild(i) }.getOrNull(), query, depth + 1)?.let { return it }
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
