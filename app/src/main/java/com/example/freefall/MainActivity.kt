package com.example.freefall

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.freefall.core.BengaliStrings
import com.example.freefall.core.EnglishStrings
import com.example.freefall.core.LocalStrings
import com.example.freefall.data.configureAppCheck
import com.example.freefall.ui.FreefallViewModel
import com.example.freefall.ui.components.ConfirmPill
import com.example.freefall.ui.screens.CommandCenterScreen
import com.example.freefall.ui.screens.HistoryScreen
import com.example.freefall.ui.screens.OnboardingScreen
import com.example.freefall.ui.screens.PracticeSandboxCard
import com.example.freefall.ui.screens.SettingsScreen
import com.example.freefall.ui.theme.FreefallTheme
import kotlinx.serialization.Serializable

@Serializable data object CommandRoute
@Serializable data object SandboxRoute
@Serializable data object HistoryRoute
@Serializable data object SettingsRoute

private data class NavTab(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val vm: FreefallViewModel = viewModel()
            FreefallRootApp(vm)
        }
    }
}

@Composable
private fun FreefallRootApp(vm: FreefallViewModel) {
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val onboardingStep by vm.onboardingStep.collectAsStateWithLifecycle()
    val accessibilityConnected by vm.accessibilityConnected.collectAsStateWithLifecycle()
    val commandInput by vm.commandInput.collectAsStateWithLifecycle()
    val isAskMode by vm.isAskMode.collectAsStateWithLifecycle()
    val isLiveActive by vm.isLiveActive.collectAsStateWithLifecycle()
    val targetSandboxOnly by vm.targetSandboxOnly.collectAsStateWithLifecycle()
    val buddyMood by vm.buddyMood.collectAsStateWithLifecycle()
    val buddyLabel by vm.buddyLabel.collectAsStateWithLifecycle()
    val plannerState by vm.plannerState.collectAsStateWithLifecycle()
    val confirmPrompt by vm.confirmPrompt.collectAsStateWithLifecycle()
    val activeSteps by vm.activeSteps.collectAsStateWithLifecycle()
    val drawAnnotations by vm.drawAnnotations.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val sandbox by vm.sandbox.collectAsStateWithLifecycle()
    val keyVerifyStatus by vm.keyVerifyStatus.collectAsStateWithLifecycle()
    val isListeningVoice by vm.voiceController.isListening.collectAsStateWithLifecycle()
    val isSpeaking by vm.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by vm.voiceController.partialTranscript.collectAsStateWithLifecycle()
    val voiceError by vm.voiceController.voiceError.collectAsStateWithLifecycle()
    val ttsSupportNote by vm.voiceController.ttsSupportNote.collectAsStateWithLifecycle()

    val appStrings = if (prefs.uiLanguage == "en") EnglishStrings else BengaliStrings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    CompositionLocalProvider(LocalStrings provides appStrings) {
        FreefallTheme(highContrast = prefs.highContrast) {
            if (!prefs.onboardingCompleted) {
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
                    OnboardingScreen(
                        step = onboardingStep,
                        prefs = prefs,
                        accessibilityConnected = accessibilityConnected,
                        firebaseConfigured = vm.firebaseConfigured,
                        ttsSupportNote = ttsSupportNote,
                        onSelectStep = vm::setOnboardingStep,
                        onSelectProvider = { vm.setProvider(it) },
                        onAcceptDisclosure = vm::acceptDisclosure,
                        onPreviewOffline = vm::runPreviewScroll,
                        onOpenAccessibilitySettings = vm::openAccessibilitySettings,
                        onVoiceConfigChanged = vm::setVoiceConfig,
                        onUiLanguageChanged = vm::setUiLanguage,
                        onComplete = vm::completeOnboarding,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
                return@FreefallTheme
            }

            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination

            val tabs = listOf(
                NavTab(appStrings.navCommand, CommandRoute, Icons.Rounded.Bolt, Icons.Outlined.Bolt, "nav_command"),
                NavTab(appStrings.navSandbox, SandboxRoute, Icons.Rounded.Widgets, Icons.Outlined.Widgets, "nav_sandbox"),
                NavTab(appStrings.navHistory, HistoryRoute, Icons.AutoMirrored.Rounded.ListAlt, Icons.AutoMirrored.Outlined.ListAlt, "nav_history"),
                NavTab(appStrings.navSettings, SettingsRoute, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
            )

            val navigateTab: (Any) -> Unit = { route ->
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar {
                                tabs.forEach { tab ->
                                    val selected = currentDestination?.hasRoute(tab.route::class) == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTab(tab.route) },
                                        icon = {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail {
                                Spacer(Modifier.weight(1f))
                                tabs.forEach { tab ->
                                    val selected = currentDestination?.hasRoute(tab.route::class) == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTab(tab.route) },
                                        icon = {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            NavHost(
                                navController = navController,
                                startDestination = CommandRoute,
                                enterTransition = { fadeIn(animationSpec = tween(160)) },
                                exitTransition = { fadeOut(animationSpec = tween(140)) }
                            ) {
                                composable<CommandRoute> {
                                    CommandCenterScreen(
                                        prefs = prefs,
                                        commandInput = commandInput,
                                        isAskMode = isAskMode,
                                        isLiveActive = isLiveActive,
                                        targetSandboxOnly = targetSandboxOnly,
                                        accessibilityConnected = accessibilityConnected,
                                        buddyMood = buddyMood,
                                        buddyLabel = buddyLabel,
                                        plannerState = plannerState,
                                        confirmPrompt = confirmPrompt,
                                        activeSteps = activeSteps,
                                        drawAnnotations = drawAnnotations,
                                        sandbox = sandbox,
                                        isListeningVoice = isListeningVoice,
                                        isSpeaking = isSpeaking,
                                        partialTranscript = partialTranscript,
                                        voiceError = voiceError,
                                        onCommandInputChange = vm::updateCommandInput,
                                        onToggleAskMode = vm::toggleAskMode,
                                        onToggleLive = vm::toggleLiveMode,
                                        onToggleTargetSandbox = vm::toggleTargetSandbox,
                                        onModeSelected = vm::setMode,
                                        onRunClicked = { vm.runCommand() },
                                        onStopClicked = vm::stopCurrentTask,
                                        onStartMic = { vm.startVoiceDictation(autoRun = true) },
                                        onCancelConfirm = { vm.resolveConfirmPrompt(false) },
                                        onProceedConfirmNow = { vm.resolveConfirmPrompt(true) },
                                        onClearInk = vm::clearDrawAnnotations,
                                        onOpenAccessibilitySettings = vm::openAccessibilitySettings,
                                        onOpenModelSettings = { navigateTab(SettingsRoute) },
                                        onSandboxSearch = vm::updateSandboxSearch,
                                        onSandboxNote = vm::updateSandboxNote,
                                        onSandboxElementClick = vm::triggerSandboxElementManually
                                    )
                                }
                                composable<SandboxRoute> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Column(modifier = Modifier.widthIn(max = 640.dp)) {
                                            ConfirmPill(
                                                prompt = confirmPrompt,
                                                onCancel = { vm.resolveConfirmPrompt(false) },
                                                onProceedNow = { vm.resolveConfirmPrompt(true) },
                                                modifier = Modifier.padding(bottom = 12.dp)
                                            )
                                            PracticeSandboxCard(
                                                sandbox = sandbox,
                                                annotations = drawAnnotations,
                                                onSearchChange = vm::updateSandboxSearch,
                                                onNoteChange = vm::updateSandboxNote,
                                                onElementClick = vm::triggerSandboxElementManually
                                            )
                                        }
                                    }
                                }
                                composable<HistoryRoute> {
                                    HistoryScreen(
                                        records = history,
                                        onReplayDryRun = { record ->
                                            vm.replayInDryRun(record)
                                            navigateTab(CommandRoute)
                                        }
                                    )
                                }
                                composable<SettingsRoute> {
                                    SettingsScreen(
                                        prefs = prefs,
                                        accessibilityConnected = accessibilityConnected,
                                        firebaseConfigured = vm.firebaseConfigured,
                                        keyVerifyStatus = keyVerifyStatus,
                                        ttsSupportNote = ttsSupportNote,
                                        getSavedKey = vm::getSavedKey,
                                        hasSavedKey = vm::hasSavedKey,
                                        getSavedModel = vm::getSavedModel,
                                        getSavedBaseUrl = vm::getSavedBaseUrl,
                                        onSelectProvider = vm::setProvider,
                                        onSaveAndVerifyKey = vm::saveAndVerifyProviderKey,
                                        onSafetyChange = vm::setSafetyConfig,
                                        onVoiceChange = vm::setVoiceConfig,
                                        onUiLanguageChange = vm::setUiLanguage,
                                        onDisplayChange = vm::setAccessibilityDisplay,
                                        onRemoveMemory = vm::removeMemoryFact,
                                        onSaveAppNote = vm::saveAppNote,
                                        onClearAllLocalData = vm::clearAllLocalData,
                                        onOpenAccessibilitySettings = vm::openAccessibilitySettings,
                                        onBuildDiagnosticReport = vm::buildDiagnosticReport,
                                        onReplayOnboarding = vm::replayOnboarding
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
