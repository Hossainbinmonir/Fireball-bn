package com.example.freefall.core

/**
 * Onboarding state machine & privacy disclosure contract.
 * Ported from app/Sources/FreefallCore/Onboarding.swift and Disclosure.swift.
 */
enum class OnboardingStep(val title: String, val stepNumber: Int) {
    AGENT("Choose Brain", 1),
    DISCLOSURE("What is Sent", 2),
    PERMISSIONS("Permissions", 3),
    VOICE("Voice & Language", 4),
    PRACTICE("Try It Live", 5)
}

object DisclosureCopy {
    const val HEADER = "Your screen never leaves this device without your choice."

    val sentItems = listOf(
        "Your command text and visible UI element labels (#1, #2…) during a task.",
        "Optional screen context only when asking a question about what is on screen.",
        "Password & PIN fields (isPassword) are automatically stripped before any prompt leaves the device."
    )

    val localItems = listOf(
        "Task history, six-clock timings, memory facts, and per-app notes stay strictly local on device.",
        "Offline Instant commands (scroll, back, home, tap exact label) run in ~1 ms with zero network calls.",
        "API keys for optional third-party providers never leave Android local storage except to that provider."
    )
}
