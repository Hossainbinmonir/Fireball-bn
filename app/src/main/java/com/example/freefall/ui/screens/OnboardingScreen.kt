package com.example.freefall.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.freefall.R
import com.example.freefall.core.LocalStrings
import com.example.freefall.core.OnboardingStep
import com.example.freefall.core.ProviderKind
import com.example.freefall.data.UserPreferences
import com.example.freefall.ui.theme.FreefallColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    step: OnboardingStep,
    prefs: UserPreferences,
    accessibilityConnected: Boolean,
    firebaseConfigured: Boolean,
    ttsSupportNote: String?,
    onSelectStep: (OnboardingStep) -> Unit,
    onSelectProvider: (ProviderKind) -> Unit,
    onAcceptDisclosure: () -> Unit,
    onPreviewOffline: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onVoiceConfigChanged: (Boolean, Boolean, String) -> Unit,
    onUiLanguageChanged: (String) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var previewMessage by remember { mutableStateOf<String?>(null) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = s.stepOfTotal.format(step.stepNumber),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = prefs.uiLanguage == "bn",
                        onClick = { onUiLanguageChanged(if (prefs.uiLanguage == "bn") "en" else "bn") },
                        label = { Text(if (prefs.uiLanguage == "bn") "বাংলা / EN" else "EN / বাংলা") },
                        modifier = Modifier.testTag("onboarding_lang_toggle")
                    )
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = onComplete,
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text(s.skipSetup)
                    }
                }
            }

            LinearProgressIndicator(
                progress = { step.stepNumber / 5f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = FreefallColors.Canopy
            )

            when (step) {
                OnboardingStep.AGENT -> {
                    Image(
                        painter = painterResource(id = R.drawable.img_onboarding_altitude_1797532844345),
                        contentDescription = "Freefall Drop companion hovering over app interface layers",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(18.dp))
                    )
                    Text(text = s.onboardingTitle, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = s.onboardingSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val quickProviders = if (firebaseConfigured) {
                        listOf(
                            ProviderKind.GEMINI_AI,
                            ProviderKind.GROQ,
                            ProviderKind.GROK,
                            ProviderKind.CUSTOM_OPENAI,
                            ProviderKind.LOCAL_HEURISTIC,
                            ProviderKind.DEMO,
                            ProviderKind.OPENAI,
                            ProviderKind.OPENROUTER
                        )
                    } else {
                        listOf(
                            ProviderKind.LOCAL_HEURISTIC,
                            ProviderKind.GROQ,
                            ProviderKind.GROK,
                            ProviderKind.CUSTOM_OPENAI,
                            ProviderKind.OPENAI,
                            ProviderKind.ANTHROPIC,
                            ProviderKind.OPENROUTER,
                            ProviderKind.DEMO
                        )
                    }
                    quickProviders.forEach { provider ->
                        val selected = prefs.providerId == provider.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) FreefallColors.Canopy else MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectProvider(provider) }
                                .testTag("provider_option_${provider.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { onSelectProvider(provider) }
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        provider.summary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    val activeSelected = ProviderKind.entries.firstOrNull { it.id == prefs.providerId }
                    if (activeSelected != null && (activeSelected.needsKey || activeSelected.needsBaseUrl)) {
                        Text(
                            text = if (s.isBengali) {
                                "টিপস: সেটআপ শেষে Settings → AI মডেল ও ব্রেইন থেকে ${activeSelected.displayName}-এর API Key ও মডেল যাচাই করতে পারবেন।"
                            } else {
                                "Tip: You can enter & verify your ${activeSelected.displayName} API key and model in Settings → Models & Brain after setup."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = FreefallColors.Sky
                        )
                    }

                    Button(
                        onClick = { onSelectStep(OnboardingStep.DISCLOSURE) },
                        colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Canopy),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("onboarding_next_button")
                    ) {
                        Text(s.continueBtn, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = Color.White)
                    }
                }

                OnboardingStep.DISCLOSURE -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = FreefallColors.Canopy)
                        Spacer(Modifier.width(8.dp))
                        Text(s.disclosureTitle, style = MaterialTheme.typography.headlineMedium)
                    }
                    Text(
                        text = s.disclosureHeader,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(s.whatIsSentTitle, style = MaterialTheme.typography.titleMedium)
                            s.sentBullets.forEach { item ->
                                Text("• $item", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(s.whatStaysLocalTitle, style = MaterialTheme.typography.titleMedium)
                            s.localBullets.forEach { item ->
                                Text("• $item", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onPreviewOffline()
                            previewMessage = s.previewOfflineDone
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("disclosure_preview_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(s.previewOfflineBtn)
                    }
                    previewMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelLarge, color = FreefallColors.Landed)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { onSelectStep(OnboardingStep.AGENT) },
                            modifier = Modifier.height(50.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(s.backBtn)
                        }
                        Button(
                            onClick = onAcceptDisclosure,
                            colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Canopy),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("disclosure_agree_button")
                        ) {
                            Text(s.agreeBtn, color = Color.White)
                        }
                    }
                }

                OnboardingStep.PERMISSIONS -> {
                    Text(s.permissionsTitle, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = s.permissionsSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.AccessibilityNew,
                                contentDescription = null,
                                tint = if (accessibilityConnected) FreefallColors.Landed else FreefallColors.Canopy,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.accessibilityTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (accessibilityConnected) s.accessibilityConnectedDesc else s.accessibilityOptionalDesc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (accessibilityConnected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Connected", tint = FreefallColors.Landed)
                            } else {
                                OutlinedButton(
                                    onClick = onOpenAccessibilitySettings,
                                    modifier = Modifier.testTag("open_accessibility_settings_button")
                                ) { Text(s.enableBtn) }
                            }
                        }
                    }

                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (micGranted) FreefallColors.Landed else FreefallColors.Sky,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.micTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (micGranted) s.micGrantedDesc else s.micOptionalDesc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (micGranted) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Granted", tint = FreefallColors.Landed)
                            } else {
                                OutlinedButton(
                                    onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    modifier = Modifier.testTag("request_mic_permission_button")
                                ) { Text(s.allowBtn) }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { onSelectStep(OnboardingStep.DISCLOSURE) },
                            modifier = Modifier.height(50.dp)
                        ) { Text(s.backBtn) }
                        Button(
                            onClick = { onSelectStep(OnboardingStep.VOICE) },
                            colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Canopy),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("onboarding_permissions_next")
                        ) { Text(s.continueBtn, color = Color.White) }
                    }
                }

                OnboardingStep.VOICE -> {
                    Text(s.voiceTitle, style = MaterialTheme.typography.headlineMedium)
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(s.appUiLanguage, style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("bn" to "বাংলা", "en" to "English").forEach { (code, title) ->
                                    FilterChip(
                                        selected = prefs.uiLanguage == code,
                                        onClick = { onUiLanguageChanged(code) },
                                        label = { Text(title) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.voiceDictation, style = MaterialTheme.typography.titleMedium)
                                    Text(s.voiceDictationSub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = prefs.voiceEnabled,
                                    onCheckedChange = { onVoiceConfigChanged(it, prefs.spokenRepliesEnabled, prefs.voiceLanguageTag) }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.spokenReplies, style = MaterialTheme.typography.titleMedium)
                                    Text(s.spokenRepliesSub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = prefs.spokenRepliesEnabled,
                                    onCheckedChange = { onVoiceConfigChanged(prefs.voiceEnabled, it, prefs.voiceLanguageTag) }
                                )
                            }
                            Text(s.recognitionLanguage, style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "bn-BD" to "বাংলা (bn-BD)",
                                    "bn-IN" to "বাংলা (bn-IN)",
                                    "en-US" to "English (US)",
                                    "en-GB" to "English (UK)"
                                ).forEach { (tag, label) ->
                                    FilterChip(
                                        selected = prefs.voiceLanguageTag == tag,
                                        onClick = { onVoiceConfigChanged(prefs.voiceEnabled, prefs.spokenRepliesEnabled, tag) },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("voice_lang_$tag")
                                    )
                                }
                            }
                            if (!ttsSupportNote.isNullOrBlank()) {
                                Text(ttsSupportNote, style = MaterialTheme.typography.labelSmall, color = FreefallColors.Hold)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { onSelectStep(OnboardingStep.PERMISSIONS) },
                            modifier = Modifier.height(50.dp)
                        ) { Text(s.backBtn) }
                        Button(
                            onClick = { onSelectStep(OnboardingStep.PRACTICE) },
                            colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Canopy),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("onboarding_voice_next")
                        ) { Text(s.continueBtn, color = Color.White) }
                    }
                }

                OnboardingStep.PRACTICE -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = FreefallColors.Landed)
                        Spacer(Modifier.width(8.dp))
                        Text(s.readyToFlyTitle, style = MaterialTheme.typography.headlineMedium)
                    }
                    Text(text = s.readyToFlyDesc, style = MaterialTheme.typography.bodyLarge)
                    Button(
                        onClick = onComplete,
                        colors = ButtonDefaults.buttonColors(containerColor = FreefallColors.Canopy),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("onboarding_finish_button")
                    ) {
                        Text(s.openFreefallBtn, color = Color.White)
                    }
                }
            }
        }
    }
}
