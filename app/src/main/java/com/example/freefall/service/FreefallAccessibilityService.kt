package com.example.freefall.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.freefall.core.ElementNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Real Android AccessibilityService powering Freefall Background & Drive modes.
 * Automatically excludes isPassword fields from inspected element tables and execution.
 */
class FreefallAccessibilityService : AccessibilityService() {

    private var serviceScope: CoroutineScope? = null
    private var bubbleJob: Job? = null
    private var bubbleOverlay: FloatingBubbleOverlay? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true

        serviceScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope
        val overlay = FloatingBubbleOverlay(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        bubbleOverlay = overlay
        bubbleJob = scope.launch {
            LiveBubbleBus.state.collect { state ->
                overlay.showOrUpdate(state)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.let { pkg ->
            if (pkg.isNotBlank()) _activePackageName.value = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        instanceRef = null
        bubbleJob?.cancel()
        bubbleJob = null
        bubbleOverlay?.hide()
        bubbleOverlay = null
        serviceScope?.cancel()
        serviceScope = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        bubbleJob?.cancel()
        bubbleOverlay?.hide()
        bubbleOverlay = null
        serviceScope?.cancel()
        serviceScope = null
        super.onDestroy()
    }

    fun inspectScreenElements(): List<ElementNode> {
        val root = rootInActiveWindow ?: return emptyList()
        val displayMetrics = resources.displayMetrics
        val screenW = displayMetrics.widthPixels.coerceAtLeast(1).toFloat()
        val screenH = displayMetrics.heightPixels.coerceAtLeast(1).toFloat()

        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val results = mutableListOf<ElementNode>()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || results.size >= 45) return
            if (!node.isVisibleToUser) return

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val hasSize = rect.width() > 4 && rect.height() > 4
            val labelText = node.text?.toString()
                ?: node.contentDescription?.toString()
                ?: node.hintText?.toString()
                ?: ""

            val interesting = hasSize && (
                node.isClickable ||
                    node.isEditable ||
                    node.isScrollable ||
                    (labelText.isNotBlank() && node.childCount == 0)
                )

            if (interesting) {
                val id = results.size + 1
                nodes.add(node)
                val roleName = node.className?.toString()?.substringAfterLast('.') ?: "View"
                results.add(
                    ElementNode(
                        id = id,
                        role = roleName,
                        label = if (node.isPassword) "" else labelText.take(80),
                        textValue = if (node.isPassword) "" else (node.text?.toString().orEmpty().take(80)),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        isPassword = node.isPassword,
                        enabled = node.isEnabled,
                        boundsLeft = (rect.left / screenW).coerceIn(0f, 1f),
                        boundsTop = (rect.top / screenH).coerceIn(0f, 1f),
                        boundsRight = (rect.right / screenW).coerceIn(0f, 1f),
                        boundsBottom = (rect.bottom / screenH).coerceIn(0f, 1f)
                    )
                )
            }

            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }

        walk(root, 0)
        cachedNodes = nodes
        return results
    }

    fun clickElement(elementId: Int): Boolean {
        val node = cachedNodes.getOrNull(elementId - 1) ?: return false
        if (node.isPassword) return false
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true

        val rect = Rect()
        node.getBoundsInScreen(rect)
        return tapCoordinates(rect.centerX().toFloat(), rect.centerY().toFloat())
    }

    fun typeInElement(elementId: Int, text: String): Boolean {
        val node = cachedNodes.getOrNull(elementId - 1) ?: return false
        if (node.isPassword) return false
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scrollDirection(scrollDown: Boolean): Boolean {
        val dm = resources.displayMetrics
        val cx = dm.widthPixels * 0.5f
        val startY = if (scrollDown) dm.heightPixels * 0.7f else dm.heightPixels * 0.3f
        val endY = if (scrollDown) dm.heightPixels * 0.3f else dm.heightPixels * 0.7f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun tapNormalized(nx: Float, ny: Float): Boolean {
        val dm = resources.displayMetrics
        return tapCoordinates(nx * dm.widthPixels, ny * dm.heightPixels)
    }

    fun tapCoordinates(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun performSystemAction(actionKey: String): Boolean = when (actionKey) {
        "android_back" -> performGlobalAction(GLOBAL_ACTION_BACK)
        "android_home" -> performGlobalAction(GLOBAL_ACTION_HOME)
        "android_recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        else -> false
    }

    companion object {
        private var instanceRef: WeakReference<FreefallAccessibilityService>? = null
        private var cachedNodes: List<AccessibilityNodeInfo> = emptyList()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackageName = MutableStateFlow("")
        val activePackageName: StateFlow<String> = _activePackageName.asStateFlow()

        fun current(): FreefallAccessibilityService? = instanceRef?.get()
    }
}
