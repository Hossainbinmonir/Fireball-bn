package com.example.freefall.service

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.freefall.MainActivity
import com.example.freefall.R
import kotlin.math.abs

/**
 * Pure Android View floating Skydive bubble & expandable HUD card.
 * Uses native Views + ValueAnimator instead of ComposeView inside Services so it never hits
 * ViewTreeLifecycleOwner crashes across OEM skins (ColorOS, MIUI, OneUI, Pixel).
 */
class FloatingBubbleOverlay(
    private val context: Context,
    private val windowType: Int
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var rootContainer: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var pulseRingView: View? = null
    private var orbCircleView: FrameLayout? = null
    private var orbIconView: ImageView? = null
    private var expandedCard: LinearLayout? = null
    private var headerTitleView: TextView? = null
    private var statusBadgeView: TextView? = null
    private var detailTextView: TextView? = null
    private var primaryActionBtn: TextView? = null
    private var openAppBtn: TextView? = null
    private var stopLiveBtn: TextView? = null

    private var pulseAnimator: ObjectAnimator? = null
    private var isAttached = false
    private var isExpanded = false
    private var currentState = LiveBubbleState()

    fun showOrUpdate(state: LiveBubbleState) {
        mainHandler.post {
            if (!state.visible) {
                hideNow()
                return@post
            }
            currentState = state
            if (!isAttached) {
                attachNow()
            }
            applyStateToViews(state)
        }
    }

    fun hide() {
        mainHandler.post { hideNow() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachNow() {
        if (isAttached) return
        val dm = context.resources.displayMetrics
        val marginPx = dp(12)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        // 1. Floating Orb (68dp outer with 54dp core circle + pulsing halo)
        val orbWrap = FrameLayout(context).apply {
            val size = dp(68)
            layoutParams = LinearLayout.LayoutParams(size, size)
        }

        val ring = View(context).apply {
            val s = dp(64)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.parseColor("#38BDF8"))
            }
            alpha = 0.55f
        }
        pulseRingView = ring
        orbWrap.addView(ring)

        val circle = FrameLayout(context).apply {
            val s = dp(54)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER)
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0284C7"))
                setStroke(dp(2), Color.parseColor("#E0F2FE"))
            }
        }
        orbCircleView = circle

        val icon = ImageView(context).apply {
            val s = dp(26)
            layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER)
            setImageResource(R.drawable.ic_bubble_mic)
        }
        orbIconView = icon
        circle.addView(icon)
        orbWrap.addView(circle)
        root.addView(orbWrap)

        // 2. Expandable Skydive Control Pill Card
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val cardW = dp(244)
            layoutParams = LinearLayout.LayoutParams(cardW, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            elevation = dp(12).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F00F172A"))
                setStroke(dp(1), Color.parseColor("#38BDF8"))
            }
            visibility = if (isExpanded) View.VISIBLE else View.GONE
        }
        expandedCard = card

        // Header row inside expanded card
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val titleTv = TextView(context).apply {
            text = "ফ্রিফল লাইভ"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitleView = titleTv
        headerRow.addView(titleTv)

        val badgeTv = TextView(context).apply {
            text = "শুনছি"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#0284C7"))
            }
        }
        statusBadgeView = badgeTv
        headerRow.addView(badgeTv)
        card.addView(headerRow)

        // Transcript / reply preview text
        val detailTv = TextView(context).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }
        detailTextView = detailTv
        card.addView(detailTv)

        // Action buttons row
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }

        val primaryBtn = makePillButton("#0284C7") {
            LiveBubbleBus.onBubblePrimaryAction?.invoke()
        }
        primaryActionBtn = primaryBtn
        btnRow.addView(
            primaryBtn,
            LinearLayout.LayoutParams(0, dp(42), 1.15f).apply { marginEnd = dp(6) }
        )

        val appBtn = makePillButton("#334155") {
            val cb = LiveBubbleBus.onOpenApp
            if (cb != null) {
                cb.invoke()
            } else {
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                    )
                }
            }
            setExpanded(false)
        }
        openAppBtn = appBtn
        btnRow.addView(
            appBtn,
            LinearLayout.LayoutParams(0, dp(42), 0.9f).apply { marginEnd = dp(6) }
        )

        val stopBtn = makePillButton("#DC2626") {
            LiveBubbleBus.onStopLive?.invoke()
        }
        stopLiveBtn = stopBtn
        btnRow.addView(
            stopBtn,
            LinearLayout.LayoutParams(0, dp(42), 0.9f)
        )

        card.addView(btnRow)
        root.addView(card)

        // Drag + tap listener on the orb
        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false

        orbWrap.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    if (moved) {
                        val maxW = (dm.widthPixels - root.width.coerceAtLeast(dp(68)) - marginPx).coerceAtLeast(0)
                        val maxH = (dm.heightPixels - root.height.coerceAtLeast(dp(68)) - dp(48)).coerceAtLeast(0)
                        params.x = (startX + dx).coerceIn(marginPx, maxW)
                        params.y = (startY + dy).coerceIn(dp(24), maxH)
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        setExpanded(!isExpanded)
                    } else {
                        val rootW = root.width.coerceAtLeast(dp(68))
                        val centerX = params.x + rootW / 2
                        params.x = if (centerX < dm.widthPixels / 2) {
                            marginPx
                        } else {
                            (dm.widthPixels - rootW - marginPx).coerceAtLeast(marginPx)
                        }
                        syncGravityToEdge(params.x, dm.widthPixels)
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }
                else -> false
            }
        }

        val resolvedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            windowType
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            resolvedType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - dp(80)).coerceAtLeast(marginPx)
            y = (dm.heightPixels / 3).coerceAtLeast(dp(80))
        }

        try {
            windowManager.addView(root, params)
            rootContainer = root
            layoutParams = params
            isAttached = true
        } catch (_: Exception) {
            isAttached = false
            rootContainer = null
            layoutParams = null
        }
    }

    private fun makePillButton(hexBg: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(8), dp(6))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor(hexBg))
            }
            setOnClickListener { onClick() }
        }

    private fun setExpanded(expand: Boolean) {
        isExpanded = expand
        expandedCard?.visibility = if (expand) View.VISIBLE else View.GONE
        val root = rootContainer ?: return
        val params = layoutParams ?: return
        val dm = context.resources.displayMetrics
        val marginPx = dp(12)
        root.post {
            val w = root.width.coerceAtLeast(if (expand) dp(244) else dp(68))
            val h = root.height.coerceAtLeast(dp(68))
            val onRightHalf = params.x + dp(34) > dm.widthPixels / 2
            params.x = if (onRightHalf) {
                (dm.widthPixels - w - marginPx).coerceAtLeast(marginPx)
            } else {
                marginPx
            }
            params.y = params.y.coerceIn(dp(24), (dm.heightPixels - h - dp(36)).coerceAtLeast(dp(24)))
            syncGravityToEdge(params.x, dm.widthPixels)
            runCatching { windowManager.updateViewLayout(root, params) }
        }
    }

    private fun syncGravityToEdge(x: Int, screenW: Int) {
        rootContainer?.gravity = if (x < screenW / 3) Gravity.START else Gravity.END
    }

    private fun applyStateToViews(state: LiveBubbleState) {
        val bn = state.isBengali
        headerTitleView?.text = if (bn) "ফ্রিফল স্কাইডাইভ" else "Freefall Skydive"
        openAppBtn?.text = if (bn) "অ্যাপ" else "Open"
        stopLiveBtn?.text = if (bn) "বন্ধ" else "Stop"

        val (accentHex, iconRes, defaultBadge, primaryBtnLabel) = when (state.phase) {
            LiveBubblePhase.LISTENING -> Quad(
                "#0284C7",
                R.drawable.ic_bubble_mic,
                if (bn) "শুনছি…" else "Listening…",
                if (bn) "শুনছে" else "Mic On"
            )
            LiveBubblePhase.SPEAKING -> Quad(
                "#16A34A",
                R.drawable.ic_bubble_speaker,
                if (bn) "বলছি…" else "Speaking…",
                if (bn) "বলুন" else "Interrupt"
            )
            LiveBubblePhase.THINKING -> Quad(
                "#7C3AED",
                R.drawable.ic_bubble_wave,
                if (bn) "ভাবছি…" else "Thinking…",
                if (bn) "অপেক্ষা" else "Wait"
            )
            LiveBubblePhase.WORKING -> Quad(
                "#D97706",
                R.drawable.ic_bubble_wave,
                if (bn) "কাজ করছি" else "Acting",
                if (bn) "চলছে" else "Working"
            )
            LiveBubblePhase.PAUSED -> Quad(
                "#475569",
                R.drawable.ic_bubble_mic,
                if (bn) "বিরতি" else "Paused",
                if (bn) "কথা বলুন" else "Speak"
            )
            LiveBubblePhase.ERROR -> Quad(
                "#DC2626",
                R.drawable.ic_bubble_mic,
                if (bn) "ত্রুটি" else "Error",
                if (bn) "আবার" else "Retry"
            )
            LiveBubblePhase.HIDDEN -> Quad("#0284C7", R.drawable.ic_bubble_mic, "", "")
        }

        val accentColor = Color.parseColor(accentHex)
        (orbCircleView?.background as? GradientDrawable)?.setColor(accentColor)
        (pulseRingView?.background as? GradientDrawable)?.setStroke(dp(3), accentColor)
        (expandedCard?.background as? GradientDrawable)?.setStroke(dp(1), accentColor)
        (statusBadgeView?.background as? GradientDrawable)?.setColor(accentColor)

        orbIconView?.setImageResource(iconRes)
        statusBadgeView?.text = state.statusLabel.ifBlank { defaultBadge }
        primaryActionBtn?.text = primaryBtnLabel

        val detail = state.detailText.trim().ifBlank {
            when (state.phase) {
                LiveBubblePhase.LISTENING -> if (bn) "কথা বলুন—যেমন \"নিচে স্ক্রল করো\" বা \"YouTube খোলো\"" else "Speak naturally — e.g. \"Scroll down\""
                LiveBubblePhase.SPEAKING -> if (bn) "উত্তর চলছে; কথা থামাতে ট্যাপ করুন" else "Replying aloud; tap to interrupt"
                LiveBubblePhase.PAUSED -> if (bn) "আবার কথা শুনতে \"কথা বলুন\" চাপুন" else "Tap Speak to resume listening"
                else -> if (bn) "কমান্ড প্রসেস হচ্ছে…" else "Processing command…"
            }
        }
        detailTextView?.text = detail

        val shouldPulse = state.phase == LiveBubblePhase.LISTENING ||
            state.phase == LiveBubblePhase.SPEAKING ||
            state.phase == LiveBubblePhase.WORKING ||
            state.phase == LiveBubblePhase.THINKING
        updatePulseAnimation(shouldPulse)
    }

    private fun updatePulseAnimation(active: Boolean) {
        val ring = pulseRingView ?: return
        if (!active) {
            pulseAnimator?.cancel()
            pulseAnimator = null
            ring.scaleX = 1f
            ring.scaleY = 1f
            ring.alpha = 0.25f
            return
        }
        if (pulseAnimator?.isRunning == true) return
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 0.92f, 1.14f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.92f, 1.14f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.85f, 0.20f)
        ).apply {
            duration = 900L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun hideNow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        val root = rootContainer
        if (isAttached && root != null) {
            runCatching { windowManager.removeViewImmediate(root) }
        }
        isAttached = false
        isExpanded = false
        rootContainer = null
        layoutParams = null
        pulseRingView = null
        orbCircleView = null
        orbIconView = null
        expandedCard = null
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private data class Quad(val hex: String, val icon: Int, val badge: String, val btn: String)
}
