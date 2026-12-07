package com.example.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.res.ResourcesCompat
import com.example.MainActivity
import com.example.R
import com.example.app.DaiApplication
import com.example.bridge.TaskStatus
import com.example.ui.theme.DaiMotion
import com.example.ui.theme.IosSpringInterpolator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

class FloatingOverlayService : Service() {

    private data class SafeBounds(
        val minX: Int,
        val maxX: Int,
        val minY: Int,
        val maxY: Int
    ) {
        val usableWidth: Int get() = (maxX - minX).coerceAtLeast(1)
        val usableHeight: Int get() = (maxY - minY).coerceAtLeast(1)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var rootContainer: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isExpanded = false

    private var statusBadgeView: TextView? = null
    private var compactDotView: View? = null
    private var compactTitleView: TextView? = null
    private var outputPreviewView: TextView? = null
    private var confirmationCard: LinearLayout? = null
    private var confirmationTitleView: TextView? = null
    private var pauseResumeButton: Button? = null
    private var commandInputView: EditText? = null
    private var compactContainer: LinearLayout? = null
    private var expandedContainer: LinearLayout? = null
    private var logoAlphaSeekBar: SeekBar? = null
    private var logoAlphaLabelView: TextView? = null
    private var logoVisibilityToggleBtn: Button? = null
    private var resizeSizeHintView: TextView? = null

    private var edgeSnapAnimator: ValueAnimator? = null
    private var orbAnimatorSet: AnimatorSet? = null
    private var confirmAnimatorSet: AnimatorSet? = null
    private var isConfirmationVisible = false
    private var lastDotColorHex: String? = null
    private var reducedMotion = false

    private var currentWidthDp: Int = 310
    private var currentHeightDp: Int = 380
    private var currentLogoAlpha: Float = 0.94f
    private var currentLogoVisible: Boolean = true
    private var isUserDraggingResizeOrSlider = false

    private var displayTypeface: Typeface? = null
    private var bodyTypeface: Typeface? = null
    private var monoTypeface: Typeface? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TOGGLE_LOGO) {
            val nextVisible = !currentLogoVisible
            currentLogoVisible = nextVisible
            applyCompactLogoAppearance()
            scope.launch {
                (application as? DaiApplication)?.container?.preferencesStore?.setOverlayLogoVisible(nextVisible)
            }
        }
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            _isRunning.value = false
            stopSelf()
            return
        }
        instance = this
        startForegroundOverlayNotification()
        displayTypeface = runCatching { ResourcesCompat.getFont(this, R.font.plus_jakarta_sans) }.getOrNull()
        bodyTypeface = runCatching { ResourcesCompat.getFont(this, R.font.inter) }.getOrNull()
        monoTypeface = runCatching { ResourcesCompat.getFont(this, R.font.jetbrains_mono) }.getOrNull()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val prefsStore = (application as? DaiApplication)?.container?.preferencesStore
        scope.launch {
            val prefs = prefsStore?.preferences?.first()
            reducedMotion = prefs?.reducedMotion ?: false
            currentWidthDp = prefs?.overlayWidthDp ?: 310
            currentHeightDp = prefs?.overlayHeightDp ?: 380
            currentLogoAlpha = prefs?.overlayLogoAlpha ?: 0.94f
            currentLogoVisible = prefs?.overlayLogoVisible ?: true
            attachOverlay(prefs?.overlayX ?: 28, prefs?.overlayY ?: 260)
            observeAgentStatus()
        }
        scope.launch {
            prefsStore?.preferences?.collect { prefs ->
                reducedMotion = prefs.reducedMotion
                if (!isUserDraggingResizeOrSlider) {
                    val sizeChanged = currentWidthDp != prefs.overlayWidthDp || currentHeightDp != prefs.overlayHeightDp
                    currentWidthDp = prefs.overlayWidthDp
                    currentHeightDp = prefs.overlayHeightDp
                    currentLogoAlpha = prefs.overlayLogoAlpha
                    currentLogoVisible = prefs.overlayLogoVisible
                    applyCompactLogoAppearance()
                    if (sizeChanged) {
                        applyExpandedWindowSize()
                    }
                }
            }
        }
        _isRunning.value = true
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyExpandedWindowSize()
        rootContainer?.post { clampAndUpdatePosition(persistPosition = false) }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        _isRunning.value = false
        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = null
        orbAnimatorSet?.cancel()
        orbAnimatorSet = null
        confirmAnimatorSet?.cancel()
        confirmAnimatorSet = null
        rootContainer?.let { view ->
            if (view.isAttachedToWindow) {
                runCatching { windowManager?.removeViewImmediate(view) }
            }
        }
        rootContainer = null
        compactContainer = null
        expandedContainer = null
        compactDotView = null
        compactTitleView = null
        statusBadgeView = null
        outputPreviewView = null
        confirmationCard = null
        confirmationTitleView = null
        pauseResumeButton = null
        commandInputView = null
        logoAlphaSeekBar = null
        logoAlphaLabelView = null
        logoVisibilityToggleBtn = null
        resizeSizeHintView = null
        scope.cancel()
    }

    private fun safeUpdateViewLayout(view: View?, params: WindowManager.LayoutParams?) {
        if (view != null && params != null && view.isAttachedToWindow) {
            runCatching { windowManager?.updateViewLayout(view, params) }
        }
    }

    private fun startForegroundOverlayNotification() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channelId = "dai_overlay_channel"
        if (mgr?.getNotificationChannel(channelId) == null) {
            mgr?.createNotificationChannel(
                NotificationChannel(channelId, "D.A.I Floating Panel", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val toggleLogoPendingIntent = PendingIntent.getService(
            this,
            4103,
            Intent(this, FloatingOverlayService::class.java).setAction(ACTION_TOGGLE_LOGO),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            4104,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("D.A.I Floating Orb Active")
            .setContentText("Tap orb to expand, resize, or adjust logo visibility")
            .setContentIntent(openAppPendingIntent)
            .addAction(0, "Show / Hide Orb Logo", toggleLogoPendingIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(4102, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(4102, notif)
        }
    }

    private fun getSafeBounds(): SafeBounds {
        val wm = windowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            val bounds = metrics.bounds
            return SafeBounds(
                minX = insets.left,
                maxX = (bounds.width() - insets.right).coerceAtLeast(insets.left + 1),
                minY = insets.top,
                maxY = (bounds.height() - insets.bottom).coerceAtLeast(insets.top + 1)
            )
        }
        val dm = resources.displayMetrics
        val statusBarRes = resources.getIdentifier("status_bar_height", "dimen", "android")
        val navBarRes = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val statusH = if (statusBarRes > 0) resources.getDimensionPixelSize(statusBarRes) else (28 * dm.density).toInt()
        val navH = if (navBarRes > 0) resources.getDimensionPixelSize(navBarRes) else (48 * dm.density).toInt()
        return SafeBounds(
            minX = 0,
            maxX = dm.widthPixels,
            minY = statusH,
            maxY = (dm.heightPixels - navH).coerceAtLeast(statusH + 1)
        )
    }

    private fun computeExpandedWidthPx(bounds: SafeBounds, dp: Float): Int {
        val minPx = (230 * dp).toInt()
        val maxPx = (bounds.usableWidth * 0.96f).toInt().coerceAtLeast(minPx)
        return (currentWidthDp * dp).toInt().coerceIn(minPx, maxPx)
    }

    private fun computeExpandedHeightPx(bounds: SafeBounds, dp: Float): Int {
        val minPx = (240 * dp).toInt()
        val maxPx = (bounds.usableHeight * 0.88f).toInt().coerceAtLeast(minPx)
        return (currentHeightDp * dp).toInt().coerceIn(minPx, maxPx)
    }

    private fun applyExpandedWindowSize() {
        val expanded = expandedContainer ?: return
        val dp = resources.displayMetrics.density
        val bounds = getSafeBounds()
        val w = computeExpandedWidthPx(bounds, dp)
        val h = computeExpandedHeightPx(bounds, dp)
        expanded.layoutParams = FrameLayout.LayoutParams(w, h)
        resizeSizeHintView?.text = "${(w / dp).roundToInt()}×${(h / dp).roundToInt()}dp"
        safeUpdateViewLayout(rootContainer, layoutParams)
    }

    private fun applyCompactLogoAppearance() {
        val compact = compactContainer ?: return
        val title = compactTitleView
        val dot = compactDotView
        val dp = resources.displayMetrics.density

        if (currentLogoVisible) {
            title?.visibility = View.VISIBLE
            compact.background = GradientDrawable().apply {
                setColor(Color.parseColor("#F00C1322"))
                cornerRadius = 30 * dp
                setStroke((1.3f * dp).toInt(), Color.parseColor("#8838BDF8"))
            }
            compact.setPadding((14 * dp).toInt(), (9 * dp).toInt(), (14 * dp).toInt(), (9 * dp).toInt())
            compact.minimumWidth = (76 * dp).toInt()
            compact.minimumHeight = (44 * dp).toInt()
            compact.alpha = currentLogoAlpha.coerceIn(0.10f, 1.0f)
            dot?.layoutParams = LinearLayout.LayoutParams((10 * dp).toInt(), (10 * dp).toInt()).apply {
                marginEnd = (7 * dp).toInt()
            }
        } else {
            // Stealth hidden mode: hides text logo & pill frame, leaving only a tiny discreet touch dot
            title?.visibility = View.GONE
            compact.background = GradientDrawable().apply {
                setColor(Color.parseColor("#220C1322"))
                cornerRadius = 22 * dp
                setStroke((1f * dp).toInt(), Color.parseColor("#3338BDF8"))
            }
            compact.setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            compact.minimumWidth = (30 * dp).toInt()
            compact.minimumHeight = (30 * dp).toInt()
            compact.alpha = minOf(currentLogoAlpha, 0.28f).coerceAtLeast(0.10f)
            dot?.layoutParams = LinearLayout.LayoutParams((8 * dp).toInt(), (8 * dp).toInt()).apply {
                marginEnd = 0
            }
        }
        compact.requestLayout()

        val pct = (currentLogoAlpha * 100f).roundToInt()
        logoAlphaLabelView?.text = "Orb Brightness: $pct%"
        logoVisibilityToggleBtn?.text = if (currentLogoVisible) "Hide Logo" else "Show Logo"
        logoAlphaSeekBar?.let { bar ->
            val targetProgress = (pct - 10).coerceIn(0, 90)
            if (bar.progress != targetProgress) {
                bar.progress = targetProgress
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlay(initialX: Int, initialY: Int) {
        val dp = resources.displayMetrics.density
        val bounds = getSafeBounds()
        val margin = (8 * dp).toInt()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX.coerceIn(bounds.minX + margin, (bounds.maxX - (100 * dp).toInt()).coerceAtLeast(bounds.minX + margin))
            y = initialY.coerceIn(bounds.minY + margin, (bounds.maxY - (80 * dp).toInt()).coerceAtLeast(bounds.minY + margin))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        }
        layoutParams = params

        val container = FrameLayout(this)
        val compact = buildCompactView(dp)
        val expanded = buildExpandedView(dp, bounds).apply { visibility = View.GONE }

        compactContainer = compact
        expandedContainer = expanded

        container.addView(compact)
        container.addView(expanded)

        setupDragBehavior(compact, params, dp, expandOnTap = true)

        rootContainer = container
        windowManager?.addView(container, params)
        applyCompactLogoAppearance()
        val targetAlpha = compact.alpha
        if (!reducedMotion) {
            compact.alpha = 0f
            compact.scaleX = 0.78f
            compact.scaleY = 0.78f
            orbAnimatorSet = AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(compact, View.SCALE_X, 1f).apply {
                        duration = 380L
                        interpolator = IosSpringInterpolator(DaiMotion.PANEL_ENTER_DAMPING, DaiMotion.PANEL_ENTER_STIFFNESS, 0.38f)
                    },
                    ObjectAnimator.ofFloat(compact, View.SCALE_Y, 1f).apply {
                        duration = 380L
                        interpolator = IosSpringInterpolator(DaiMotion.PANEL_ENTER_DAMPING, DaiMotion.PANEL_ENTER_STIFFNESS, 0.38f)
                    },
                    ObjectAnimator.ofFloat(compact, View.ALPHA, targetAlpha).apply {
                        duration = 160L
                        interpolator = DecelerateInterpolator()
                    }
                )
                start()
            }
        }
        container.post { clampAndUpdatePosition(persistPosition = false) }
    }

    private fun buildCompactView(dp: Float): LinearLayout {
        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#F00C1322"))
            cornerRadius = 30 * dp
            setStroke((1.3f * dp).toInt(), Color.parseColor("#8838BDF8"))
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = cardBg
            elevation = 12 * dp
            minimumHeight = (44 * dp).toInt()
            setPadding((14 * dp).toInt(), (9 * dp).toInt(), (14 * dp).toInt(), (9 * dp).toInt())

            val dot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#38BDF8"))
                }
            }
            compactDotView = dot
            addView(dot, LinearLayout.LayoutParams((10 * dp).toInt(), (10 * dp).toInt()).apply {
                marginEnd = (7 * dp).toInt()
            })

            val title = TextView(context).apply {
                text = "D.A.I"
                setTextColor(Color.WHITE)
                textSize = 13.5f
                setTypeface(displayTypeface ?: typeface, Typeface.BOLD)
                maxLines = 1
            }
            compactTitleView = title
            addView(title)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildExpandedView(dp: Float, bounds: SafeBounds): LinearLayout {
        val panelBg = GradientDrawable().apply {
            setColor(Color.parseColor("#F60B111E"))
            cornerRadius = 22 * dp
            setStroke((1.2f * dp).toInt(), Color.parseColor("#7038BDF8"))
        }

        val inputField = EditText(this).apply {
            hint = "Tell D.A.I your goal — AI runs tools autonomously..."
            setHintTextColor(Color.parseColor("#88A0B8"))
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = bodyTypeface ?: typeface
            maxLines = 2
            setPadding((11 * dp).toInt(), (8 * dp).toInt(), (11 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#162033"))
                cornerRadius = 12 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#334155"))
            }
        }
        commandInputView = inputField

        val statusBadge = TextView(this).apply {
            text = "Idle • Ready"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 11f
            typeface = monoTypeface ?: typeface
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        statusBadgeView = statusBadge

        val outputPreview = TextView(this).apply {
            text = "AI selects and executes all Android & Browser tools automatically from your goal."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11.5f
            typeface = bodyTypeface ?: typeface
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#11192A"))
                cornerRadius = 10 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#1E293B"))
            }
        }
        outputPreviewView = outputPreview

        val confirmTitle = TextView(this).apply {
            text = "Confirm high-impact action?"
            setTextColor(Color.parseColor("#FDE68A"))
            textSize = 11.5f
            setTypeface(bodyTypeface ?: typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        confirmationTitleView = confirmTitle

        val confirmBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A1E0A"))
                cornerRadius = 12 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#F59E0B"))
            }
            addView(confirmTitle)
            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val approveBtn = makePillButton("Approve", "#059669", dp) {
                    setExpanded(false)
                    (application as? DaiApplication)?.container?.orchestrator?.confirmPendingHighImpact(true)
                }
                val declineBtn = makePillButton("Decline", "#B91C1C", dp) {
                    (application as? DaiApplication)?.container?.orchestrator?.confirmPendingHighImpact(false)
                }
                addView(approveBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * dp).toInt() })
                addView(declineBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            addView(btnRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * dp).toInt()
            })
        }
        confirmationCard = confirmBox

        val panelWidth = computeExpandedWidthPx(bounds, dp)
        val panelHeight = computeExpandedHeightPx(bounds, dp)

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg
            elevation = 14 * dp
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            layoutParams = FrameLayout.LayoutParams(panelWidth, panelHeight)

            // Header bar (draggable)
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val lbl = TextView(context).apply {
                    text = "⋮ D.A.I Agent Orb"
                    setTextColor(Color.WHITE)
                    textSize = 13.5f
                    setTypeface(displayTypeface ?: typeface, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                addView(lbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val minBtn = Button(context).apply {
                    text = "–"
                    textSize = 15f
                    typeface = bodyTypeface ?: typeface
                    isAllCaps = false
                    minWidth = (42 * dp).toInt()
                    minimumWidth = (42 * dp).toInt()
                    minHeight = (36 * dp).toInt()
                    minimumHeight = (36 * dp).toInt()
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener { setExpanded(false) }
                }
                addView(minBtn)

                val closeBtn = Button(context).apply {
                    text = "✕"
                    textSize = 13f
                    minWidth = (42 * dp).toInt()
                    minimumWidth = (42 * dp).toInt()
                    minHeight = (36 * dp).toInt()
                    minimumHeight = (36 * dp).toInt()
                    setTextColor(Color.parseColor("#F87171"))
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnClickListener { stopSelf() }
                }
                addView(closeBtn)
            }
            setupDragBehavior(header, null, dp, expandOnTap = false)
            addView(header)

            // Flexible scrollable body inside resizable height
            val scrollBody = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
            }
            val bodyContent = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }

            bodyContent.addView(
                statusBadge,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * dp).toInt()
                }
            )

            bodyContent.addView(
                confirmBox,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (6 * dp).toInt()
                }
            )

            bodyContent.addView(
                outputPreview,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (7 * dp).toInt()
                }
            )

            bodyContent.addView(
                inputField,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (7 * dp).toInt()
                }
            )

            val actionRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val runBtn = makePillButton("Run", "#0EA5E9", dp) {
                    val cmd = inputField.text?.toString()?.trim().orEmpty()
                    if (cmd.isNotEmpty()) {
                        inputField.setText("")
                        hideKeyboard(inputField)
                        dispatchAgentCommand(cmd, collapseAfterLaunch = true)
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
                pauseResumeButton = pauseBtn
                val stopBtn = makePillButton("STOP", "#DC2626", dp) {
                    (application as? DaiApplication)?.container?.orchestrator?.cancelTask(emergency = true)
                }
                addView(runBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (5 * dp).toInt() })
                addView(pauseBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (5 * dp).toInt() })
                addView(stopBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            bodyContent.addView(actionRow)

            // Orb Appearance Bar: Brightness Slider + Show/Hide Logo Toggle
            val orbAppearanceCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((10 * dp).toInt(), (7 * dp).toInt(), (10 * dp).toInt(), (7 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#11192A"))
                    cornerRadius = 12 * dp
                    setStroke((1 * dp).toInt(), Color.parseColor("#1E293B"))
                }

                val topRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val label = TextView(context).apply {
                        text = "Orb Brightness: ${(currentLogoAlpha * 100f).roundToInt()}%"
                        setTextColor(Color.parseColor("#CBD5E1"))
                        textSize = 11f
                        typeface = bodyTypeface ?: typeface
                    }
                    logoAlphaLabelView = label
                    addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                    val toggleBtn = makePillButton(
                        label = if (currentLogoVisible) "Hide Logo" else "Show Logo",
                        hexColor = "#1E293B",
                        dp = dp
                    ) {
                        val next = !currentLogoVisible
                        currentLogoVisible = next
                        applyCompactLogoAppearance()
                        scope.launch {
                            (application as? DaiApplication)?.container?.preferencesStore?.setOverlayLogoVisible(next)
                        }
                    }
                    toggleBtn.minHeight = (32 * dp).toInt()
                    toggleBtn.minimumHeight = (32 * dp).toInt()
                    toggleBtn.textSize = 10.5f
                    toggleBtn.setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
                    logoVisibilityToggleBtn = toggleBtn
                    addView(toggleBtn)
                }
                addView(topRow)

                val seekBar = SeekBar(context).apply {
                    max = 90 // Maps 0..90 -> 0.10f..1.00f
                    progress = ((currentLogoAlpha * 100f).roundToInt() - 10).coerceIn(0, 90)
                    progressTintList = ColorStateList.valueOf(Color.parseColor("#38BDF8"))
                    thumbTintList = ColorStateList.valueOf(Color.parseColor("#38BDF8"))
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                            if (fromUser) {
                                val nextAlpha = ((value + 10).coerceIn(10, 100)) / 100f
                                currentLogoAlpha = nextAlpha
                                applyCompactLogoAppearance()
                            }
                        }

                        override fun onStartTrackingTouch(sb: SeekBar?) {
                            isUserDraggingResizeOrSlider = true
                        }

                        override fun onStopTrackingTouch(sb: SeekBar?) {
                            isUserDraggingResizeOrSlider = false
                            val savedAlpha = currentLogoAlpha
                            scope.launch {
                                (application as? DaiApplication)?.container?.preferencesStore?.setOverlayLogoAlpha(savedAlpha)
                            }
                        }
                    })
                }
                logoAlphaSeekBar = seekBar
                addView(seekBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (2 * dp).toInt()
                })
            }
            bodyContent.addView(
                orbAppearanceCard,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (7 * dp).toInt()
                }
            )

            val aiToolsHint = TextView(context).apply {
                text = "All 40 Android & Browser tools are operated autonomously by D.A.I."
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 10.5f
                typeface = bodyTypeface ?: typeface
            }
            bodyContent.addView(
                aiToolsHint,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (7 * dp).toInt()
                }
            )

            // AI Autonomous Shortcut Row (no manual tool buttons)
            val shortcutRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val autoBtn = makePillButton("Auto Assist", "#0F4C81", dp) {
                    dispatchAgentCommand(
                        "Inspect the current active screen, understand what the user is viewing, and autonomously choose and execute the best Android, browser, translation, or memory tools to help.",
                        collapseAfterLaunch = true
                    )
                }
                val openAppBtn = makePillButton("Open App", "#1E293B", dp) {
                    setExpanded(false)
                    startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                addView(autoBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply { marginEnd = (6 * dp).toInt() })
                addView(openAppBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            bodyContent.addView(
                shortcutRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (6 * dp).toInt()
                }
            )

            scrollBody.addView(bodyContent)
            addView(scrollBody, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

            // Bottom Resizable Window Footer with Corner Grip
            val footerBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val hint = TextView(context).apply {
                    text = "${(panelWidth / dp).roundToInt()}×${(panelHeight / dp).roundToInt()}dp"
                    setTextColor(Color.parseColor("#64748B"))
                    textSize = 10f
                    typeface = monoTypeface ?: typeface
                }
                resizeSizeHintView = hint
                addView(hint, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                val resizeHandle = TextView(context).apply {
                    text = "◢"
                    textSize = 14f
                    setTextColor(Color.parseColor("#38BDF8"))
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    minWidth = (44 * dp).toInt()
                    minHeight = (30 * dp).toInt()
                    setPadding((8 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt(), 0)
                }
                setupResizeBehavior(resizeHandle, this@apply, dp)
                addView(resizeHandle)
            }
            addView(
                footerBar,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (4 * dp).toInt()
                }
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupResizeBehavior(handle: View, targetPanel: LinearLayout, dp: Float) {
        var startW = 0
        var startH = 0
        var downX = 0f
        var downY = 0f

        handle.setOnTouchListener { _, event ->
            val bounds = getSafeBounds()
            val minW = (230 * dp).toInt()
            val maxW = (bounds.usableWidth * 0.96f).toInt().coerceAtLeast(minW)
            val minH = (240 * dp).toInt()
            val maxH = (bounds.usableHeight * 0.88f).toInt().coerceAtLeast(minH)

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isUserDraggingResizeOrSlider = true
                    val lp = targetPanel.layoutParams
                    startW = lp?.width?.takeIf { it > 0 } ?: targetPanel.width
                    startH = lp?.height?.takeIf { it > 0 } ?: targetPanel.height
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val newW = (startW + (event.rawX - downX)).toInt().coerceIn(minW, maxW)
                    val newH = (startH + (event.rawY - downY)).toInt().coerceIn(minH, maxH)
                    targetPanel.layoutParams = FrameLayout.LayoutParams(newW, newH)
                    currentWidthDp = (newW / dp).roundToInt()
                    currentHeightDp = (newH / dp).roundToInt()
                    resizeSizeHintView?.text = "${currentWidthDp}×${currentHeightDp}dp"
                    safeUpdateViewLayout(rootContainer, layoutParams)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isUserDraggingResizeOrSlider = false
                    val saveW = currentWidthDp
                    val saveH = currentHeightDp
                    clampAndUpdatePosition(persistPosition = true)
                    scope.launch {
                        (application as? DaiApplication)?.container?.preferencesStore?.saveOverlaySize(saveW, saveH)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun dispatchAgentCommand(instruction: String, collapseAfterLaunch: Boolean) {
        if (collapseAfterLaunch) {
            setExpanded(false)
        }
        scope.launch {
            delay(140)
            (application as? DaiApplication)?.container?.orchestrator?.startInstruction(instruction)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makePillButton(label: String, hexColor: String, dp: Float, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11.5f
            setTextColor(Color.WHITE)
            setTypeface(bodyTypeface ?: typeface, Typeface.BOLD)
            isAllCaps = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            minHeight = (38 * dp).toInt()
            minimumHeight = (38 * dp).toInt()
            elevation = 3 * dp
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hexColor))
                cornerRadius = 19 * dp
                setStroke((1 * dp).toInt(), Color.parseColor("#33FFFFFF"))
            }
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            setOnTouchListener { v, ev ->
                if (!reducedMotion) {
                    when (ev.action) {
                        MotionEvent.ACTION_DOWN -> {
                            v.animate().cancel()
                            v.animate()
                                .scaleX(0.925f)
                                .scaleY(0.925f)
                                .setDuration(75L)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.animate().cancel()
                            v.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(290L)
                                .setInterpolator(
                                    IosSpringInterpolator(
                                        dampingRatio = DaiMotion.PRESS_DAMPING,
                                        stiffness = DaiMotion.PRESS_STIFFNESS,
                                        durationSeconds = 0.29f
                                    )
                                )
                                .start()
                        }
                    }
                }
                false
            }
            setOnClickListener { onClick() }
        }
    }

    private fun hideKeyboard(view: View?) {
        view ?: return
        runCatching {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
        }
    }

    private fun setExpanded(expanded: Boolean) {
        val incoming = if (expanded) expandedContainer else compactContainer
        val outgoing = if (expanded) compactContainer else expandedContainer
        if (this.isExpanded == expanded && incoming?.visibility == View.VISIBLE) return
        this.isExpanded = expanded
        if (!expanded) {
            hideKeyboard(commandInputView)
        } else {
            applyExpandedWindowSize()
        }

        orbAnimatorSet?.cancel()
        orbAnimatorSet = null
        outgoing?.animate()?.cancel()
        outgoing?.visibility = View.GONE

        if (incoming != null) {
            incoming.animate().cancel()
            val targetAlpha = if (expanded) 1f else {
                if (currentLogoVisible) currentLogoAlpha.coerceIn(0.10f, 1.0f)
                else minOf(currentLogoAlpha, 0.28f).coerceAtLeast(0.10f)
            }
            if (reducedMotion) {
                incoming.alpha = targetAlpha
                incoming.scaleX = 1f
                incoming.scaleY = 1f
                incoming.translationY = 0f
                incoming.visibility = View.VISIBLE
            } else {
                val dp = resources.displayMetrics.density
                val springInterp = IosSpringInterpolator(
                    dampingRatio = if (expanded) DaiMotion.PANEL_ENTER_DAMPING else DaiMotion.DOCK_DAMPING,
                    stiffness = if (expanded) DaiMotion.PANEL_ENTER_STIFFNESS else DaiMotion.DOCK_STIFFNESS,
                    durationSeconds = 0.40f
                )
                incoming.alpha = 0f
                incoming.scaleX = if (expanded) 0.86f else 0.88f
                incoming.scaleY = if (expanded) 0.86f else 0.88f
                incoming.translationY = (if (expanded) 14f else -8f) * dp
                incoming.visibility = View.VISIBLE
                orbAnimatorSet = AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(incoming, View.SCALE_X, 1f).apply {
                            duration = 400L
                            interpolator = springInterp
                        },
                        ObjectAnimator.ofFloat(incoming, View.SCALE_Y, 1f).apply {
                            duration = 400L
                            interpolator = springInterp
                        },
                        ObjectAnimator.ofFloat(incoming, View.TRANSLATION_Y, 0f).apply {
                            duration = 400L
                            interpolator = springInterp
                        },
                        ObjectAnimator.ofFloat(incoming, View.ALPHA, targetAlpha).apply {
                            duration = 140L
                            interpolator = DecelerateInterpolator()
                        }
                    )
                    start()
                }
            }
        }

        val params = layoutParams ?: return
        params.flags = if (expanded) {
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        safeUpdateViewLayout(rootContainer, params)
        rootContainer?.post { clampAndUpdatePosition(persistPosition = false) }
    }

    private fun setPassThroughHidden(hidden: Boolean) {
        val container = rootContainer ?: return
        val params = layoutParams ?: return
        if (hidden) {
            container.alpha = 0f
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            container.alpha = 1f
            params.flags = if (isExpanded) {
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            }
        }
        safeUpdateViewLayout(container, params)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragBehavior(
        view: View,
        providedParams: WindowManager.LayoutParams?,
        dp: Float,
        expandOnTap: Boolean
    ) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false
        val touchSlopPx = (6 * dp).toInt().coerceAtLeast(6)

        view.setOnTouchListener { v, event ->
            val params = providedParams ?: layoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    edgeSnapAnimator?.cancel()
                    if (expandOnTap && !reducedMotion) {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(0.925f)
                            .scaleY(0.925f)
                            .setDuration(75L)
                            .setInterpolator(DecelerateInterpolator())
                            .start()
                    }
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
                    if (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx) dragging = true
                    val bounds = getSafeBounds()
                    val viewW = (rootContainer?.width ?: (100 * dp).toInt()).coerceAtLeast(1)
                    val viewH = (rootContainer?.height ?: (50 * dp).toInt()).coerceAtLeast(1)
                    val maxX = (bounds.maxX - viewW).coerceAtLeast(bounds.minX)
                    val maxY = (bounds.maxY - viewH).coerceAtLeast(bounds.minY)
                    params.x = (initialX + dx).coerceIn(bounds.minX, maxX)
                    params.y = (initialY + dy).coerceIn(bounds.minY, maxY)
                    safeUpdateViewLayout(rootContainer, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (expandOnTap && !reducedMotion) {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(290L)
                            .setInterpolator(
                                IosSpringInterpolator(
                                    dampingRatio = DaiMotion.PRESS_DAMPING,
                                    stiffness = DaiMotion.PRESS_STIFFNESS,
                                    durationSeconds = 0.29f
                                )
                            )
                            .start()
                    }
                    if (!dragging) {
                        if (expandOnTap) setExpanded(true)
                    } else if (expandOnTap && !isExpanded) {
                        snapToNearestEdge(params, dp)
                    } else {
                        clampAndUpdatePosition(persistPosition = true)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (expandOnTap && !reducedMotion) {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(290L)
                            .setInterpolator(
                                IosSpringInterpolator(
                                    dampingRatio = DaiMotion.PRESS_DAMPING,
                                    stiffness = DaiMotion.PRESS_STIFFNESS,
                                    durationSeconds = 0.29f
                                )
                            )
                            .start()
                    }
                    false
                }
                else -> false
            }
        }
    }

    private fun clampAndUpdatePosition(persistPosition: Boolean) {
        val params = layoutParams ?: return
        val container = rootContainer ?: return
        val dp = resources.displayMetrics.density
        val bounds = getSafeBounds()
        val margin = (8 * dp).toInt()
        val viewW = container.width.takeIf { it > 0 } ?: (if (isExpanded) computeExpandedWidthPx(bounds, dp) else (84 * dp).toInt())
        val viewH = container.height.takeIf { it > 0 } ?: (if (isExpanded) computeExpandedHeightPx(bounds, dp) else (46 * dp).toInt())

        val minX = bounds.minX + margin
        val maxX = (bounds.maxX - viewW - margin).coerceAtLeast(minX)
        val minY = bounds.minY + margin
        val maxY = (bounds.maxY - viewH - margin).coerceAtLeast(minY)

        params.x = params.x.coerceIn(minX, maxX)
        params.y = params.y.coerceIn(minY, maxY)
        safeUpdateViewLayout(container, params)

        if (persistPosition) {
            scope.launch {
                (application as? DaiApplication)?.container?.preferencesStore?.saveOverlayPosition(params.x, params.y)
            }
        }
    }

    private fun snapToNearestEdge(params: WindowManager.LayoutParams, dp: Float) {
        val bounds = getSafeBounds()
        val viewWidth = compactContainer?.width?.takeIf { it > 0 } ?: (80 * dp).toInt()
        val margin = (10 * dp).toInt()
        val minX = bounds.minX + margin
        val maxX = (bounds.maxX - viewWidth - margin).coerceAtLeast(minX)
        val center = params.x + viewWidth / 2
        val midScreen = (bounds.minX + bounds.maxX) / 2
        val targetX = if (center < midScreen) minX else maxX

        edgeSnapAnimator?.cancel()
        if (reducedMotion) {
            params.x = targetX
            safeUpdateViewLayout(rootContainer, params)
        } else {
            edgeSnapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
                duration = 420L
                interpolator = IosSpringInterpolator(
                    dampingRatio = DaiMotion.DOCK_DAMPING,
                    stiffness = DaiMotion.DOCK_STIFFNESS,
                    durationSeconds = 0.42f
                )
                addUpdateListener { anim ->
                    params.x = anim.animatedValue as Int
                    safeUpdateViewLayout(rootContainer, params)
                }
            }.also { it.start() }
        }

        scope.launch {
            (application as? DaiApplication)?.container?.preferencesStore?.saveOverlayPosition(targetX, params.y)
        }
    }

    private fun animateConfirmationVisibility(show: Boolean) {
        val card = confirmationCard ?: return
        if (isConfirmationVisible == show && card.visibility == (if (show) View.VISIBLE else View.GONE)) return
        isConfirmationVisible = show
        confirmAnimatorSet?.cancel()
        confirmAnimatorSet = null

        if (reducedMotion) {
            card.alpha = 1f
            card.scaleX = 1f
            card.scaleY = 1f
            card.translationY = 0f
            card.visibility = if (show) View.VISIBLE else View.GONE
            return
        }

        val dp = resources.displayMetrics.density
        if (show) {
            val springInterp = IosSpringInterpolator(
                dampingRatio = DaiMotion.PANEL_ENTER_DAMPING,
                stiffness = DaiMotion.PANEL_ENTER_STIFFNESS,
                durationSeconds = 0.36f
            )
            card.alpha = 0f
            card.scaleX = 0.90f
            card.scaleY = 0.90f
            card.translationY = -8f * dp
            card.visibility = View.VISIBLE
            confirmAnimatorSet = AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(card, View.SCALE_X, 1f).apply { duration = 360L; interpolator = springInterp },
                    ObjectAnimator.ofFloat(card, View.SCALE_Y, 1f).apply { duration = 360L; interpolator = springInterp },
                    ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, 0f).apply { duration = 360L; interpolator = springInterp },
                    ObjectAnimator.ofFloat(card, View.ALPHA, 1f).apply { duration = 140L; interpolator = DecelerateInterpolator() }
                )
                start()
            }
        } else {
            val exitInterp = IosSpringInterpolator(
                dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                stiffness = DaiMotion.PANEL_EXIT_STIFFNESS,
                durationSeconds = 0.22f
            )
            confirmAnimatorSet = AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(card, View.SCALE_X, 0.94f).apply { duration = 220L; interpolator = exitInterp },
                    ObjectAnimator.ofFloat(card, View.SCALE_Y, 0.94f).apply { duration = 220L; interpolator = exitInterp },
                    ObjectAnimator.ofFloat(card, View.ALPHA, 0f).apply { duration = 140L; interpolator = DecelerateInterpolator() }
                )
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (!isConfirmationVisible) {
                            card.visibility = View.GONE
                        }
                    }
                })
                start()
            }
        }
    }

    private fun observeAgentStatus() {
        val orchestrator = (application as? DaiApplication)?.container?.orchestrator ?: return
        scope.launch {
            orchestrator.state.collect { agentState ->
                val task = agentState.activeTask
                val dotColor = when (task?.status) {
                    TaskStatus.EXECUTING, TaskStatus.OBSERVING, TaskStatus.PLANNING -> "#10B981"
                    TaskStatus.AWAITING_CONFIRMATION, TaskStatus.PAUSED -> "#F59E0B"
                    TaskStatus.FAILED, TaskStatus.CANCELLED -> "#EF4444"
                    else -> "#38BDF8"
                }
                (compactDotView?.background as? GradientDrawable)?.setColor(Color.parseColor(dotColor))
                if (dotColor != lastDotColorHex) {
                    lastDotColorHex = dotColor
                    if (!reducedMotion) {
                        compactDotView?.let { dot ->
                            dot.animate().cancel()
                            dot.scaleX = 1.32f
                            dot.scaleY = 1.32f
                            dot.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(280L)
                                .setInterpolator(
                                    IosSpringInterpolator(
                                        dampingRatio = DaiMotion.PRESS_DAMPING,
                                        stiffness = DaiMotion.PRESS_STIFFNESS,
                                        durationSeconds = 0.28f
                                    )
                                )
                                .start()
                        }
                    }
                }

                val text = if (task == null) {
                    "Idle • ${agentState.activeProviderLabel}"
                } else {
                    val activeTitle = task.planSteps.getOrNull(task.currentStepIndex)?.title?.take(22) ?: ""
                    "${task.status.name} • ${task.currentStepIndex + 1}/${task.planSteps.size.coerceAtLeast(1)} $activeTitle".trim()
                }
                statusBadgeView?.text = text
                pauseResumeButton?.text = if (task?.status == TaskStatus.PAUSED) "Resume" else "Pause"

                val pendingStep = agentState.pendingConfirmationStep
                if (task?.status == TaskStatus.AWAITING_CONFIRMATION && pendingStep != null) {
                    confirmationTitleView?.text = "Confirm: ${pendingStep.title} (${pendingStep.target})"
                    animateConfirmationVisibility(true)
                    if (!isExpanded) setExpanded(true)
                } else {
                    animateConfirmationVisibility(false)
                }

                val summaryText = agentState.latestOutput.ifBlank {
                    val lastStep = task?.planSteps?.lastOrNull { it.evidence.isNotBlank() }
                    lastStep?.let { "${it.title}: ${it.evidence}" }
                        ?: agentState.latestObservation?.let { obs ->
                            "Screen: ${obs.packageName.ifBlank { "active" }} • ${obs.visibleItems.size} nodes"
                        }
                        ?: "AI selects and executes all Android & Browser tools automatically from your goal."
                }
                outputPreviewView?.text = summaryText
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_LOGO = "com.example.dai.TOGGLE_ORB_LOGO"

        @Volatile
        private var instance: FloatingOverlayService? = null

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        suspend fun <T> withOverlayPassThrough(block: suspend () -> T): T {
            val svc = instance ?: return block()
            withContext(Dispatchers.Main.immediate) {
                svc.setPassThroughHidden(true)
            }
            delay(85L)
            return try {
                block()
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    svc.setPassThroughHidden(false)
                }
            }
        }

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
