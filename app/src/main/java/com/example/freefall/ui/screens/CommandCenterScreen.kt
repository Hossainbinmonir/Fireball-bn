package com.example.freefall.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.freefall.core.BuddyMood
import com.example.freefall.core.ConfirmPrompt
import com.example.freefall.core.DrawAnnotation
import com.example.freefall.core.HistoryStep
import com.example.freefall.core.LocalStrings
import com.example.freefall.core.PlannerUiState
import com.example.freefall.core.ProviderKind
import com.example.freefall.core.RunMode
import com.example.freefall.data.UserPreferences
import com.example.freefall.ui.SandboxState
import com.example.freefall.ui.components.ConfirmPill
import com.example.freefall.ui.components.DropCompanionBadge
import com.example.freefall.ui.components.LabelPill
import com.example.freefall.ui.theme.FreefallColors

@Composable
fun CommandCenterScreen(
    prefs: UserPreferences,
    commandInput: String,
    isAskMode: Boolean,
    isLiveActive: Boolean,
    targetSandboxOnly: Boolean,
    accessibilityConnected: Boolean,
    buddyMood: BuddyMood,
    buddyLabel: String,
    plannerState: PlannerUiState,
    confirmPrompt: ConfirmPrompt?,
    activeSteps: List<HistoryStep>,
    drawAnnotations: List<DrawAnnotation>,
    sandbox: SandboxState,
    isListeningVoice: Boolean,
    isSpeaking: Boolean = false,
    partialTranscript: String,
    voiceError: String?,
    onCommandInputChange: (String) -> Unit,
    onToggleAskMode: (Boolean) -> Unit,
    onToggleLive: (Boolean) -> Unit,
    onToggleTargetSandbox: (Boolean) -> Unit,
    onModeSelected: (RunMode) -> Unit,
    onRunClicked: () -> Unit,
    onStopClicked: () -> Unit,
    onStartMic: () -> Unit,
    onCancelConfirm: () -> Unit,
    onProceedConfirmNow: () -> Unit,
    onClearInk: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenModelSettings: () -> Unit,
    onSandboxSearch: (String) -> Unit,
    onSandboxNote: (String) -> Unit,
    onSandboxElementClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    var canDrawOverlays by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlays = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartMic()
    }
    val livePermissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micOk) onToggleLive(true)
    }

    val isBusy = buddyMood == BuddyMood.THINKING || buddyMood == BuddyMood.WORKING
    val provider = ProviderKind.entries.firstOrNull { it.id == prefs.providerId } ?: ProviderKind.LOCAL_HEURISTIC

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .then(if (prefs.reduceMotion) Modifier else Modifier.animateContentSize()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DropCompanionBadge(
                        mood = buddyMood,
                        reduceMotion = prefs.reduceMotion,
                        size = 40.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(s.appTitle, style = MaterialTheme.typography.titleMedium)
                            LabelPill(label = buddyLabel, mood = buddyMood)
                        }
                        Text(
                            text = "${provider.displayName} · ${if (targetSandboxOnly) s.sandboxTarget else s.crossAppTarget}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onToggleTargetSandbox(!targetSandboxOnly) },
                        modifier = Modifier.testTag("target_switch_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessibilityNew,
                            contentDescription = "Switch target between Sandbox and Cross-app Accessibility",
                            tint = if (!targetSandboxOnly && accessibilityConnected) FreefallColors.Landed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!targetSandboxOnly && !accessibilityConnected) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = s.enableAccessibilityBanner,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenAccessibilitySettings) {
                            Text(s.enableBtn)
                        }
                    }
                }
            }

            if (isLiveActive) {
                val liveStatusText = when {
                    isSpeaking -> s.liveHudSpeaking
                    isListeningVoice -> s.liveHudListening
                    else -> s.liveHudThinking
                }
                val liveAccent = when {
                    isSpeaking -> FreefallColors.Landed
                    isListeningVoice -> FreefallColors.Sky
                    else -> FreefallColors.Canopy
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = liveAccent.copy(alpha = 0.13f),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_voice_hud_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = liveAccent,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Rounded.RecordVoiceOver else Icons.Rounded.GraphicEq,
                                    contentDescription = s.liveHudTitle,
                                    tint = Color.White,
                                    modifier = Modifier.padding(9.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.liveHudTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = liveAccent
                                )
                                Text(
                                    text = liveStatusText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Button(
                                onClick = { onToggleLive(false) },
                                colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Cutaway),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("live_stop_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.liveHudStopBtn, color = Color.White)
                            }
                        }
                        if (partialTranscript.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "\"$partialTranscript\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                        Text(
                            text = s.liveHudHints,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val bubbleReady = accessibilityConnected || canDrawOverlays
                        if (bubbleReady) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = FreefallColors.Landed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = s.bubbleActiveNotice,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FreefallColors.Landed
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = s.bubblePermissionNotice,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FreefallColors.Hold,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        ).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { context.startActivity(intent) }
                                    },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("enable_bubble_overlay_button")
                                ) {
                                    Text(s.bubbleEnableBtn)
                                }
                            }
                        }
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mode_selector")
            ) {
                RunMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = prefs.mode == mode,
                        onClick = { onModeSelected(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = RunMode.entries.size),
                        modifier = Modifier.testTag("mode_button_${mode.name.lowercase()}")
                    ) {
                        Text(s.modeNames[mode] ?: mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = { onToggleAskMode(false) },
                                shape = CircleShape,
                                color = if (!isAskMode) FreefallColors.Canopy else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.testTag("action_tab_command")
                            ) {
                                Text(
                                    s.commandTab,
                                    color = if (!isAskMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                            Surface(
                                onClick = { onToggleAskMode(true) },
                                shape = CircleShape,
                                color = if (isAskMode) FreefallColors.Sky else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.testTag("action_tab_ask")
                            ) {
                                Text(
                                    s.askTab,
                                    color = if (isAskMode) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = if (isLiveActive) FreefallColors.Sky else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(s.liveLabel, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = isLiveActive,
                                onCheckedChange = { enable ->
                                    if (!enable) {
                                        onToggleLive(false)
                                    } else {
                                        val micGranted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        val notifNeeded = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) != PackageManager.PERMISSION_GRANTED
                                        when {
                                            !micGranted && notifNeeded -> livePermissionsLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.RECORD_AUDIO,
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                )
                                            )
                                            !micGranted -> livePermissionsLauncher.launch(
                                                arrayOf(Manifest.permission.RECORD_AUDIO)
                                            )
                                            notifNeeded -> livePermissionsLauncher.launch(
                                                arrayOf(Manifest.permission.POST_NOTIFICATIONS)
                                            )
                                            else -> onToggleLive(true)
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("live_mode_switch")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = if (isListeningVoice && partialTranscript.isNotBlank()) partialTranscript else commandInput,
                        onValueChange = onCommandInputChange,
                        placeholder = {
                            Text(if (isAskMode) s.askPlaceholder else s.commandPlaceholder)
                        },
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            focusManager.clearFocus()
                            onRunClicked()
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("command_input_field")
                    )

                    if (!voiceError.isNullOrBlank()) {
                        Text(voiceError, style = MaterialTheme.typography.labelSmall, color = FreefallColors.Cutaway)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) onStartMic()
                                else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (isListeningVoice) FreefallColors.Sky else MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("mic_button")
                        ) {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = "Push-to-talk voice input (${prefs.voiceLanguageTag})",
                                tint = if (isListeningVoice) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (isBusy) {
                            Button(
                                onClick = onStopClicked,
                                colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Cutaway),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("stop_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Text(s.stopBtn, color = Color.White)
                            }
                        } else {
                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    onRunClicked()
                                },
                                enabled = commandInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isAskMode) FreefallColors.Sky else FreefallColors.Canopy
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("run_command_button")
                            ) {
                                Text(if (isAskMode) s.askBtn else s.runBtn, color = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val chips = if (isAskMode) s.quickAskChips else s.quickCommandChips
                        chips.forEach { sample ->
                            AssistChip(
                                onClick = {
                                    onCommandInputChange(sample)
                                    onRunClicked()
                                },
                                label = { Text(sample) },
                                modifier = Modifier.testTag("quick_chip_${sample.hashCode()}")
                            )
                        }
                    }
                }
            }

            ConfirmPill(
                prompt = confirmPrompt,
                onCancel = onCancelConfirm,
                onProceedNow = onProceedConfirmNow
            )

            when (plannerState) {
                is PlannerUiState.Idle -> Unit
                is PlannerUiState.Loading -> {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${s.streamingFrom} ${provider.displayName}…",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                is PlannerUiState.Streaming -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(s.streamingTitle, style = MaterialTheme.typography.labelLarge, color = FreefallColors.Sky)
                            Text(plannerState.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                is PlannerUiState.Success -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.testTag("planner_success_card")
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (isAskMode) s.answerTitle else s.resultTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = FreefallColors.Landed
                                )
                                if (drawAnnotations.isNotEmpty()) {
                                    TextButton(onClick = onClearInk) {
                                        Icon(Icons.Rounded.Clear, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.clearInk)
                                    }
                                }
                            }
                            Text(plannerState.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                is PlannerUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("planner_error_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = plannerState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(
                                onClick = onOpenModelSettings,
                                modifier = Modifier.testTag("error_open_settings_button")
                            ) {
                                Text(
                                    text = if (s.isBengali) "AI মডেল / কাস্টম API সেটিংস খুলুন" else "Open AI Model / Custom API Settings"
                                )
                            }
                        }
                    }
                }
                is PlannerUiState.Running -> Unit
            }

            if (activeSteps.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.stepTrace, style = MaterialTheme.typography.labelLarge)
                        activeSteps.forEach { step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${step.command} — ${step.detail}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = step.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        step.blockedBySafety -> FreefallColors.Cutaway
                                        step.confirmed -> FreefallColors.Hold
                                        else -> FreefallColors.Landed
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (!prefs.compactMode) {
                PracticeSandboxCard(
                    sandbox = sandbox,
                    annotations = drawAnnotations,
                    onSearchChange = onSandboxSearch,
                    onNoteChange = onSandboxNote,
                    onElementClick = onSandboxElementClick
                )
            }
        }
    }
}
