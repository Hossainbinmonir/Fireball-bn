package com.example.freefall.core

import kotlinx.serialization.Serializable

enum class RunMode(val label: String, val shortHint: String) {
    DRY_RUN("Dry-run", "Plans and logs steps without touching controls"),
    BACKGROUND("Background", "Uses element actions without stealing focus"),
    DRIVE("Drive", "Full gestures and direct control"),
    GUIDE("Guide", "Draws ink highlights without clicking")
}

enum class BuddyMood {
    IDLE,
    LISTENING,
    THINKING,
    WORKING,
    WAITING,
    ERROR,
    DONE
}

enum class ProviderKind(
    val id: String,
    val displayName: String,
    val needsKey: Boolean,
    val defaultModel: String,
    val summary: String
) {
    GEMINI_AI(
        id = "gemini_ai",
        displayName = "Gemini (Firebase AI)",
        needsKey = false,
        defaultModel = "gemini-4-hydrogen",
        summary = "Built-in streaming cloud planner with automatic flash-lite failover"
    ),
    LOCAL_HEURISTIC(
        id = "local_heuristic",
        displayName = "Local Heuristic",
        needsKey = false,
        defaultModel = "on-device-element-matcher",
        summary = "Zero-network deterministic planner over accessible UI elements"
    ),
    DEMO(
        id = "demo",
        displayName = "Demo Mode",
        needsKey = false,
        defaultModel = "scripted-demo",
        summary = "Instant offline showcase for Sandbox & Dry-run preview"
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        needsKey = true,
        defaultModel = "anthropic/claude-3.7-sonnet",
        summary = "Connect your own OpenRouter API key"
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI",
        needsKey = true,
        defaultModel = "gpt-4.1-mini",
        summary = "Connect your own OpenAI API key"
    ),
    ANTHROPIC(
        id = "anthropic",
        displayName = "Anthropic",
        needsKey = true,
        defaultModel = "claude-sonnet-4-20250514",
        summary = "Connect your own Anthropic API key"
    ),
    DEEPSEEK(
        id = "deepseek",
        displayName = "DeepSeek",
        needsKey = true,
        defaultModel = "deepseek-chat",
        summary = "Connect your own DeepSeek API key"
    ),
    OLLAMA(
        id = "ollama",
        displayName = "Ollama (Local)",
        needsKey = false,
        defaultModel = "qwen2.5:7b",
        summary = "Connect to a local Ollama endpoint on LAN/localhost"
    )
}

enum class DrawKind {
    POINT,
    CIRCLE,
    ARROW,
    HIGHLIGHT,
    BOX
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class DrawAnnotation(
    val id: String,
    val kind: DrawKind,
    val targetRect: NormalizedRect? = null,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val x2: Float = 0.5f,
    val y2: Float = 0.5f,
    val label: String? = null,
    val elementId: Int? = null
)

@Serializable
data class ElementNode(
    val id: Int,
    val role: String,
    val label: String,
    val textValue: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val isPassword: Boolean = false,
    val enabled: Boolean = true,
    val boundsLeft: Float = 0f,
    val boundsTop: Float = 0f,
    val boundsRight: Float = 0f,
    val boundsBottom: Float = 0f,
    val targetKey: String = ""
) {
    fun centerNorm(): Pair<Float, Float> =
        ((boundsLeft + boundsRight) / 2f) to ((boundsTop + boundsBottom) / 2f)

    fun toTableLine(): String {
        val cleanLabel = if (isPassword) "[password hidden]" else label.replace("\n", " ").take(80)
        val extra = buildList {
            if (clickable) add("tap")
            if (editable) add("edit")
            if (scrollable) add("scroll")
            if (!isPassword && textValue.isNotBlank() && textValue != label) {
                add("val=\"${textValue.take(40)}\"")
            }
        }.joinToString(",")
        return "#$id [$role] \"$cleanLabel\"${if (extra.isNotEmpty()) " ($extra)" else ""}"
    }
}

sealed interface ActionCommand {
    val raw: String

    data class Move(val x: Int, val y: Int, override val raw: String) : ActionCommand
    data class Click(val x: Int, val y: Int, val button: String = "left", override val raw: String) : ActionCommand
    data class DoubleClick(val x: Int, val y: Int, override val raw: String) : ActionCommand
    data class Drag(val x1: Int, val y1: Int, val x2: Int, val y2: Int, override val raw: String) : ActionCommand
    data class Scroll(val x: Int, val y: Int, val dx: Int, val dy: Int, override val raw: String) : ActionCommand
    data class TypeText(val text: String, override val raw: String) : ActionCommand
    data class KeyPress(val combo: String, override val raw: String) : ActionCommand
    data class Hold(val button: String, override val raw: String) : ActionCommand
    data class Release(val button: String, override val raw: String) : ActionCommand
    data class Wait(val ms: Long, override val raw: String) : ActionCommand
    data class Inspect(val target: String, override val raw: String) : ActionCommand
    data class Say(val message: String, override val raw: String) : ActionCommand
    data class Done(val summary: String, override val raw: String) : ActionCommand
    data class Note(val app: String, val body: String, override val raw: String) : ActionCommand
    data class TaskControl(val verb: String, val detail: String, override val raw: String) : ActionCommand
    data class PressElement(val elementId: Int, override val raw: String) : ActionCommand
    data class TypeElement(val elementId: Int, val text: String, override val raw: String) : ActionCommand
    data class FocusElement(val elementId: Int, override val raw: String) : ActionCommand
    data class OpenTarget(val target: String, override val raw: String) : ActionCommand
    data class Draw(val kind: DrawKind, val spec: String, val elementId: Int? = null, val label: String? = null, override val raw: String) : ActionCommand
    data class ClearDraw(override val raw: String) : ActionCommand
}

@Serializable
data class SixClocks(
    val seeMs: Long = 0,
    val sendMs: Long = 0,
    val thinkMs: Long = 0,
    val actMs: Long = 0,
    val appMs: Long = 0,
    val checkMs: Long = 0,
    val waitedMs: Long = 0
) {
    val activeTotalMs: Long
        get() = (seeMs + sendMs + thinkMs + actMs + appMs + checkMs).coerceAtLeast(1L)
}

@Serializable
data class HistoryStep(
    val command: String,
    val status: String,
    val detail: String = "",
    val durationMs: Long = 0,
    val blockedBySafety: Boolean = false,
    val confirmed: Boolean = false
)

@Serializable
data class TaskRecord(
    val id: String,
    val prompt: String,
    val mode: String,
    val providerId: String,
    val modelName: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    val outcome: String, // "Landed", "Cutaway", "Cancelled", "Error"
    val answerText: String = "",
    val routeLabel: String = "",
    val clocks: SixClocks = SixClocks(),
    val steps: List<HistoryStep> = emptyList()
)

@Serializable
data class AppNote(
    val appName: String,
    val note: String,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

data class ConfirmPrompt(
    val id: String,
    val command: ActionCommand,
    val reason: String,
    val countdownTotalSeconds: Int,
    val secondsRemaining: Int
)

sealed interface PlannerUiState {
    data object Idle : PlannerUiState
    data object Loading : PlannerUiState
    data class Streaming(val text: String) : PlannerUiState
    data class Running(val summary: String) : PlannerUiState
    data class Success(val text: String) : PlannerUiState
    data class Error(val message: String) : PlannerUiState
}
