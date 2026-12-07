package com.example.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.app.DaiApplication
import com.example.bridge.TaskStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isExpanded = false

    private var statusBadgeView: TextView? = null
    private var compactContainer: LinearLayout? = null
    private var expandedContainer: LinearLayout? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            _isRunning.value = false
            stopSelf()
            return
        }
        startForegroundOverlayNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        scope.launch {
            val prefs = (application as? DaiApplication)?.container?.preferencesStore?.preferences?.first()
            attachOverlay(prefs?.overlayX ?: 28, prefs?.overlayY ?: 260)
            observeAgentStatus()
        }
        _isRunning.value = true
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        rootContainer?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        rootContainer = null
        scope.cancel()
    }

    private fun startForegroundOverlayNotification() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channelId = "dai_overlay_channel"
        if (mgr?.getNotificationChannel(channelId) == null) {
            mgr?.createNotificationChannel(
                NotificationChannel(channelId, "D.A.I Floating Panel", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("D.A.I Floating Assistant")
            .setContentText("Tap the floating orb to issue commands or pause/stop tasks")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(4102, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(4102, notif)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlay(initialX: Int, initialY: Int) {
        val dp = resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY.coerceAtLeast((56 * dp).toInt())
        }
        layoutParams = params

        val container = FrameLayout(this)

        val compact = buildCompactView(dp)
        val expanded = buildExpandedView(dp).apply { visibility = View.GONE }

        compactContainer = compact
        expandedContainer = expanded

        container.addView(compact)
        container.addView(expanded)

        setupDragBehavior(compact, params, dp)

        rootContainer = container
        windowManager?.addView(container, params)
    }

    private fun buildCompactView(dp: Float): LinearLayout {
        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#EE0D1526"))
            cornerRadius = 28 * dp
            setStroke((1.2f * dp).toInt(), Color.parseColor("#5538BDF8"))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg
            elevation = 10 * dp
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())

            val dot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#38BDF8"))
                }
            }
            addView(dot, LinearLayout.LayoutParams((10 * dp).toInt(), (10 * dp).toInt()).apply {
                marginEnd = (8 * dp).toInt()
            })

            val title = TextView(context).apply {
                text = "D.A.I"
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            addView(title)
        }
    }

    private fun buildExpandedView(dp: Float): LinearLayout {
        val panelBg = GradientDrawable().apply {
            setColor(Color.parseColor("#F50B111E"))
            cornerRadius = 22 * dp
            setStroke((1.2f * dp).toInt(), Color.parseColor("#6638BDF8"))
        }

        val inputField = EditText(this).apply {
            hint = "Ask D.A.I to act..."
            setHintTextColor(Color.parseColor("#88A0B8"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#162033"))
                cornerRadius = 12 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#334155"))
            }
        }

        val statusBadge = TextView(this).apply {
            text = "Idle • Ready"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 11f
        }
        statusBadgeView = statusBadge

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg
            elevation = 14 * dp
            setPadding((14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
            layoutParams = FrameLayout.LayoutParams((288 * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT)

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val lbl = TextView(context).apply {
                    text = "D.A.I Assistant"
                    setTextColor(Color.WHITE)
                    textSize = 14f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }
                addView(lbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val minBtn = Button(context).apply {
                    text = "Minimize"
                    textSize = 11f
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener { setExpanded(false) }
                }
                addView(minBtn)

                val closeBtn = Button(context).apply {
                    text = "✕"
                    textSize = 12f
                    setTextColor(Color.parseColor("#F87171"))
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener { stopSelf() }
                }
                addView(closeBtn)
            }
            addView(header)
            addView(statusBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (8 * dp).toInt()
            })

            addView(inputField, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = (8 * dp).toInt()
            })

            val actionRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val runBtn = makePillButton("Run", "#0EA5E9", dp) {
                    val cmd = inputField.text?.toString()?.trim().orEmpty()
                    if (cmd.isNotEmpty()) {
                        (application as? DaiApplication)?.container?.orchestrator?.startInstruction(cmd)
                        inputField.setText("")
                    }
                }
                val pauseBtn = makePillButton("Pause", "#334155", dp) {
                    val orch = (application as? DaiApplication)?.container?.orchestrator
                    if (orch?.state?.value?.activeTask?.status == TaskStatus.PAUSED) {
                        orch.resumeTask()
                    } else {
                        orch?.pauseTask()
                    }
                }
                val stopBtn = makePillButton("STOP", "#DC2626", dp) {
                    (application as? DaiApplication)?.container?.orchestrator?.cancelTask(emergency = true)
                }
                addView(runBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * dp).toInt() })
                addView(pauseBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * dp).toInt() })
                addView(stopBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            addView(actionRow)

            val shortcutRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val transBtn = makePillButton("Translate", "#1E293B", dp) {
                    (application as? DaiApplication)?.container?.orchestrator?.startInstruction("Translate visible screen text")
                }
                val openAppBtn = makePillButton("Open App", "#1E293B", dp) {
                    startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                addView(transBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * dp).toInt() })
                addView(openAppBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            addView(shortcutRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * dp).toInt()
            })
        }
    }

    private fun makePillButton(label: String, hexColor: String, dp: Float, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hexColor))
                cornerRadius = 10 * dp
            }
            setPadding((6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { onClick() }
        }
    }

    private fun setExpanded(expanded: Boolean) {
        isExpanded = expanded
        compactContainer?.visibility = if (expanded) View.GONE else View.VISIBLE
        expandedContainer?.visibility = if (expanded) View.VISIBLE else View.GONE

        val params = layoutParams ?: return
        params.flags = if (expanded) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        rootContainer?.let { runCatching { windowManager?.updateViewLayout(it, params) } }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragBehavior(view: View, params: WindowManager.LayoutParams, dp: Float) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) dragging = true
                    params.x = initialX + dx
                    params.y = (initialY + dy).coerceAtLeast((44 * dp).toInt())
                    rootContainer?.let { runCatching { windowManager?.updateViewLayout(it, params) } }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        setExpanded(true)
                    } else {
                        snapToNearestEdge(params, dp)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(params: WindowManager.LayoutParams, dp: Float) {
        val screenWidth = resources.displayMetrics.widthPixels
        val viewWidth = compactContainer?.width ?: (100 * dp).toInt()
        val margin = (12 * dp).toInt()
        val targetX = if (params.x + viewWidth / 2 < screenWidth / 2) {
            margin
        } else {
            (screenWidth - viewWidth - margin).coerceAtLeast(margin)
        }
        val animator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                rootContainer?.let { runCatching { windowManager?.updateViewLayout(it, params) } }
            }
        }
        animator.start()
        scope.launch {
            (application as? DaiApplication)?.container?.preferencesStore?.saveOverlayPosition(targetX, params.y)
        }
    }

    private fun observeAgentStatus() {
        val orchestrator = (application as? DaiApplication)?.container?.orchestrator ?: return
        scope.launch {
            orchestrator.state.collect { agentState ->
                val task = agentState.activeTask
                val text = if (task == null) {
                    "Idle • Ready"
                } else {
                    "${task.status.name} • Step ${task.currentStepIndex + 1}/${task.planSteps.size.coerceAtLeast(1)}"
                }
                statusBadgeView?.text = text
            }
        }
    }

    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) return false
            val intent = Intent(context, FloatingOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            return true
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }
}
