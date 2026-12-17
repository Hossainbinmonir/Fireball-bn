package com.example.freefall.data

import android.util.Log
import com.example.freefall.core.ActionCommand
import com.example.freefall.core.AppNote
import com.example.freefall.core.CommandParser
import com.example.freefall.core.ElementNode
import com.example.freefall.core.LineParser
import com.example.freefall.core.LocalDecider
import com.example.freefall.core.ProviderKind
import com.example.freefall.core.RunMode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "AiPlannerRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class PlanOutcome(
    val commands: List<ActionCommand>,
    val rawTranscript: String,
    val usedModel: String
)

class AiPlannerRepository(private val storage: FreefallStorage) {

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    private val plannerSystemInstruction by lazy {
        content {
            text(
                """
                You are Freefall, a strict and cautious Android UI action planner.
                Respond with valid action lines ONLY (no markdown code fences, no bullet points, no commentary).
                Available commands:
                press #N
                type #N "text"
                scroll 0 -260   (scroll down; positive dy scrolls up)
                open "app or https url"
                press android_back | press android_home
                circle #N "hint"
                highlight #N "hint"
                arrow #N "hint"
                say "short spoken note"
                note "AppName" "short tip"
                done "concise summary"

                Critical Accuracy Rules (NEVER violate):
                1. ONLY reference element IDs (#N) that explicitly appear in the Element Table. NEVER guess or invent an ID.
                2. Only use `type #N "..."` on elements marked `(edit)` or `(tap,edit)`. Never type into buttons or password fields.
                3. If Mode is GUIDE, NEVER output `press` or `type`—ONLY output `circle #N`, `highlight #N`, or `arrow #N` plus `say`/`done`.
                4. Understand commands in Bengali or English accurately even if screen labels are in English or Bengali.
                5. Write `say "..."` and `done "..."` messages in the requested ResponseLanguage.
                6. If no visible element matches the goal safely, output ONLY `say "<short explanation>"` and `done "<explanation>"` instead of guessing wrong elements.
                7. Keep plans minimal: 1 to 4 commands ending with `done "..."`.
                """.trimIndent()
            )
        }
    }

    private val qaSystemInstruction by lazy {
        content {
            text(
                """
                You are Freefall answering a user's question about what is currently on their Android screen.
                Strictly base your answer ONLY on the visible Element Table and Active Window provided.
                Never fabricate buttons, numbers, or text that are not listed in the Element Table.
                Respond concisely in the requested ResponseLanguage (Bengali or English).
                """.trimIndent()
            )
        }
    }

    private fun buildGeminiModel(
        modelName: String,
        level: ThinkingLevel,
        systemContent: com.google.firebase.ai.type.Content
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemContent,
        generationConfig = generationConfig {
            maxOutputTokens = 2048
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    private val primaryPlannerModel by lazy {
        buildGeminiModel("gemini-4-hydrogen", ThinkingLevel.LOW, plannerSystemInstruction)
    }

    private val fallbackPlannerModel by lazy {
        buildGeminiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, plannerSystemInstruction)
    }

    private val primaryQaModel by lazy {
        buildGeminiModel("gemini-4-hydrogen", ThinkingLevel.LOW, qaSystemInstruction)
    }

    private val fallbackQaModel by lazy {
        buildGeminiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, qaSystemInstruction)
    }

    suspend fun planActions(
        goal: String,
        mode: RunMode,
        elements: List<ElementNode>,
        appLabel: String,
        provider: ProviderKind,
        customModel: String,
        ollamaUrl: String,
        memoryFacts: List<String>,
        appNotes: List<AppNote>,
        responseLanguage: String = "bn",
        onStreamChunk: (String) -> Unit
    ): PlanOutcome {
        val prompt = buildPlannerPrompt(goal, mode, elements, appLabel, memoryFacts, appNotes, responseLanguage)
        return when (provider) {
            ProviderKind.DEMO -> buildDemoPlan(goal, mode, elements)
            ProviderKind.LOCAL_HEURISTIC -> {
                val (cmds, summary) = LocalDecider.decide(goal, elements, mode)
                val transcript = cmds.joinToString("\n") { it.raw }
                onStreamChunk(summary)
                PlanOutcome(cmds, transcript, provider.defaultModel)
            }
            ProviderKind.GEMINI_AI -> {
                var modelUsed = "gemini-4-hydrogen"
                val text = runWithFallback(
                    primary = primaryPlannerModel,
                    fallback = fallbackPlannerModel
                ) { model, isFallback ->
                    modelUsed = if (isFallback) "gemini-3.5-flash-lite" else "gemini-4-hydrogen"
                    val acc = StringBuilder()
                    val lineParser = LineParser()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            acc.append(delta)
                            lineParser.feed(delta)
                            onStreamChunk(acc.toString())
                        }
                    }
                    acc.toString()
                }
                val parsed = CommandParser.parseScript(text)
                PlanOutcome(parsed, text, modelUsed)
            }
            ProviderKind.OPENROUTER,
            ProviderKind.OPENAI,
            ProviderKind.ANTHROPIC,
            ProviderKind.DEEPSEEK,
            ProviderKind.OLLAMA -> {
                val modelName = customModel.ifBlank { provider.defaultModel }
                val text = callExternalProvider(
                    provider = provider,
                    modelName = modelName,
                    systemText = "You output Freefall UI action lines only: press #N, type #N \"...\", scroll 0 -260, open \"...\", circle #N \"...\", say \"...\", done \"...\".",
                    userText = prompt,
                    ollamaUrl = ollamaUrl
                )
                onStreamChunk(text)
                PlanOutcome(CommandParser.parseScript(text), text, modelName)
            }
        }
    }

    suspend fun askAboutScreen(
        question: String,
        elements: List<ElementNode>,
        appLabel: String,
        provider: ProviderKind,
        customModel: String,
        ollamaUrl: String,
        responseLanguage: String = "bn",
        onStreamText: (String) -> Unit
    ): Pair<String, String> {
        val langInstruction = if (responseLanguage == "bn") "Bengali (বাংলা)" else "English"
        val contextBlock = buildScreenSummary(appLabel, elements)
        val prompt = "ResponseLanguage: $langInstruction\nQuestion: $question\n\n$contextBlock"

        return when (provider) {
            ProviderKind.DEMO, ProviderKind.LOCAL_HEURISTIC -> {
                val interactive = elements.filter { it.clickable || it.editable }.take(6)
                val summary = if (elements.isEmpty()) {
                    "No UI elements are currently inspected on \"$appLabel\"."
                } else {
                    "On $appLabel I can see ${elements.size} elements, including: " +
                        interactive.joinToString(", ") { "#${it.id} ${it.label.ifBlank { it.role }}" } + "."
                }
                onStreamText(summary)
                summary to provider.defaultModel
            }
            ProviderKind.GEMINI_AI -> {
                var modelUsed = "gemini-4-hydrogen"
                val answer = runWithFallback(
                    primary = primaryQaModel,
                    fallback = fallbackQaModel
                ) { model, isFallback ->
                    modelUsed = if (isFallback) "gemini-3.5-flash-lite" else "gemini-4-hydrogen"
                    val acc = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            acc.append(delta)
                            onStreamText(acc.toString())
                        }
                    }
                    acc.toString()
                }
                answer to modelUsed
            }
            ProviderKind.OPENROUTER,
            ProviderKind.OPENAI,
            ProviderKind.ANTHROPIC,
            ProviderKind.DEEPSEEK,
            ProviderKind.OLLAMA -> {
                val modelName = customModel.ifBlank { provider.defaultModel }
                val answer = callExternalProvider(
                    provider = provider,
                    modelName = modelName,
                    systemText = "Answer concisely about the visible Android screen elements.",
                    userText = prompt,
                    ollamaUrl = ollamaUrl
                )
                onStreamText(answer)
                answer to modelName
            }
        }
    }

    suspend fun checkProviderKey(provider: ProviderKind, apiKey: String, ollamaUrl: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (provider) {
                    ProviderKind.GEMINI_AI -> "Built-in Firebase AI Logic active (App Check protected)."
                    ProviderKind.LOCAL_HEURISTIC, ProviderKind.DEMO -> "Offline mode ready."
                    ProviderKind.OLLAMA -> {
                        val base = ollamaUrl.trimEnd('/')
                        val req = Request.Builder().url("$base/api/tags").get().build()
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("Ollama responded HTTP ${resp.code}")
                            "Ollama reachable at $base"
                        }
                    }
                    ProviderKind.OPENROUTER, ProviderKind.OPENAI, ProviderKind.DEEPSEEK -> {
                        require(apiKey.isNotBlank()) { "API key is empty." }
                        val url = when (provider) {
                            ProviderKind.OPENROUTER -> "https://openrouter.ai/api/v1/models"
                            ProviderKind.DEEPSEEK -> "https://api.deepseek.com/models"
                            else -> "https://api.openai.com/v1/models"
                        }
                        val req = Request.Builder()
                            .url(url)
                            .addHeader("Authorization", "Bearer $apiKey")
                            .get()
                            .build()
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("${provider.displayName} rejected key (HTTP ${resp.code})")
                            "${provider.displayName} key verified."
                        }
                    }
                    ProviderKind.ANTHROPIC -> {
                        require(apiKey.isNotBlank()) { "API key is empty." }
                        val req = Request.Builder()
                            .url("https://api.anthropic.com/v1/models")
                            .addHeader("x-api-key", apiKey)
                            .addHeader("anthropic-version", "2023-06-01")
                            .get()
                            .build()
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("Anthropic rejected key (HTTP ${resp.code})")
                            "Anthropic key verified."
                        }
                    }
                }
            }
        }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, Boolean) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, false) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient failure; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, true) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun callExternalProvider(
        provider: ProviderKind,
        modelName: String,
        systemText: String,
        userText: String,
        ollamaUrl: String
    ): String = withContext(Dispatchers.IO) {
        val key = storage.getProviderApiKey(provider.id)
        if (provider.needsKey && key.isBlank()) {
            error("No API key saved for ${provider.displayName}. Add one in Settings -> Models.")
        }
        val mediaType = "application/json; charset=utf-8".toMediaType()
        when (provider) {
            ProviderKind.OLLAMA -> {
                val bodyJson = JSONObject().apply {
                    put("model", modelName)
                    put("stream", false)
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemText))
                        put(JSONObject().put("role", "user").put("content", userText))
                    })
                }
                val req = Request.Builder()
                    .url("${ollamaUrl.trimEnd('/')}/api/chat")
                    .post(bodyJson.toString().toRequestBody(mediaType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Ollama HTTP ${resp.code}: $raw")
                    JSONObject(raw).getJSONObject("message").getString("content")
                }
            }
            ProviderKind.ANTHROPIC -> {
                val bodyJson = JSONObject().apply {
                    put("model", modelName)
                    put("max_tokens", 1024)
                    put("system", systemText)
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "user").put("content", userText))
                    })
                }
                val req = Request.Builder()
                    .url("https://api.anthropic.com/v1/messages")
                    .addHeader("x-api-key", key)
                    .addHeader("anthropic-version", "2023-06-01")
                    .post(bodyJson.toString().toRequestBody(mediaType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Anthropic HTTP ${resp.code}: $raw")
                    JSONObject(raw).getJSONArray("content").getJSONObject(0).getString("text")
                }
            }
            else -> {
                val endpoint = when (provider) {
                    ProviderKind.OPENROUTER -> "https://openrouter.ai/api/v1/chat/completions"
                    ProviderKind.DEEPSEEK -> "https://api.deepseek.com/v1/chat/completions"
                    else -> "https://api.openai.com/v1/chat/completions"
                }
                val bodyJson = JSONObject().apply {
                    put("model", modelName)
                    put("temperature", 0.2)
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemText))
                        put(JSONObject().put("role", "user").put("content", userText))
                    })
                }
                val req = Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "Bearer $key")
                    .post(bodyJson.toString().toRequestBody(mediaType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("${provider.displayName} HTTP ${resp.code}: $raw")
                    JSONObject(raw)
                        .getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                }
            }
        }
    }

    private fun buildPlannerPrompt(
        goal: String,
        mode: RunMode,
        elements: List<ElementNode>,
        appLabel: String,
        memoryFacts: List<String>,
        appNotes: List<AppNote>,
        responseLanguage: String
    ): String {
        val langLabel = if (responseLanguage == "bn") "Bengali (বাংলা)" else "English"
        val sb = StringBuilder()
        sb.appendLine("Mode: ${mode.name}")
        sb.appendLine("ResponseLanguage: $langLabel")
        sb.appendLine("Goal: $goal")
        if (memoryFacts.isNotEmpty()) {
            sb.appendLine("User memory: ${memoryFacts.take(6).joinToString("; ")}")
        }
        val relevantNotes = appNotes.filter { appLabel.contains(it.appName, ignoreCase = true) }
        if (relevantNotes.isNotEmpty()) {
            sb.appendLine("App notes: ${relevantNotes.joinToString("; ") { "${it.appName}: ${it.note}" }}")
        }
        sb.appendLine(buildScreenSummary(appLabel, elements))
        return sb.toString()
    }

    private fun buildScreenSummary(appLabel: String, elements: List<ElementNode>): String {
        val lines = elements.take(45).joinToString("\n") { it.toTableLine() }
        return "Active Window: $appLabel\nElement Table:\n${lines.ifBlank { "(no visible elements)" }}"
    }

    private fun buildDemoPlan(
        goal: String,
        mode: RunMode,
        elements: List<ElementNode>
    ): PlanOutcome {
        val (cmds, summary) = LocalDecider.decide(goal, elements, mode)
        val script = if (cmds.any { it !is ActionCommand.Inspect }) {
            cmds
        } else {
            val firstTarget = elements.firstOrNull { it.clickable && !it.isPassword }
            if (firstTarget != null) {
                listOf(
                    ActionCommand.Draw(DrawKindAlias.CIRCLE, "#${firstTarget.id}", firstTarget.id, firstTarget.label, "circle #${firstTarget.id} \"${firstTarget.label}\""),
                    ActionCommand.Say("Demo preview: $summary", "say \"Demo preview\""),
                    ActionCommand.Done("Demo preview complete.", "done \"Demo preview complete.\"")
                )
            } else {
                listOf(
                    ActionCommand.Scroll(500, 500, 0, -240, "scroll 0 -240"),
                    ActionCommand.Done("Demo scroll complete.", "done \"Demo scroll complete.\"")
                )
            }
        }
        return PlanOutcome(script, script.joinToString("\n") { it.raw }, "scripted-demo")
    }
}

private typealias DrawKindAlias = com.example.freefall.core.DrawKind
