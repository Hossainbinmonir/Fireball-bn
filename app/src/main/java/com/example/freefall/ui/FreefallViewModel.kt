package com.example.freefall.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.freefall.core.ActionCommand
import com.example.freefall.core.AppStrings
import com.example.freefall.core.BengaliStrings
import com.example.freefall.core.BuddyMood
import com.example.freefall.core.ConfirmPrompt
import com.example.freefall.core.DrawAnnotation
import com.example.freefall.core.DrawKind
import com.example.freefall.core.ElementNode
import com.example.freefall.core.EnglishStrings
import com.example.freefall.core.HistoryStep
import com.example.freefall.core.InstantCommandMatcher
import com.example.freefall.core.NormalizedRect
import com.example.freefall.core.OnboardingStep
import com.example.freefall.core.PlannerUiState
import com.example.freefall.core.ProviderKind
import com.example.freefall.core.Redact
import com.example.freefall.core.RunMode
import com.example.freefall.core.SafetyGate
import com.example.freefall.core.SafetyVerdict
import com.example.freefall.core.SixClocks
import com.example.freefall.core.TaskRecord
import com.example.freefall.data.AiPlannerRepository
import com.example.freefall.data.FreefallStorage
import com.example.freefall.data.UserPreferences
import com.example.freefall.service.FreefallAccessibilityService
import com.example.freefall.service.VoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class FreefallViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = FreefallStorage(application)
    private val aiRepo = AiPlannerRepository(storage)
    val voiceController = VoiceController(application)

    val preferences: StateFlow<UserPreferences> = storage.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val accessibilityConnected: StateFlow<Boolean> = FreefallAccessibilityService.isConnected
    val activePackageName: StateFlow<String> = FreefallAccessibilityService.activePackageName
    val firebaseConfigured: Boolean get() = storage.firebaseConfigured

    private val _onboardingStep = MutableStateFlow(OnboardingStep.AGENT)
    val onboardingStep: StateFlow<OnboardingStep> = _onboardingStep.asStateFlow()

    private val _plannerState = MutableStateFlow<PlannerUiState>(PlannerUiState.Idle)
    val plannerState: StateFlow<PlannerUiState> = _plannerState.asStateFlow()

    private val _buddyMood = MutableStateFlow(BuddyMood.IDLE)
    val buddyMood: StateFlow<BuddyMood> = _buddyMood.asStateFlow()

    private val _buddyLabel = MutableStateFlow("প্রস্তুত")
    val buddyLabel: StateFlow<String> = _buddyLabel.asStateFlow()

    private fun strings(): AppStrings =
        if (preferences.value.uiLanguage == "en") EnglishStrings else BengaliStrings

    private val _confirmPrompt = MutableStateFlow<ConfirmPrompt?>(null)
    val confirmPrompt: StateFlow<ConfirmPrompt?> = _confirmPrompt.asStateFlow()

    private val _drawAnnotations = MutableStateFlow<List<DrawAnnotation>>(emptyList())
    val drawAnnotations: StateFlow<List<DrawAnnotation>> = _drawAnnotations.asStateFlow()

    private val _history = MutableStateFlow<List<TaskRecord>>(emptyList())
    val history: StateFlow<List<TaskRecord>> = _history.asStateFlow()

    private val _sandbox = MutableStateFlow(SandboxState())
    val sandbox: StateFlow<SandboxState> = _sandbox.asStateFlow()

    private val _activeSteps = MutableStateFlow<List<HistoryStep>>(emptyList())
    val activeSteps: StateFlow<List<HistoryStep>> = _activeSteps.asStateFlow()

    private val _commandInput = MutableStateFlow("")
    val commandInput: StateFlow<String> = _commandInput.asStateFlow()

    private val _isAskMode = MutableStateFlow(false)
    val isAskMode: StateFlow<Boolean> = _isAskMode.asStateFlow()

    private val _isLiveActive = MutableStateFlow(false)
    val isLiveActive: StateFlow<Boolean> = _isLiveActive.asStateFlow()

    private val _targetSandboxOnly = MutableStateFlow(true)
    val targetSandboxOnly: StateFlow<Boolean> = _targetSandboxOnly.asStateFlow()

    private val _keyVerifyStatus = MutableStateFlow<String?>(null)
    val keyVerifyStatus: StateFlow<String?> = _keyVerifyStatus.asStateFlow()

    private var activeTaskJob: Job? = null
    private var confirmDeferred: CompletableDeferred<Boolean>? = null

    init {
        voiceController.initTts(preferences.value.voiceLanguageTag)
        viewModelScope.launch {
            _history.value = storage.loadHistory()
        }
    }

    fun updateCommandInput(text: String) {
        _commandInput.value = text
    }

    fun toggleAskMode(ask: Boolean) {
        _isAskMode.value = ask
    }

    fun toggleTargetSandbox(sandboxOnly: Boolean) {
        _targetSandboxOnly.value = sandboxOnly
    }

    fun toggleLiveMode(enabled: Boolean) {
        _isLiveActive.value = enabled
        if (!enabled) {
            voiceController.stopListening()
            if (_buddyMood.value == BuddyMood.LISTENING) {
                _buddyMood.value = BuddyMood.IDLE
                _buddyLabel.value = strings().ready
            }
        }
    }

    fun setOnboardingStep(step: OnboardingStep) {
        _onboardingStep.value = step
    }

    fun acceptDisclosure() {
        viewModelScope.launch {
            storage.setDisclosureAccepted(true)
            _onboardingStep.value = OnboardingStep.PERMISSIONS
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            storage.setOnboardingCompleted(true)
        }
    }

    fun replayOnboarding() {
        viewModelScope.launch {
            _onboardingStep.value = OnboardingStep.AGENT
            storage.setOnboardingCompleted(false)
        }
    }

    fun setMode(mode: RunMode) {
        viewModelScope.launch { storage.setMode(mode) }
    }

    fun setProvider(provider: ProviderKind, customModel: String? = null, customBaseUrl: String? = null) {
        _keyVerifyStatus.value = null
        viewModelScope.launch { storage.setProvider(provider.id, customModel, customBaseUrl) }
    }

    fun setOllamaUrl(url: String) {
        viewModelScope.launch { storage.setOllamaUrl(url) }
    }

    fun getSavedKey(providerId: String): String = storage.getProviderApiKey(providerId)

    fun hasSavedKey(providerId: String): Boolean = storage.hasProviderApiKey(providerId)

    fun getSavedModel(providerId: String): String = storage.getProviderModel(providerId)

    fun getSavedBaseUrl(providerId: String): String = storage.getProviderBaseUrl(providerId)

    fun saveAndVerifyProviderKey(
        provider: ProviderKind,
        rawKey: String,
        customBaseUrl: String,
        customModel: String,
        ollamaUrl: String
    ) {
        storage.setProviderApiKey(provider.id, rawKey)
        viewModelScope.launch {
            storage.setProvider(provider.id, customModel, customBaseUrl)
            if (provider == ProviderKind.OLLAMA) {
                storage.setOllamaUrl(ollamaUrl)
            }
            _keyVerifyStatus.value = "Checking ${provider.displayName}…"
            val res = aiRepo.checkProviderKey(
                provider = provider,
                apiKey = rawKey.trim(),
                customBaseUrl = customBaseUrl,
                ollamaUrl = ollamaUrl,
                modelName = customModel
            )
            _keyVerifyStatus.value = res.fold(
                onSuccess = { it },
                onFailure = { it.localizedMessage ?: "Verification failed." }
            )
        }
    }

    fun setSafetyConfig(delaySeconds: Int, confirmEvery: Boolean) {
        viewModelScope.launch { storage.setSafetyConfig(delaySeconds, confirmEvery) }
    }

    fun setVoiceConfig(enabled: Boolean, spokenReplies: Boolean, langTag: String) {
        voiceController.setLanguage(langTag)
        viewModelScope.launch { storage.setVoiceConfig(enabled, spokenReplies, langTag) }
    }

    fun setUiLanguage(langCode: String) {
        viewModelScope.launch {
            storage.setUiLanguage(langCode)
            if (_buddyMood.value == BuddyMood.IDLE) {
                _buddyLabel.value = if (langCode == "en") EnglishStrings.ready else BengaliStrings.ready
            }
        }
    }

    fun setAccessibilityDisplay(reduceMotion: Boolean, highContrast: Boolean, compactMode: Boolean) {
        viewModelScope.launch {
            storage.setAccessibilityDisplay(reduceMotion, highContrast, compactMode)
        }
    }

    fun removeMemoryFact(fact: String) {
        viewModelScope.launch { storage.removeMemoryFact(fact) }
    }

    fun saveAppNote(appName: String, note: String) {
        viewModelScope.launch { storage.upsertAppNote(appName, note) }
    }

    fun clearAllLocalData() {
        viewModelScope.launch {
            storage.clearHistory()
            storage.clearAllMemoryAndNotes()
            _history.value = emptyList()
        }
    }

    fun clearDrawAnnotations() {
        _drawAnnotations.value = emptyList()
    }

    fun stopCurrentTask() {
        confirmDeferred?.complete(false)
        _confirmPrompt.value = null
        activeTaskJob?.cancel()
        activeTaskJob = null
        _buddyMood.value = BuddyMood.IDLE
        _buddyLabel.value = strings().stopped
        _plannerState.value = PlannerUiState.Idle
    }

    fun resolveConfirmPrompt(proceed: Boolean) {
        confirmDeferred?.complete(proceed)
        _confirmPrompt.value = null
    }

    fun startVoiceDictation(autoRun: Boolean = true) {
        val prefs = preferences.value
        if (!prefs.voiceEnabled) return
        _buddyMood.value = BuddyMood.LISTENING
        _buddyLabel.value = strings().listening
        voiceController.startListening(prefs.voiceLanguageTag) { transcript ->
            _commandInput.value = transcript
            _buddyMood.value = BuddyMood.IDLE
            _buddyLabel.value = strings().ready
            if (autoRun) {
                runCommand(transcript, askMode = _isAskMode.value)
            }
        }
    }

    fun runPreviewScroll() {
        runCommand(
            rawPrompt = "scroll down",
            askMode = false,
            forceMode = RunMode.DRIVE,
            forceProvider = ProviderKind.DEMO,
            bypassDisclosureForPreview = true
        )
    }

    fun replayInDryRun(record: TaskRecord) {
        runCommand(
            rawPrompt = record.prompt,
            askMode = false,
            forceMode = RunMode.DRY_RUN
        )
    }

    fun runCommand(
        rawPrompt: String = _commandInput.value,
        askMode: Boolean = _isAskMode.value,
        forceMode: RunMode? = null,
        forceProvider: ProviderKind? = null,
        bypassDisclosureForPreview: Boolean = false
    ) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        val prefs = preferences.value
        val s = strings()
        if (!prefs.disclosureAccepted && !bypassDisclosureForPreview) {
            _plannerState.value = PlannerUiState.Error(
                if (s.isBengali) "ক্লাউড কমান্ড চালানোর আগে দয়া করে স্ক্রিন ডিসক্লোজার অনুমতি দিন, অথবা অফলাইন প্রিভিউ দেখুন।"
                else "Please review and accept the screen disclosure before running cloud commands, or tap Preview Offline."
            )
            _buddyMood.value = BuddyMood.ERROR
            _buddyLabel.value = s.consentNeeded
            return
        }

        activeTaskJob?.cancel()
        activeTaskJob = viewModelScope.launch {
            val startedMs = System.currentTimeMillis()
            val mode = forceMode ?: prefs.mode
            val provider = forceProvider ?: ProviderKind.entries.firstOrNull { it.id == prefs.providerId }
                ?: ProviderKind.GEMINI_AI
            _activeSteps.value = emptyList()
            _drawAnnotations.value = emptyList()

            val stepsLog = mutableListOf<HistoryStep>()
            var seeMs = 0L
            var sendMs = 0L
            var thinkMs = 0L
            var actMs = 0L
            var waitedMs = 0L
            var usedModel = provider.defaultModel
            var routeLabel = if (askMode) "Ask" else provider.displayName
            var outcome = "Landed"
            var answerText = ""

            try {
                // Clock 1: SEE
                val seeStart = System.currentTimeMillis()
                val (appLabel, elements) = captureActiveElements()
                seeMs = System.currentTimeMillis() - seeStart

                if (askMode) {
                    _buddyMood.value = BuddyMood.THINKING
                    _buddyLabel.value = s.reading
                    _plannerState.value = PlannerUiState.Loading

                    val thinkStart = System.currentTimeMillis()
                    val (answer, modelUsed) = aiRepo.askAboutScreen(
                        question = prompt,
                        elements = elements,
                        appLabel = appLabel,
                        provider = provider,
                        customModel = prefs.customModelName,
                        customBaseUrl = prefs.customBaseUrl,
                        ollamaUrl = prefs.ollamaUrl,
                        responseLanguage = prefs.uiLanguage
                    ) { partial ->
                        _plannerState.value = PlannerUiState.Streaming(partial)
                    }
                    thinkMs = System.currentTimeMillis() - thinkStart
                    usedModel = modelUsed
                    answerText = answer
                    _plannerState.value = PlannerUiState.Success(answer)
                    _buddyMood.value = BuddyMood.DONE
                    _buddyLabel.value = s.answered
                    if (prefs.spokenRepliesEnabled) voiceController.speak(answer)
                    stepsLog += HistoryStep("ask \"$prompt\"", s.answered, answer.take(120), thinkMs)
                } else {
                    // Instant ~1ms path check
                    val instant = InstantCommandMatcher.match(prompt, elements)
                    val commands: List<ActionCommand> = if (instant != null) {
                        routeLabel = "Instant (~1 ms)"
                        usedModel = "instant-matcher"
                        _buddyMood.value = BuddyMood.WORKING
                        _buddyLabel.value = instant.description
                        instant.commands
                    } else {
                        _buddyMood.value = BuddyMood.THINKING
                        _buddyLabel.value = s.thinking
                        _plannerState.value = PlannerUiState.Loading

                        val sendStart = System.currentTimeMillis()
                        val plan = aiRepo.planActions(
                            goal = prompt,
                            mode = mode,
                            elements = elements,
                            appLabel = appLabel,
                            provider = provider,
                            customModel = prefs.customModelName,
                            customBaseUrl = prefs.customBaseUrl,
                            ollamaUrl = prefs.ollamaUrl,
                            memoryFacts = prefs.memoryFacts,
                            appNotes = prefs.appNotes,
                            responseLanguage = prefs.uiLanguage
                        ) { partial ->
                            _plannerState.value = PlannerUiState.Streaming(partial)
                        }
                        val elapsedPlan = System.currentTimeMillis() - sendStart
                        sendMs = (elapsedPlan * 0.25).toLong()
                        thinkMs = elapsedPlan - sendMs
                        usedModel = plan.usedModel
                        answerText = plan.rawTranscript
                        plan.commands
                    }

                    if (commands.isEmpty()) {
                        outcome = "Error"
                        _buddyMood.value = BuddyMood.ERROR
                        _buddyLabel.value = "No actions"
                        _plannerState.value = PlannerUiState.Error(
                            "Planner returned no runnable commands. Output: ${answerText.take(160)}"
                        )
                    } else {
                        _buddyMood.value = BuddyMood.WORKING
                        for (cmd in commands) {
                            val verdict = SafetyGate.evaluate(
                                command = cmd,
                                elements = elements,
                                confirmDelaySeconds = prefs.confirmDelaySeconds,
                                confirmEveryAction = prefs.confirmEveryAction
                            )

                            when (verdict) {
                                is SafetyVerdict.Deny -> {
                                    outcome = "Cutaway"
                                    val step = HistoryStep(cmd.raw, "Blocked", verdict.reason, blockedBySafety = true)
                                    stepsLog += step
                                    _activeSteps.value = stepsLog.toList()
                                    _buddyMood.value = BuddyMood.ERROR
                                    _buddyLabel.value = "Cutaway"
                                    _plannerState.value = PlannerUiState.Error(verdict.reason)
                                    break
                                }
                                is SafetyVerdict.Confirm -> {
                                    val waitStart = System.currentTimeMillis()
                                    val approved = awaitConfirmation(cmd, verdict.reason, verdict.countdownSeconds)
                                    waitedMs += System.currentTimeMillis() - waitStart
                                    if (!approved) {
                                        outcome = "Cancelled"
                                        val step = HistoryStep(cmd.raw, "Cancelled", verdict.reason, confirmed = false)
                                        stepsLog += step
                                        _activeSteps.value = stepsLog.toList()
                                        _buddyMood.value = BuddyMood.IDLE
                                        _buddyLabel.value = "Cancelled"
                                        _plannerState.value = PlannerUiState.Idle
                                        break
                                    }
                                    val execStart = System.currentTimeMillis()
                                    val execMsg = executeSingleCommand(cmd, mode, elements, confirmed = true)
                                    val stepMs = System.currentTimeMillis() - execStart
                                    actMs += stepMs
                                    stepsLog += HistoryStep(cmd.raw, "Confirmed", execMsg, stepMs, confirmed = true)
                                    _activeSteps.value = stepsLog.toList()
                                }
                                SafetyVerdict.Allow -> {
                                    val execStart = System.currentTimeMillis()
                                    val execMsg = executeSingleCommand(cmd, mode, elements, confirmed = false)
                                    val stepMs = System.currentTimeMillis() - execStart
                                    actMs += stepMs
                                    stepsLog += HistoryStep(cmd.raw, if (mode == RunMode.DRY_RUN) "Dry-run" else "Done", execMsg, stepMs)
                                    _activeSteps.value = stepsLog.toList()
                                }
                            }
                            delay(140)
                        }

                        if (outcome == "Landed") {
                            _buddyMood.value = BuddyMood.DONE
                            _buddyLabel.value = s.landed
                            val finalSummary = answerText.ifBlank { stepsLog.lastOrNull()?.detail ?: s.landed }
                            _plannerState.value = PlannerUiState.Success(finalSummary)
                        }
                    }
                }
            } catch (e: CancellationException) {
                outcome = "Cancelled"
                throw e
            } catch (e: Exception) {
                outcome = "Error"
                _buddyMood.value = BuddyMood.ERROR
                _buddyLabel.value = "Error"
                val msg = Redact.scrub(e.localizedMessage ?: "Command failed.")
                _plannerState.value = PlannerUiState.Error(msg)
                stepsLog += HistoryStep(prompt, "Error", msg)
            } finally {
                _activeSteps.value = stepsLog.toList()
                val finishedMs = System.currentTimeMillis()
                val record = TaskRecord(
                    id = UUID.randomUUID().toString(),
                    prompt = prompt,
                    mode = mode.label,
                    providerId = provider.id,
                    modelName = usedModel,
                    startedAtEpochMs = startedMs,
                    finishedAtEpochMs = finishedMs,
                    outcome = outcome,
                    answerText = answerText,
                    routeLabel = routeLabel,
                    clocks = SixClocks(
                        seeMs = seeMs,
                        sendMs = sendMs,
                        thinkMs = thinkMs,
                        actMs = actMs,
                        appMs = if (actMs > 0) 35L else 0L,
                        checkMs = 12L,
                        waitedMs = waitedMs
                    ),
                    steps = stepsLog
                )
                val updated = listOf(record) + _history.value
                _history.value = updated
                storage.saveHistory(updated)
            }
        }
    }

    private suspend fun awaitConfirmation(
        command: ActionCommand,
        reason: String,
        totalSeconds: Int
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        confirmDeferred = deferred
        _buddyMood.value = BuddyMood.WAITING
        _buddyLabel.value = "Confirm (${totalSeconds}s)"

        val ticker = viewModelScope.launch {
            for (rem in totalSeconds downTo 1) {
                _confirmPrompt.value = ConfirmPrompt(
                    id = UUID.randomUUID().toString(),
                    command = command,
                    reason = reason,
                    countdownTotalSeconds = totalSeconds,
                    secondsRemaining = rem
                )
                delay(1000L)
                if (deferred.isCompleted) return@launch
            }
            if (!deferred.isCompleted) {
                deferred.complete(true)
            }
        }

        val approved = try {
            deferred.await()
        } finally {
            ticker.cancel()
            _confirmPrompt.value = null
            confirmDeferred = null
        }
        return approved
    }

    private fun captureActiveElements(): Pair<String, List<ElementNode>> {
        val svc = FreefallAccessibilityService.current()
        if (!_targetSandboxOnly.value && svc != null) {
            val external = svc.inspectScreenElements()
            if (external.isNotEmpty()) {
                val pkg = activePackageName.value.ifBlank { "External App" }
                return pkg to external
            }
        }
        return "Freefall Practice Sandbox (Directory & Notes)" to _sandbox.value.toElementNodes()
    }

    private suspend fun executeSingleCommand(
        cmd: ActionCommand,
        mode: RunMode,
        elements: List<ElementNode>,
        confirmed: Boolean
    ): String {
        if (cmd is ActionCommand.Note) {
            storage.upsertAppNote(cmd.app, cmd.body)
            return "Saved note for ${cmd.app}"
        }
        if (cmd is ActionCommand.Say) {
            if (preferences.value.spokenRepliesEnabled) voiceController.speak(cmd.message)
            return cmd.message
        }
        if (cmd is ActionCommand.Done) {
            return cmd.summary
        }
        if (cmd is ActionCommand.ClearDraw) {
            _drawAnnotations.value = emptyList()
            return "Cleared annotations"
        }
        if (cmd is ActionCommand.Draw) {
            addInkAnnotation(cmd.kind, cmd.elementId, cmd.label, elements)
            return "Drew ${cmd.kind.name.lowercase()} annotation"
        }
        if (cmd is ActionCommand.Wait) {
            delay(cmd.ms)
            return "Waited ${cmd.ms}ms"
        }
        if (cmd is ActionCommand.OpenTarget) {
            if (mode == RunMode.DRY_RUN) return "[Dry-run] Would open ${cmd.target}"
            return launchOpenTarget(cmd.target)
        }

        if (mode == RunMode.DRY_RUN) {
            return "[Dry-run] Logged ${cmd.raw}"
        }

        if (mode == RunMode.GUIDE) {
            when (cmd) {
                is ActionCommand.PressElement -> addInkAnnotation(DrawKind.CIRCLE, cmd.elementId, elements.firstOrNull { it.id == cmd.elementId }?.label, elements)
                is ActionCommand.TypeElement -> addInkAnnotation(DrawKind.HIGHLIGHT, cmd.elementId, cmd.text, elements)
                is ActionCommand.Click -> addInkAnnotation(DrawKind.POINT, null, null, elements, cmd.x / 1000f, cmd.y / 1000f)
                else -> Unit
            }
            return "[Guide] Highlighted ${cmd.raw}"
        }

        // Real execution: AccessibilityService if external target selected & connected, otherwise Sandbox
        val svc = FreefallAccessibilityService.current()
        if (!_targetSandboxOnly.value && svc != null) {
            val ok = when (cmd) {
                is ActionCommand.PressElement -> svc.clickElement(cmd.elementId)
                is ActionCommand.TypeElement -> svc.typeInElement(cmd.elementId, cmd.text)
                is ActionCommand.Scroll -> svc.scrollDirection(scrollDown = cmd.dy <= 0)
                is ActionCommand.Click -> svc.tapNormalized(cmd.x / 1000f, cmd.y / 1000f)
                is ActionCommand.KeyPress -> svc.performSystemAction(cmd.combo)
                else -> true
            }
            return if (ok) "Executed on screen (${cmd.raw})" else "Could not dispatch ${cmd.raw}"
        }

        return executeOnSandbox(cmd, confirmed)
    }

    private fun addInkAnnotation(
        kind: DrawKind,
        elementId: Int?,
        label: String?,
        elements: List<ElementNode>,
        fallbackX: Float = 0.5f,
        fallbackY: Float = 0.5f
    ) {
        val node = elementId?.let { id -> elements.firstOrNull { it.id == id } }
        val rect = node?.let { NormalizedRect(it.boundsLeft, it.boundsTop, it.boundsRight, it.boundsBottom) }
            ?: elementId?.let { _sandbox.value.rectForElement(it) }
        val ann = DrawAnnotation(
            id = UUID.randomUUID().toString(),
            kind = kind,
            targetRect = rect,
            x = rect?.centerX ?: fallbackX,
            y = rect?.centerY ?: fallbackY,
            label = label,
            elementId = elementId
        )
        _drawAnnotations.update { it + ann }
    }

    private fun executeOnSandbox(cmd: ActionCommand, confirmed: Boolean): String {
        var resultMsg = "Applied to Sandbox"
        _sandbox.update { current ->
            when (cmd) {
                is ActionCommand.PressElement -> when (cmd.elementId) {
                    2 -> {
                        resultMsg = "Filtered team: All"
                        current.copy(selectedTeam = "All", scrollTick = 0, lastActionBanner = resultMsg)
                    }
                    3 -> {
                        resultMsg = "Filtered team: Engineering"
                        current.copy(selectedTeam = "Engineering", scrollTick = 0, lastActionBanner = resultMsg)
                    }
                    4 -> {
                        resultMsg = "Filtered team: Design"
                        current.copy(selectedTeam = "Design", scrollTick = 0, lastActionBanner = resultMsg)
                    }
                    6 -> {
                        val saved = current.noteDraft.ifBlank { "(empty note)" }
                        resultMsg = "Saved note: \"$saved\""
                        current.copy(lastActionBanner = resultMsg)
                    }
                    7 -> {
                        val next = !current.bookmarked
                        resultMsg = if (next) "Page bookmarked" else "Bookmark removed"
                        current.copy(bookmarked = next, lastActionBanner = resultMsg)
                    }
                    8 -> {
                        resultMsg = if (confirmed) "Confirmed & sent invoice!" else "Sent invoice"
                        current.copy(invoiceSentCount = current.invoiceSentCount + 1, lastActionBanner = resultMsg)
                    }
                    9 -> {
                        resultMsg = if (confirmed) "Confirmed & deleted drafts!" else "Deleted drafts"
                        current.copy(noteDraft = "", draftsClearedCount = current.draftsClearedCount + 1, lastActionBanner = resultMsg)
                    }
                    else -> current.copy(lastActionBanner = "Pressed #${cmd.elementId}")
                }
                is ActionCommand.TypeElement -> when (cmd.elementId) {
                    1 -> {
                        resultMsg = "Searched \"${cmd.text}\""
                        current.copy(searchQuery = cmd.text, scrollTick = 0, lastActionBanner = resultMsg)
                    }
                    5 -> {
                        resultMsg = "Typed note \"${cmd.text}\""
                        current.copy(noteDraft = cmd.text, lastActionBanner = resultMsg)
                    }
                    else -> current
                }
                is ActionCommand.TypeText -> {
                    resultMsg = "Typed \"${cmd.text}\" into note"
                    current.copy(noteDraft = cmd.text, lastActionBanner = resultMsg)
                }
                is ActionCommand.Scroll -> {
                    val deltaRows = if (cmd.dy < 0) 1 else -1
                    val nextTick = (current.scrollTick + deltaRows).coerceIn(0, 3)
                    resultMsg = if (cmd.dy < 0) "Scrolled down" else "Scrolled up"
                    current.copy(scrollTick = nextTick, lastActionBanner = resultMsg)
                }
                else -> current.copy(lastActionBanner = "Completed ${cmd.raw}")
            }
        }
        return resultMsg
    }

    fun updateSandboxSearch(query: String) {
        _sandbox.update { it.copy(searchQuery = query, scrollTick = 0) }
    }

    fun updateSandboxNote(note: String) {
        _sandbox.update { it.copy(noteDraft = note) }
    }

    fun triggerSandboxElementManually(elementId: Int) {
        runCommand("press #$elementId", askMode = false)
    }

    private fun launchOpenTarget(target: String): String {
        val ctx = getApplication<Application>()
        val trimmed = target.trim()
        if (trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true) || trimmed.contains(".")) {
            val url = if (trimmed.startsWith("http", true)) trimmed else "https://$trimmed"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                ctx.startActivity(intent)
                "Opened $url"
            }.getOrElse { "Could not open $url: ${it.localizedMessage}" }
        }
        val pm = ctx.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, 0)
        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().contains(trimmed, ignoreCase = true)
        } ?: return "No installed app matched \"$trimmed\""

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return "Cannot launch ${match.loadLabel(pm)}"
        ctx.startActivity(launch)
        return "Launched ${match.loadLabel(pm)}"
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        getApplication<Application>().startActivity(intent)
    }

    fun buildDiagnosticReport(): String {
        val prefs = preferences.value
        val lines = buildString {
            appendLine("=== Freefall Android Diagnostic Report ===")
            appendLine("App: com.aistudio.freefall.kqvmtz (0.3.0)")
            appendLine("Android: API ${Build.VERSION.SDK_INT} (${Build.MODEL})")
            appendLine("Accessibility Service Connected: ${accessibilityConnected.value}")
            appendLine("Active Provider: ${prefs.providerId} (custom=${prefs.customModelName.ifBlank { "default" }})")
            appendLine("Mode: ${prefs.mode.name}, Confirm Delay: ${prefs.confirmDelaySeconds}s, Confirm Every: ${prefs.confirmEveryAction}")
            appendLine("Disclosure Accepted: ${prefs.disclosureAccepted}")
            appendLine("Recent Tasks (${_history.value.size} total):")
            _history.value.take(8).forEach { rec ->
                appendLine("- [${rec.outcome}] ${rec.mode} | ${rec.modelName} | ${rec.prompt.take(60)} (${rec.clocks.activeTotalMs}ms)")
            }
        }
        return Redact.scrub(lines)
    }

    override fun onCleared() {
        super.onCleared()
        voiceController.release()
    }
}
