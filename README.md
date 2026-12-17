# Freefall for Android

Native Kotlin + Jetpack Compose port of **Freefall** (`Hossainbinmonir/freefall`), a cautious voice- and text-driven screen companion designed around visible safety controls, fast deterministic execution, and strictly local privacy.

## Features Ported

- **Four Execution Modes (`Dry-run`, `Background`, `Drive`, `Guide`)**:
  - **Dry-run**: Plans and logs steps without touching controls.
  - **Background / Drive**: Executes element actions (`press #N`, `type #N "..."`, `scroll`, `open "..."`, `press android_back / android_home`) via `FreefallAccessibilityService` across Android apps or inside the built-in interactive **Practice Sandbox**.
  - **Guide**: Draws non-destructive Ink highlights (`point`, `circle`, `arrow`, `highlight`, `box`) over UI element bounds using `InkOverlayCanvas`.
- **Two-Tier Command & Planning Architecture**:
  - **Tier 1 (~1 ms Offline Instant Matcher)**: Handles `scroll up/down`, `again`, `go back`, `go home`, `type ...`, `open ...`, and `tap <label>` deterministically with zero network traffic.
  - **Tier 2 (Cloud & Offline Planners)**: Uses **Firebase AI Logic** (`gemini-4-hydrogen` with `ThinkingLevel.LOW` and automatic failover to `gemini-3.5-flash-lite`) for streaming command planning and screen Q&A (`Ask`), plus **Local Heuristic**, **Demo Mode**, and optional user-supplied third-party provider keys (**OpenRouter**, **OpenAI**, **Anthropic**, **DeepSeek**, **Ollama**).
- **Drop Companion & Safety Gate**:
  - Animated teardrop companion (`DropCompanionBadge`) reflecting `idle`, `listening`, `thinking`, `working`, `waiting`, `error`, and `done` states.
  - Homoglyph-normalized risky action detection (`SafetyGate`) requiring a configurable countdown confirmation (`ConfirmPill`: `1..10s` with `Cancel` / `Now`) before triggering buttons like Send, Delete, or Pay.
  - Automatic exclusion and blocking of `isPassword` / masked PIN fields.
- **5-Step Onboarding & Disclosure Gate**:
  - Choose Brain -> "What is sent / What stays local" explicit consent (with offline `See it work first` preview) -> Optional Accessibility & Microphone permissions -> Voice & Language -> Interactive Sandbox.
- **Voice, Six-Clock History & Privacy**:
  - On-device `SpeechRecognizer` dictation and `TextToSpeech` spoken replies.
  - Local `HistoryScreen` with search, date grouping, Replay in Dry-run, and Six-Clock stacked timing bars (`See`, `Send`, `Think`, `Act`, `App`, `Check`, and `Waited`).
  - Per-app notes, saved memory manager, and redacted `Diagnostic Report` export.

## Android Platform Notes & Limitations

- Cross-app automation requires enabling **Freefall Control** in Android **Settings → Accessibility**. Without Accessibility enabled, Freefall still operates end-to-end inside the built-in **Practice Sandbox (Directory & Notes)**.
- Desktop-only features from the original macOS/Windows/Linux codebase (AppleScript/CGEvent HID injection, macOS Sparkle/DMG self-updates, and `Screenshot`/Whisper model installer scripts) are replaced with Android `AccessibilityService` gestures, `SpeechRecognizer` / `TextToSpeech`, and `PackageManager` app launching.
