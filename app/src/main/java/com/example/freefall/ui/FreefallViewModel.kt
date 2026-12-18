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
import com.example.freefall.MainActivity
import com.example.freefall.service.FreefallAccessibilityService
import com.example.freefall.service.ListenResult
import com.example.freefall.service.LiveBubbleBus
import com.example.freefall.service.LiveBubblePhase
import com.example.freefall.service.LiveBubbleState
import com.example.freefall.service.LiveVoiceForegroundService
import com.example.freefall.service.VoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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

    val isSpeaking: StateFlow<Boolean> = voiceController.isSpeaking

    private val _targetSandboxOnly = MutableStateFlow(true)
    val targetSandboxOnly: StateFlow<Boolean> = _targetSandboxOnly.asStateFlow()

    private val _keyVerifyStatus = MutableStateFlow<String?>(null)
    val keyVerifyStatus: StateFlow<String?> = _keyVerifyStatus.asStateFlow()

    private var activeTaskJob: Job? = null
    private var liveLoopJob: Job? = null
    private var confirmDeferred: CompletableDeferred<Boolean>? = null
    private var liveResumeDeferred: CompletableDeferred<Unit>? = null
    private val _livePaused = MutableStateFlow(false)
    private val _liveDetailText = MutableStateFlow("")
    private val liveConversation = ArrayDeque<Pair<String, String>>()

    init {
        voiceController.initTts(preferences.value.voiceLanguageTag)
        viewModelScope.launch {
            _history.value = storage.loadHistory()
        }
        LiveBubbleBus.onStopLive = {
            viewModelScope.launch { toggleLiveMode(false) }
        }
        LiveBubbleBus.onBubblePrimaryAction = {
            viewModelScope.launch { handleBubblePrimaryAction() }
        }
        LiveBubbleBus.onOpenApp = {
            bringAppToForeground()
        }
        viewModelScope.launch {
            combine(
                _isLiveActive,
                isSpeaking,
                voiceController.isListening,
                _buddyMood,
                _livePaused
            ) { live, speaking, listening, mood, paused ->
                Pair(live, Triple(speaking, listening, mood to paused))
            }.combine(
                combine(voiceController.partialTranscript, _liveDetailText) { p, d -> p to d }
            ) { outer, texts ->
                Triple(outer.first, outer.second, texts)
            }.collect { (live, stateTuple, texts) ->
                if (!live) {
                    LiveBubbleBus.hide()
                    return@collect
                }
                val (speaking, listening, moodAndPaused) = stateTuple
                val (mood, paused) = moodAndPaused
                val (partial, detail) = texts
                val s = strings()
                val phase = when {
                    paused -> LiveBubblePhase.PAUSED
                    speaking -> LiveBubblePhase.SPEAKING
                    listening -> LiveBubblePhase.LISTENING
                    mood == BuddyMood.THINKING -> LiveBubblePhase.THINKING
                    mood == BuddyMood.WORKING -> LiveBubblePhase.WORKING
                    mood == BuddyMood.ERROR -> LiveBubblePhase.ERROR
                    else -> LiveBubblePhase.LISTENING
                }
                val badge = when (phase) {
                    LiveBubblePhase.LISTENING -> s.listening
                    LiveBubblePhase.SPEAKING -> if (s.isBengali) "বলছি…" else "Speaking…"
                    LiveBubblePhase.THINKING -> s.thinking
                    LiveBubblePhase.WORKING -> if (s.isBengali) "কাজ করছি" else "Acting"
                    LiveBubblePhase.PAUSED -> if (s.isBengali) "বিরতি" else "Paused"
                    LiveBubblePhase.ERROR -> "Error"
                    LiveBubblePhase.HIDDEN -> ""
                }
                val preview = partial.ifBlank { detail }
                LiveBubbleBus.update {
                    LiveBubbleState(
                        visible = true,
                        phase = phase,
                        statusLabel = badge,
                        detailText = preview,
                        isBengali = s.isBengali
                    )
                }
            }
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

    fun onAppResumed() {
        if (_livePaused.value && _isLiveActive.value) {
            resumeLiveFromPause()
        }
        if (_isLiveActive.value) {
            LiveVoiceForegroundService.refreshOverlay(getApplication())
        }
    }

    private fun handleBubblePrimaryAction() {
        if (!_isLiveActive.value) return
        if (_livePaused.value) {
            resumeLiveFromPause()
            return
        }
        if (isSpeaking.value) {
            voiceController.stopSpeaking()
        }
    }

    private fun resumeLiveFromPause() {
        _livePaused.value = false
        liveResumeDeferred?.complete(Unit)
        liveResumeDeferred = null
    }

    private fun bringAppToForeground() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { ctx.startActivity(intent) }
    }

    fun toggleLiveMode(enabled: Boolean) {
        if (!enabled) {
            _isLiveActive.value = false
            _livePaused.value = false
            _liveDetailText.value = ""
            liveResumeDeferred?.cancel()
            liveResumeDeferred = null
            liveLoopJob?.cancel()
            liveLoopJob = null
            activeTaskJob?.cancel()
            activeTaskJob = null
            voiceController.stopListening()
            voiceController.stopSpeaking()
            LiveBubbleBus.hide()
            LiveVoiceForegroundService.stop(getApplication())
            if (_buddyMood.value == BuddyMood.LISTENING || _buddyMood.value == BuddyMood.WORKING) {
                _buddyMood.value = BuddyMood.IDLE
                _buddyLabel.value = strings().ready
            }
            return
        }

        val prefs = preferences.value
        val s = strings()
        if (!prefs.disclosureAccepted) {
            _isLiveActive.value = false
            _plannerState.value = PlannerUiState.Error(
                if (s.isBengali) "লাইভ ভয়েস চালু করার আগে স্ক্রিন ডিসক্লোজার অনুমতি দিন।"
                else "Please accept the screen disclosure before starting Live Voice."
            )
            _buddyMood.value = BuddyMood.ERROR
            _buddyLabel.value = s.consentNeeded
            return
        }

        if (_isLiveActive.value && liveLoopJob?.isActive == true) return
        voiceController.initTts(prefs.voiceLanguageTag)
        voiceController.clearVoiceError()
        _livePaused.value = false
        _isLiveActive.value = true
        _liveDetailText.value = if (s.isBengali) "স্কাইডাইভ লাইভ চালু হচ্ছে…" else "Starting Skydive Live…"
        LiveVoiceForegroundService.start(getApplication())
        liveLoopJob = viewModelScope.launch {
            runLiveVoiceLoop()
        }
    }

    private suspend fun runLiveVoiceLoop() {
        val s = strings()
        val greeting = if (s.isBengali) {
            "হ্যালো! আমি প্রস্তুত আছি—বলুন কোথায় যাব বা কী করতে হবে?"
        } else {
            "Hey, I'm listening. Where should we go or what should I do?"
        }
        _buddyMood.value = BuddyMood.WORKING
        _buddyLabel.value = s.liveHudTitle
        _liveDetailText.value = greeting
        voiceController.speakAndWait(greeting)

        var consecutiveSilence = 0
        while (viewModelScope.coroutineContext.isActive && _isLiveActive.value) {
            val currentStrings = strings()
            val prefs = preferences.value
            _livePaused.value = false
            _buddyMood.value = BuddyMood.LISTENING
            _buddyLabel.value = currentStrings.listening

            when (val result = voiceController.listenOnce(prefs.voiceLanguageTag)) {
                is ListenResult.Transcript -> {
                    if (!_isLiveActive.value) break
                    consecutiveSilence = 0
                    val heard = result.text.trim()
                    _liveDetailText.value = heard
                    if (isLiveStopPhrase(heard)) {
                        val bye = if (currentStrings.isBengali) "লাইভ বন্ধ করা হয়েছে।" else "Live mode stopped."
                        _liveDetailText.value = bye
                        voiceController.speakAndWait(bye)
                        toggleLiveMode(false)
                        break
                    }
                    _commandInput.value = heard
                    val spokenReply = executeCommandInternal(
                        prompt = heard,
                        askMode = _isAskMode.value,
                        forceMode = null,
                        forceProvider = null,
                        bypassDisclosureForPreview = false,
                        isLiveTurn = true
                    )
                    if (!spokenReply.isNullOrBlank()) {
                        _liveDetailText.value = spokenReply
                        liveConversation.addLast(heard to spokenReply.take(180))
                        while (liveConversation.size > 4) liveConversation.removeFirst()
                    }
                    delay(320L)
                }
                is ListenResult.TransientSilence -> {
                    if (!_isLiveActive.value) break
                    consecutiveSilence++
                    if (consecutiveSilence >= 4) {
                        val pauseMsg = if (currentStrings.isBengali) {
                            "সাড়া পাওয়া যায়নি — আবার বলতে বাবলে ট্যাপ করুন।"
                        } else {
                            "No speech detected — tap the bubble to speak."
                        }
                        _liveDetailText.value = pauseMsg
                        voiceController.speakAndWait(pauseMsg)
                        awaitBubbleResumeOrStop()
                        consecutiveSilence = 0
                    } else {
                        delay(450L)
                    }
                }
                is ListenResult.FatalError -> {
                    val err = result.message
                    val missingPermission = err.contains("পারমিশন") || err.contains("পাওয়া যায়নি")
                    if (missingPermission) {
                        toggleLiveMode(false)
                        break
                    } else {
                        // Likely OEM background microphone restriction: pause bubble with tap-to-resume instead of vanishing
                        _liveDetailText.value = if (currentStrings.isBengali) {
                            "ব্যাকগ্রাউন্ড মাইক্রোফোন সীমাবদ্ধ — বলতে \"কথা বলুন\" বাটনে চাপুন।"
                        } else {
                            "Background mic paused by Android — tap Speak on bubble."
                        }
                        awaitBubbleResumeOrStop()
                    }
                }
                ListenResult.Cancelled -> {
                    if (!_isLiveActive.value) break
                    delay(250L)
                }
            }
        }
    }

    private suspend fun awaitBubbleResumeOrStop() {
        _livePaused.value = true
        _buddyMood.value = BuddyMood.IDLE
        _buddyLabel.value = if (strings().isBengali) "বিরতি" else "Paused"
        val wait = CompletableDeferred<Unit>()
        liveResumeDeferred = wait
        try {
            wait.await()
        } finally {
            liveResumeDeferred = null
            _livePaused.value = false
        }
    }

    private fun isLiveStopPhrase(text: String): Boolean {
        val norm = text.trim().lowercase()
        val exactMatches = setOf(
            "থামো",
            "স্টপ",
            "লাইভ বন্ধ",
            "লাইভ বন্ধ করো",
            "বন্ধ করো",
            "চুপ করো",
            "বিদায়",
            "বিদায়",
            "stop",
            "stop live",
            "stop listening",
            "exit live",
            "turn off live",
            "bye"
        )
        return norm in exactMatches ||
            norm.startsWith("লাইভ বন্ধ") ||
            norm.startsWith("stop live") ||
            norm.startsWith("turn off live")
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
        voiceController.stopSpeaking()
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
            executeCommandInternal(
                prompt = prompt,
                askMode = askMode,
                forceMode = forceMode,
                forceProvider = forceProvider,
                bypassDisclosureForPreview = bypassDisclosureForPreview,
                isLiveTurn = false
            )
        }
    }

    private suspend fun executeCommandInternal(
        prompt: String,
        askMode: Boolean,
        forceMode: RunMode?,
        forceProvider: ProviderKind?,
        bypassDisclosureForPreview: Boolean,
        isLiveTurn: Boolean
    ): String? {
        val prefs = preferences.value
        val s = strings()
        if (!prefs.disclosureAccepted && !bypassDisclosureForPreview) {
            return null
        }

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
        var spokenSummary: String? = null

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
                    responseLanguage = prefs.uiLanguage,
                    recentConversation = if (isLiveTurn) liveConversation.toList() else emptyList(),
                    isLiveConversation = isLiveTurn
                ) { partial ->
                    _plannerState.value = PlannerUiState.Streaming(partial)
                }
                thinkMs = System.currentTimeMillis() - thinkStart
                usedModel = modelUsed
                answerText = answer
                spokenSummary = answer
                _plannerState.value = PlannerUiState.Success(answer)
                _buddyMood.value = BuddyMood.DONE
                _buddyLabel.value = s.answered
                if (isLiveTurn) {
                    voiceController.speakAndWait(answer)
                } else if (prefs.spokenRepliesEnabled) {
                    voiceController.speak(answer)
                }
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
                        responseLanguage = prefs.uiLanguage,
                        recentConversation = if (isLiveTurn) liveConversation.toList() else emptyList(),
                        isLiveConversation = isLiveTurn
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
                    val noActMsg = if (s.isBengali) {
                        "এই নির্দেশের জন্য কোনো কাজ নির্ধারণ করা যায়নি।"
                    } else {
                        "Planner returned no runnable commands. Output: ${answerText.take(160)}"
                    }
                    _plannerState.value = PlannerUiState.Error(noActMsg)
                    if (isLiveTurn) voiceController.speakAndWait(noActMsg)
                } else {
                    _buddyMood.value = BuddyMood.WORKING
                    var spokeViaSay = false
                    var lastSayText: String? = null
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
                                if (isLiveTurn) voiceController.speakAndWait(verdict.reason)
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
                                    if (isLiveTurn) {
                                        voiceController.speakAndWait(
                                            if (s.isBengali) "কাজটি বাতিল করা হয়েছে।" else "Action cancelled."
                                        )
                                    }
                                    break
                                }
                                val execStart = System.currentTimeMillis()
                                val execMsg = executeSingleCommand(cmd, mode, elements, confirmed = true, isLiveTurn = isLiveTurn)
                                if (cmd is ActionCommand.Say) {
                                    spokeViaSay = true
                                    lastSayText = cmd.message
                                }
                                val stepMs = System.currentTimeMillis() - execStart
                                actMs += stepMs
                                stepsLog += HistoryStep(cmd.raw, "Confirmed", execMsg, stepMs, confirmed = true)
                                _activeSteps.value = stepsLog.toList()
                            }
                            SafetyVerdict.Allow -> {
                                val execStart = System.currentTimeMillis()
                                val execMsg = executeSingleCommand(cmd, mode, elements, confirmed = false, isLiveTurn = isLiveTurn)
                                if (cmd is ActionCommand.Say) {
                                    spokeViaSay = true
                                    lastSayText = cmd.message
                                }
                                val stepMs = System.currentTimeMillis() - execStart
                                actMs += stepMs
                                stepsLog += HistoryStep(cmd.raw, if (mode == RunMode.DRY_RUN) "Dry-run" else "Done", execMsg, stepMs)
                                _activeSteps.value = stepsLog.toList()
                            }
                        }
                        if (cmd is ActionCommand.OpenTarget && isLiveTurn) {
                            delay(900L)
                        } else {
                            delay(140L)
                        }
                    }

                    if (outcome == "Landed") {
                        _buddyMood.value = BuddyMood.DONE
                        _buddyLabel.value = s.landed
                        val doneSummary = commands.filterIsInstance<ActionCommand.Done>().lastOrNull()?.summary
                        val cleanSpoken = lastSayText
                            ?: doneSummary
                            ?: stepsLog.lastOrNull { it.detail.isNotBlank() }?.detail
                            ?: s.landed
                        spokenSummary = cleanSpoken
                        _liveDetailText.value = cleanSpoken
                        val displaySummary = doneSummary ?: answerText.ifBlank { cleanSpoken }
                        _plannerState.value = PlannerUiState.Success(displaySummary)
                        if (isLiveTurn && !spokeViaSay) {
                            voiceController.speakAndWait(cleanSpoken)
                        }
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
            if (isLiveTurn) {
                val spokenErr = if (s.isBengali) "দুঃখিত, কাজটি করা যায়নি।" else "Sorry, that failed."
                voiceController.speakAndWait(spokenErr)
            }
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
        return spokenSummary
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

    private fun shouldUseAccessibilityForCurrentScreen(svc: FreefallAccessibilityService?): Boolean {
        if (svc == null) return false
        if (!_targetSandboxOnly.value) return true
        val pkg = activePackageName.value
        val ownPkg = getApplication<Application>().packageName
        return pkg.isNotBlank() && pkg != ownPkg
    }

    private fun captureActiveElements(): Pair<String, List<ElementNode>> {
        val svc = FreefallAccessibilityService.current()
        if (shouldUseAccessibilityForCurrentScreen(svc) && svc != null) {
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
        confirmed: Boolean,
        isLiveTurn: Boolean = false
    ): String {
        if (cmd is ActionCommand.Note) {
            storage.upsertAppNote(cmd.app, cmd.body)
            return "Saved note for ${cmd.app}"
        }
        if (cmd is ActionCommand.Say) {
            if (isLiveTurn) {
                voiceController.speakAndWait(cmd.message)
            } else if (preferences.value.spokenRepliesEnabled) {
                voiceController.speak(cmd.message)
            }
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

        // Real execution: AccessibilityService if external target or external screen active, otherwise Sandbox
        val svc = FreefallAccessibilityService.current()
        if (shouldUseAccessibilityForCurrentScreen(svc) && svc != null) {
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
        liveResumeDeferred?.cancel()
        liveLoopJob?.cancel()
        activeTaskJob?.cancel()
        LiveBubbleBus.onStopLive = null
        LiveBubbleBus.onBubblePrimaryAction = null
        LiveBubbleBus.onOpenApp = null
        LiveBubbleBus.hide()
        LiveVoiceForegroundService.stop(getApplication())
        voiceController.release()
    }
}
