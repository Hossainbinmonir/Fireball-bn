package com.example.freefall.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.freefall.core.AppNote
import com.example.freefall.core.ProviderKind
import com.example.freefall.core.Redact
import com.example.freefall.core.RunMode
import com.example.freefall.core.TaskRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private val Context.freefallDataStore by preferencesDataStore(name = "freefall_settings")

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val disclosureAccepted: Boolean = false,
    val mode: RunMode = RunMode.DRIVE,
    val providerId: String = ProviderKind.GEMINI_AI.id,
    val customModelName: String = "",
    val customBaseUrl: String = ProviderKind.CUSTOM_OPENAI.defaultBaseUrl,
    val ollamaUrl: String = "http://127.0.0.1:11434",
    val confirmDelaySeconds: Int = 5,
    val confirmEveryAction: Boolean = false,
    val voiceEnabled: Boolean = true,
    val spokenRepliesEnabled: Boolean = true,
    val voiceLanguageTag: String = "bn-BD",
    val uiLanguage: String = "bn",
    val reduceMotion: Boolean = false,
    val highContrast: Boolean = false,
    val compactMode: Boolean = false,
    val memoryFacts: List<String> = emptyList(),
    val appNotes: List<AppNote> = emptyList()
)

class FreefallStorage(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val keyPrefs by lazy {
        context.getSharedPreferences("freefall_provider_keys", Context.MODE_PRIVATE)
    }

    private val historyFile by lazy { File(context.filesDir, "freefall_history.json") }

    val firebaseConfigured: Boolean by lazy { isFirebaseAiConfigured(context) }

    private val defaultProviderId: String
        get() = if (firebaseConfigured) ProviderKind.GEMINI_AI.id else ProviderKind.LOCAL_HEURISTIC.id

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DISCLOSURE_ACCEPTED = booleanPreferencesKey("disclosure_accepted")
        val RUN_MODE = stringPreferencesKey("run_mode")
        val PROVIDER_ID = stringPreferencesKey("provider_id")
        val CUSTOM_MODEL = stringPreferencesKey("custom_model")
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val OLLAMA_URL = stringPreferencesKey("ollama_url")
        val CONFIRM_DELAY = intPreferencesKey("confirm_delay")
        val CONFIRM_EVERY = booleanPreferencesKey("confirm_every")
        val VOICE_ENABLED = booleanPreferencesKey("voice_enabled")
        val SPOKEN_REPLIES = booleanPreferencesKey("spoken_replies")
        val VOICE_LANG = stringPreferencesKey("voice_lang")
        val UI_LANG = stringPreferencesKey("ui_lang")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val COMPACT_MODE = booleanPreferencesKey("compact_mode")
        val MEMORY_JSON = stringPreferencesKey("memory_facts_json")
        val NOTES_JSON = stringPreferencesKey("app_notes_json")
    }

    val preferencesFlow: Flow<UserPreferences> = context.freefallDataStore.data.map { prefs ->
        val mode = prefs[Keys.RUN_MODE]?.let { name ->
            RunMode.entries.firstOrNull { it.name == name }
        } ?: RunMode.DRIVE

        val memoryList = prefs[Keys.MEMORY_JSON]?.let {
            runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
        } ?: emptyList()

        val notesList = prefs[Keys.NOTES_JSON]?.let {
            runCatching { json.decodeFromString<List<AppNote>>(it) }.getOrNull()
        } ?: emptyList()

        val savedProvider = prefs[Keys.PROVIDER_ID] ?: defaultProviderId
        val activeProvider = ProviderKind.entries.firstOrNull { it.id == savedProvider }
            ?: ProviderKind.LOCAL_HEURISTIC

        UserPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            disclosureAccepted = prefs[Keys.DISCLOSURE_ACCEPTED] ?: false,
            mode = mode,
            providerId = activeProvider.id,
            customModelName = getProviderModel(activeProvider.id).ifBlank {
                if (prefs[Keys.PROVIDER_ID] == null) "" else (prefs[Keys.CUSTOM_MODEL] ?: "")
            },
            customBaseUrl = getProviderBaseUrl(activeProvider.id).ifBlank {
                prefs[Keys.CUSTOM_BASE_URL] ?: activeProvider.defaultBaseUrl
            },
            ollamaUrl = prefs[Keys.OLLAMA_URL] ?: "http://127.0.0.1:11434",
            confirmDelaySeconds = (prefs[Keys.CONFIRM_DELAY] ?: 5).coerceIn(1, 10),
            confirmEveryAction = prefs[Keys.CONFIRM_EVERY] ?: false,
            voiceEnabled = prefs[Keys.VOICE_ENABLED] ?: true,
            spokenRepliesEnabled = prefs[Keys.SPOKEN_REPLIES] ?: true,
            voiceLanguageTag = prefs[Keys.VOICE_LANG] ?: "bn-BD",
            uiLanguage = prefs[Keys.UI_LANG] ?: "bn",
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
            highContrast = prefs[Keys.HIGH_CONTRAST] ?: false,
            compactMode = prefs[Keys.COMPACT_MODE] ?: false,
            memoryFacts = memoryList,
            appNotes = notesList
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.freefallDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setDisclosureAccepted(accepted: Boolean) {
        context.freefallDataStore.edit { it[Keys.DISCLOSURE_ACCEPTED] = accepted }
    }

    suspend fun setMode(mode: RunMode) {
        context.freefallDataStore.edit { it[Keys.RUN_MODE] = mode.name }
    }

    suspend fun setProvider(providerId: String, customModel: String? = null, customBaseUrl: String? = null) {
        if (customModel != null) {
            setProviderModel(providerId, customModel)
        }
        if (customBaseUrl != null) {
            setProviderBaseUrl(providerId, customBaseUrl)
        }
        val resolvedModel = customModel?.trim() ?: getProviderModel(providerId)
        val resolvedUrl = customBaseUrl?.trim() ?: getProviderBaseUrl(providerId)
        context.freefallDataStore.edit {
            it[Keys.PROVIDER_ID] = providerId
            it[Keys.CUSTOM_MODEL] = resolvedModel
            it[Keys.CUSTOM_BASE_URL] = resolvedUrl
        }
    }

    suspend fun setOllamaUrl(url: String) {
        setProviderBaseUrl(ProviderKind.OLLAMA.id, url)
        context.freefallDataStore.edit { it[Keys.OLLAMA_URL] = url.trim() }
    }

    fun getProviderModel(providerId: String): String =
        keyPrefs.getString("model_$providerId", "").orEmpty()

    fun setProviderModel(providerId: String, model: String) {
        keyPrefs.edit().putString("model_$providerId", model.trim()).commit()
    }

    fun getProviderBaseUrl(providerId: String): String =
        keyPrefs.getString("url_$providerId", "").orEmpty()

    fun setProviderBaseUrl(providerId: String, url: String) {
        keyPrefs.edit().putString("url_$providerId", url.trim()).commit()
    }

    suspend fun setSafetyConfig(delaySeconds: Int, confirmEvery: Boolean) {
        context.freefallDataStore.edit {
            it[Keys.CONFIRM_DELAY] = delaySeconds.coerceIn(1, 10)
            it[Keys.CONFIRM_EVERY] = confirmEvery
        }
    }

    suspend fun setVoiceConfig(enabled: Boolean, spokenReplies: Boolean, langTag: String) {
        context.freefallDataStore.edit {
            it[Keys.VOICE_ENABLED] = enabled
            it[Keys.SPOKEN_REPLIES] = spokenReplies
            it[Keys.VOICE_LANG] = langTag
        }
    }

    suspend fun setUiLanguage(langCode: String) {
        context.freefallDataStore.edit {
            it[Keys.UI_LANG] = if (langCode == "en") "en" else "bn"
        }
    }

    suspend fun setAccessibilityDisplay(reduceMotion: Boolean, highContrast: Boolean, compactMode: Boolean) {
        context.freefallDataStore.edit {
            it[Keys.REDUCE_MOTION] = reduceMotion
            it[Keys.HIGH_CONTRAST] = highContrast
            it[Keys.COMPACT_MODE] = compactMode
        }
    }

    suspend fun addMemoryFact(fact: String) {
        val clean = Redact.scrub(fact.trim())
        if (clean.isEmpty()) return
        context.freefallDataStore.edit { prefs ->
            val current = prefs[Keys.MEMORY_JSON]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
            }.orEmpty()
            val updated = (listOf(clean) + current.filterNot { it == clean }).take(30)
            prefs[Keys.MEMORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removeMemoryFact(fact: String) {
        context.freefallDataStore.edit { prefs ->
            val current = prefs[Keys.MEMORY_JSON]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
            }.orEmpty()
            prefs[Keys.MEMORY_JSON] = json.encodeToString(current.filterNot { it == fact })
        }
    }

    suspend fun clearAllMemoryAndNotes() {
        context.freefallDataStore.edit { prefs ->
            prefs.remove(Keys.MEMORY_JSON)
            prefs.remove(Keys.NOTES_JSON)
        }
    }

    suspend fun upsertAppNote(appName: String, note: String) {
        val cleanApp = appName.trim()
        val cleanNote = Redact.scrub(note.trim())
        if (cleanApp.isEmpty()) return
        context.freefallDataStore.edit { prefs ->
            val current = prefs[Keys.NOTES_JSON]?.let {
                runCatching { json.decodeFromString<List<AppNote>>(it) }.getOrNull()
            }.orEmpty().filterNot { it.appName.equals(cleanApp, ignoreCase = true) }
            val updated = if (cleanNote.isEmpty()) {
                current
            } else {
                listOf(AppNote(cleanApp, cleanNote)) + current
            }
            prefs[Keys.NOTES_JSON] = json.encodeToString(updated.take(40))
        }
    }

    fun getProviderApiKey(providerId: String): String =
        keyPrefs.getString("key_$providerId", "").orEmpty()

    fun setProviderApiKey(providerId: String, key: String) {
        keyPrefs.edit().putString("key_$providerId", key.trim()).commit()
    }

    fun hasProviderApiKey(providerId: String): Boolean =
        getProviderApiKey(providerId).isNotBlank()

    suspend fun loadHistory(): List<TaskRecord> = withContext(Dispatchers.IO) {
        if (!historyFile.exists()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<TaskRecord>>(historyFile.readText())
        }.getOrDefault(emptyList())
    }

    suspend fun saveHistory(records: List<TaskRecord>) = withContext(Dispatchers.IO) {
        val trimmed = records.take(150)
        val tmp = File(context.filesDir, "freefall_history.json.tmp")
        tmp.writeText(json.encodeToString(trimmed))
        if (!tmp.renameTo(historyFile)) {
            historyFile.writeText(tmp.readText())
            tmp.delete()
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        if (historyFile.exists()) historyFile.delete()
    }
}
