package ai.dika.dai.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent

/**
 * Read-only-by-default accessibility service.
 *
 * It exposes the active window as text plus bounds so the planner can reason
 * about the screen, and performs gestures only when the agent asks for them.
 * It never signs in, solves CAPTCHAs or bypasses a system permission prompt.
 */
class DaiAccessibilityService : AccessibilityService() {

    private lateinit var reader: ScreenReader

    override fun onServiceConnected() {
        super.onServiceConnected()
        reader = ScreenReader(this)
        AccessibilityBridge.attach(this, reader)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // The agent observes on demand; events are only used to keep the
        // bridge alive, so nothing is recorded here.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        AccessibilityBridge.detach(this)
        super.onDestroy()
    }

    fun observeScreen() = reader.observe()

    fun tap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int): Boolean {
        val path = Path().apply {
            moveTo(fromX.toFloat(), fromY.toFloat())
            lineTo(toX.toFloat(), toY.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 240))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun pressRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    fun setText(text: String): Boolean = reader.setTextOnFocused(text)

    fun scroll(forward: Boolean): Boolean {
        if (reader.scroll(forward)) return true
        val metrics = resources.displayMetrics
        val midX = metrics.widthPixels / 2
        return if (forward) {
            swipe(midX, (metrics.heightPixels * 0.72f).toInt(), midX, (metrics.heightPixels * 0.28f).toInt())
        } else {
            swipe(midX, (metrics.heightPixels * 0.28f).toInt(), midX, (metrics.heightPixels * 0.72f).toInt())
        }
    }

    fun boundsOf(id: String?): Rect? = reader.boundsFor(id)
}
