package com.example.freefall.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LiveBubblePhase {
    HIDDEN,
    LISTENING,
    THINKING,
    WORKING,
    SPEAKING,
    PAUSED,
    ERROR
}

data class LiveBubbleState(
    val visible: Boolean = false,
    val phase: LiveBubblePhase = LiveBubblePhase.HIDDEN,
    val statusLabel: String = "",
    val detailText: String = "",
    val isBengali: Boolean = true
)

/**
 * Process-local state bus connecting FreefallViewModel, FreefallAccessibilityService,
 * and LiveVoiceForegroundService so only one floating Skydive bubble is shown and
 * actions (interrupt/listen, open app, stop live) respond immediately from any screen.
 */
object LiveBubbleBus {
    private val _state = MutableStateFlow(LiveBubbleState())
    val state: StateFlow<LiveBubbleState> = _state.asStateFlow()

    @Volatile
    var onStopLive: (() -> Unit)? = null

    @Volatile
    var onBubblePrimaryAction: (() -> Unit)? = null

    @Volatile
    var onOpenApp: (() -> Unit)? = null

    fun update(transform: (LiveBubbleState) -> LiveBubbleState) {
        _state.update(transform)
    }

    fun hide() {
        _state.value = LiveBubbleState()
    }
}
