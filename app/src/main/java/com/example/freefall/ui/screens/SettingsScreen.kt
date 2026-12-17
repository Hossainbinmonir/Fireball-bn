package com.example.freefall.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.freefall.core.LocalStrings
import com.example.freefall.core.ProviderKind
import com.example.freefall.data.UserPreferences
import com.example.freefall.ui.theme.FreefallColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    accessibilityConnected: Boolean,
    firebaseConfigured: Boolean,
    keyVerifyStatus: String?,
    ttsSupportNote: String?,
    getSavedKey: (String) -> String,
    hasSavedKey: (String) -> Boolean,
    getSavedModel: (String) -> String,
    getSavedBaseUrl: (String) -> String,
    onSelectProvider: (ProviderKind, String?, String?) -> Unit,
    onSaveAndVerifyKey: (ProviderKind, String, String, String, String) -> Unit,
    onSafetyChange: (Int, Boolean) -> Unit,
    onVoiceChange: (Boolean, Boolean, String) -> Unit,
    onUiLanguageChange: (String) -> Unit,
    onDisplayChange: (Boolean, Boolean, Boolean) -> Unit,
    onRemoveMemory: (String) -> Unit,
    onSaveAppNote: (String, String) -> Unit,
    onClearAllLocalData: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onBuildDiagnosticReport: () -> String,
    onReplayOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val activeProvider = ProviderKind.entries.firstOrNull { it.id == prefs.providerId } ?: ProviderKind.LOCAL_HEURISTIC
    var apiKeyDraft by remember(activeProvider.id) { mutableStateOf(getSavedKey(activeProvider.id)) }
    var showApiKey by remember(activeProvider.id) { mutableStateOf(false) }
    var customModelDraft by remember(activeProvider.id, prefs.customModelName) {
        mutableStateOf(getSavedModel(activeProvider.id).ifBlank { prefs.customModelName })
    }
    var customUrlDraft by remember(activeProvider.id, prefs.customBaseUrl) {
        mutableStateOf(getSavedBaseUrl(activeProvider.id).ifBlank { activeProvider.defaultBaseUrl })
    }
    var ollamaDraft by remember(prefs.ollamaUrl) { mutableStateOf(prefs.ollamaUrl) }
    var noteAppDraft by remember { mutableStateOf("") }
    var noteBodyDraft by remember { mutableStateOf("") }
    var copiedReportNotice by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SettingsSection(s.settingsGeneral) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.settingsAccessibility, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (accessibilityConnected) s.connected else s.disabledSandboxWorks,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (accessibilityConnected) FreefallColors.Landed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = onOpenAccessibilitySettings, modifier = Modifier.height(48.dp)) {
                        Text(s.systemSettings)
                    }
                }
                ToggleRow(
                    title = s.reduceMotion,
                    subtitle = s.reduceMotionSub,
                    checked = prefs.reduceMotion,
                    onCheckedChange = { onDisplayChange(it, prefs.highContrast, prefs.compactMode) }
                )
                ToggleRow(
                    title = s.highContrast,
                    subtitle = s.highContrastSub,
                    checked = prefs.highContrast,
                    onCheckedChange = { onDisplayChange(prefs.reduceMotion, it, prefs.compactMode) }
                )
                ToggleRow(
                    title = s.compactView,
                    subtitle = s.compactViewSub,
                    checked = prefs.compactMode,
                    onCheckedChange = { onDisplayChange(prefs.reduceMotion, prefs.highContrast, it) }
                )
            }

            SettingsSection(s.settingsModels) {
                ProviderKind.entries.forEach { provider ->
                    val selected = prefs.providerId == provider.id
                    val savedKeyExists = hasSavedKey(provider.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectProvider(provider, null, null) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onSelectProvider(provider, null, null) }
                        )
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                                if (savedKeyExists) {
                                    Text(
                                        text = if (s.isBengali) "Key সেভড" else "Key saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FreefallColors.Landed
                                    )
                                } else if (provider == ProviderKind.GEMINI_AI && !firebaseConfigured) {
                                    Text(
                                        text = if (s.isBengali) "CI টোকেন নেই" else "No CI token",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FreefallColors.Hold
                                    )
                                }
                            }
                            Text(
                                "${provider.defaultModel} · ${provider.summary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (activeProvider == ProviderKind.GEMINI_AI && !firebaseConfigured) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (s.isBengali) {
                                "এই APK-তে Firebase প্রজেক্ট কনফিগ নেই, তাই Gemini নিলে Invalid Token আসতে পারে। Groq, Grok, Custom AI API অথবা Local Heuristic বেছে নিন।"
                            } else {
                                "This APK does not include Firebase project config, so Gemini may hit Invalid Token. Choose Groq, Grok, Custom AI API, or Local Heuristic."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (activeProvider.needsKey || activeProvider.needsBaseUrl) {
                    if (activeProvider == ProviderKind.CUSTOM_OPENAI) {
                        Text(
                            text = if (s.isBengali) "দ্রুত প্রিসেট (Custom API):" else "Quick endpoint presets:",
                            style = MaterialTheme.typography.labelMedium
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                Triple("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
                                Triple("Grok (xAI)", "https://api.x.ai/v1", "grok-3-mini"),
                                Triple("Together", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
                                Triple("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
                                Triple("Gemini REST", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
                                Triple("Local", "http://127.0.0.1:1234/v1", "local-model")
                            ).forEach { (label, url, model) ->
                                FilterChip(
                                    selected = customUrlDraft.trim().equals(url, ignoreCase = true),
                                    onClick = {
                                        customUrlDraft = url
                                        customModelDraft = model
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = customUrlDraft,
                            onValueChange = { customUrlDraft = it },
                            label = { Text(if (s.isBengali) "কাস্টম API Base URL" else "Custom API Base URL") },
                            placeholder = { Text("https://api.groq.com/openai/v1") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_api_url_field")
                        )
                    } else if (activeProvider == ProviderKind.OLLAMA) {
                        OutlinedTextField(
                            value = ollamaDraft,
                            onValueChange = { ollamaDraft = it },
                            label = { Text("Ollama Server URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (activeProvider != ProviderKind.OLLAMA) {
                        val keyLabel = if (activeProvider == ProviderKind.CUSTOM_OPENAI) {
                            "${activeProvider.displayName} API Key (optional for local)"
                        } else {
                            "${activeProvider.displayName} API Key (stored locally)"
                        }
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it },
                            label = { Text(keyLabel) },
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showApiKey) "Hide API key" else "Show API key"
                                    )
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("provider_api_key_field")
                        )
                    }

                    OutlinedTextField(
                        value = customModelDraft,
                        onValueChange = { customModelDraft = it },
                        label = { Text(if (s.isBengali) "মডেল আইডি (ঐচ্ছিক)" else "Model ID (optional)") },
                        placeholder = { Text(activeProvider.defaultModel) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_model_id_field")
                    )

                    if (activeProvider.presetModels.size > 1) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeProvider.presetModels.forEach { preset ->
                                FilterChip(
                                    selected = customModelDraft.trim() == preset,
                                    onClick = { customModelDraft = preset },
                                    label = { Text(preset) }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveAndVerifyKey(
                                    activeProvider,
                                    apiKeyDraft,
                                    customUrlDraft,
                                    customModelDraft,
                                    ollamaDraft
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Canopy),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("save_verify_key_button")
                        ) {
                            Text(s.saveVerify, color = Color.White)
                        }
                    }
                    if (!keyVerifyStatus.isNullOrBlank()) {
                        Text(keyVerifyStatus, style = MaterialTheme.typography.labelLarge, color = FreefallColors.Sky)
                    }
                }
            }

            SettingsSection(s.settingsSafety) {
                Text(
                    text = s.confirmCountdownFmt.format(prefs.confirmDelaySeconds),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = s.safetyDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = prefs.confirmDelaySeconds.toFloat(),
                    onValueChange = { onSafetyChange(it.roundToInt().coerceIn(1, 10), prefs.confirmEveryAction) },
                    valueRange = 1f..10f,
                    steps = 8,
                    modifier = Modifier.testTag("safety_delay_slider")
                )
                ToggleRow(
                    title = s.confirmEveryAction,
                    subtitle = s.confirmEveryActionSub,
                    checked = prefs.confirmEveryAction,
                    onCheckedChange = { onSafetyChange(prefs.confirmDelaySeconds, it) }
                )
            }

            SettingsSection(s.settingsVoice) {
                Text(s.appUiLanguage, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("bn" to "বাংলা", "en" to "English").forEach { (code, title) ->
                        FilterChip(
                            selected = prefs.uiLanguage == code,
                            onClick = { onUiLanguageChange(code) },
                            label = { Text(title) },
                            modifier = Modifier.testTag("settings_ui_lang_$code")
                        )
                    }
                }

                ToggleRow(
                    title = s.voiceDictation,
                    subtitle = s.voiceDictationSub,
                    checked = prefs.voiceEnabled,
                    onCheckedChange = { onVoiceChange(it, prefs.spokenRepliesEnabled, prefs.voiceLanguageTag) }
                )
                ToggleRow(
                    title = s.spokenReplies,
                    subtitle = s.spokenRepliesSub,
                    checked = prefs.spokenRepliesEnabled,
                    onCheckedChange = { onVoiceChange(prefs.voiceEnabled, it, prefs.voiceLanguageTag) }
                )

                Text(s.recognitionLanguage, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "bn-BD" to "বাংলা (bn-BD)",
                        "bn-IN" to "বাংলা (bn-IN)",
                        "en-US" to "English (US)",
                        "en-GB" to "English (UK)",
                        "es-ES" to "Español",
                        "fr-FR" to "Français"
                    ).forEach { (tag, label) ->
                        FilterChip(
                            selected = prefs.voiceLanguageTag == tag,
                            onClick = { onVoiceChange(prefs.voiceEnabled, prefs.spokenRepliesEnabled, tag) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("settings_voice_lang_$tag")
                        )
                    }
                }
                if (!ttsSupportNote.isNullOrBlank()) {
                    Text(ttsSupportNote, style = MaterialTheme.typography.labelSmall, color = FreefallColors.Hold)
                }
            }

            SettingsSection(s.settingsPrivacy) {
                Text("${s.appNotesTitle} (${prefs.appNotes.size})", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteAppDraft,
                        onValueChange = { noteAppDraft = it },
                        label = { Text(s.appNameLabel) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = noteBodyDraft,
                        onValueChange = { noteBodyDraft = it },
                        label = { Text(s.hintLabel) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (noteAppDraft.isNotBlank() && noteBodyDraft.isNotBlank()) {
                            onSaveAppNote(noteAppDraft, noteBodyDraft)
                            noteAppDraft = ""
                            noteBodyDraft = ""
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(s.saveNoteBtn)
                }

                prefs.appNotes.forEach { n ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${n.appName}: ${n.note}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (prefs.memoryFacts.isNotEmpty()) {
                    Text(s.savedMemoryTitle, style = MaterialTheme.typography.titleMedium)
                    prefs.memoryFacts.forEach { fact ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(fact, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onRemoveMemory(fact) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove memory fact")
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(onBuildDiagnosticReport()))
                            copiedReportNotice = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_diagnostics_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(s.copyReportBtn)
                    }
                    OutlinedButton(
                        onClick = onClearAllLocalData,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clear_local_data_button")
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = FreefallColors.Cutaway)
                        Spacer(Modifier.width(6.dp))
                        Text(s.wipeDataBtn, color = FreefallColors.Cutaway)
                    }
                }
                if (copiedReportNotice) {
                    Text(s.copiedReportNotice, style = MaterialTheme.typography.labelSmall, color = FreefallColors.Landed)
                }
            }

            SettingsSection(s.settingsAbout) {
                Text("${s.appTitle} Android · v0.3.0", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = s.aboutDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onReplayOnboarding,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("replay_onboarding_button")
                ) {
                    Text(s.replayOnboardingBtn)
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = FreefallColors.Canopy)
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
