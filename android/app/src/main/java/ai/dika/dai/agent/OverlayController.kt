package ai.dika.dai.agent

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Small floating status pill the user can always see during a run, with real
 * pause and stop controls. It needs the overlay permission; without it the
 * agent still runs and the workspace shows the same state.
 */
class OverlayController(private val context: Context) {

    private var windowManager: WindowManager? = null
    private var root: LinearLayout? = null
    private var statusView: TextView? = null
    private var toggleView: TextView? = null

    var onPauseToggle: (() -> Unit)? = null
    var onStop: (() -> Unit)? = null

    val canShow: Boolean get() = Settings.canDrawOverlays(context)

    fun show(status: String) {
        if (!canShow) return
        if (root != null) {
            update(status)
            return
        }
        val manager = context.getSystemService(WindowManager::class.java) ?: return
        windowManager = manager

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(9), dp(10), dp(9))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#F21B1B1F"))
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }

        val dot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#6C8CFF"))
            }
        }
        pill.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(9) })

        val label = TextView(context).apply {
            text = status
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = dp(170)
        }
        pill.addView(label)
        statusView = label

        toggleView = TextView(context).apply {
            this.text = "Pause"
            setTextColor(Color.parseColor("#CBD5FF"))
            textSize = 12f
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { onPauseToggle?.invoke() }
        }
        pill.addView(toggleView)

        val stop = TextView(context).apply {
            this.text = "Stop"
            setTextColor(Color.parseColor("#FF9C9C"))
            textSize = 12f
            setPadding(dp(10), dp(5), dp(6), dp(5))
            setOnClickListener { onStop?.invoke() }
        }
        pill.addView(stop)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(28)
        }

        runCatching { manager.addView(pill, params) }
            .onSuccess { root = pill }
            .onFailure { root = null }
    }

    fun update(status: String, paused: Boolean = false) {
        statusView?.text = status
        toggleView?.text = if (paused) "Resume" else "Pause"
    }

    fun hide() {
        val view = root ?: return
        runCatching { windowManager?.removeView(view) }
        root = null
        statusView = null
        toggleView = null
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
