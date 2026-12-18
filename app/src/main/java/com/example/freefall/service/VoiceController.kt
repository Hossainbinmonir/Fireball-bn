package com.example.freefall.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

sealed interface ListenResult {
    data class Transcript(val text: String) : ListenResult
    data class TransientSilence(val message: String) : ListenResult
    data class FatalError(val message: String) : ListenResult
    data object Cancelled : ListenResult
}

class VoiceController(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var currentLangTag = "bn-BD"
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _ttsSupportNote = MutableStateFlow<String?>(null)
    val ttsSupportNote: StateFlow<String?> = _ttsSupportNote.asStateFlow()

    fun initTts(languageTag: String = "bn-BD") {
        currentLangTag = languageTag
        if (tts != null) {
            setLanguage(languageTag)
            return
        }
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(Unit) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(Unit) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(Unit) }
                    }
                })
                setLanguage(currentLangTag)
            }
        }
    }

    fun setLanguage(languageTag: String) {
        currentLangTag = languageTag
        if (!ttsReady) return
        val locale = Locale.forLanguageTag(languageTag)
        val avail = tts?.isLanguageAvailable(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (avail >= TextToSpeech.LANG_AVAILABLE) {
            tts?.language = locale
            _ttsSupportNote.value = null
        } else {
            _ttsSupportNote.value =
                "ডিভাইসে $languageTag TTS ভয়েস প্যাক ইনস্টল করা নেই (কমান্ড টেক্সট ও সিস্টেম রিকগনিশন তবুও কাজ করবে)।"
        }
    }

    fun speak(text: String) {
        if (!ttsReady || text.isBlank()) return
        val id = "freefall_${System.currentTimeMillis()}"
        _isSpeaking.value = true
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    suspend fun speakAndWait(text: String, timeoutMs: Long = 16_000L) {
        if (!ttsReady || text.isBlank()) return
        val id = "freefall_${System.currentTimeMillis()}_${text.hashCode()}"
        val done = CompletableDeferred<Unit>()
        pendingUtterances[id] = done
        _isSpeaking.value = true
        val queued = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        if (!queued) {
            pendingUtterances.remove(id)
            _isSpeaking.value = false
            return
        }
        try {
            withTimeoutOrNull(timeoutMs) {
                done.await()
            }
        } finally {
            pendingUtterances.remove(id)
            _isSpeaking.value = false
        }
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        _isSpeaking.value = false
        pendingUtterances.values.forEach { it.complete(Unit) }
        pendingUtterances.clear()
    }

    fun startListening(languageTag: String, onFinalResult: (String) -> Unit) {
        startListeningInternal(languageTag) { result ->
            if (result is ListenResult.Transcript) {
                onFinalResult(result.text)
            }
        }
    }

    suspend fun listenOnce(languageTag: String): ListenResult {
        val deferred = CompletableDeferred<ListenResult>()
        withContext(Dispatchers.Main) {
            startListeningInternal(languageTag) { result ->
                if (!deferred.isCompleted) deferred.complete(result)
            }
        }
        return try {
            deferred.await()
        } catch (t: Throwable) {
            withContext(Dispatchers.Main) { stopListening() }
            throw t
        }
    }

    private fun startListeningInternal(languageTag: String, onComplete: (ListenResult) -> Unit) {
        mainHandler.post {
            _voiceError.value = null
            _partialTranscript.value = ""
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                val msg = "এই ডিভাইসে স্পিচ রিকগনিশন সার্ভিস পাওয়া যায়নি।"
                _voiceError.value = msg
                onComplete(ListenResult.FatalError(msg))
                return@post
            }
            stopListeningNow()
            try {
                var finished = false
                fun finish(result: ListenResult) {
                    if (finished) return
                    finished = true
                    _isListening.value = false
                    _partialTranscript.value = ""
                    onComplete(result)
                }

                val sr = SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        _isListening.value = false
                    }

                    override fun onError(error: Int) {
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "কোনো কথা বোঝা যায়নি — আবার বলুন।"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইক্রোফোন পারমিশন প্রয়োজন।"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "সময় শেষ হয়ে গেছে — আবার বলুন।"
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                                "$languageTag অফলাইন ভয়েস প্যাক ডাউনলোড করা নেই।"
                            else -> "ভয়েস ইনপুট ত্রুটি ($error)।"
                        }
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> finish(ListenResult.TransientSilence(msg))
                            SpeechRecognizer.ERROR_CLIENT -> finish(ListenResult.Cancelled)
                            else -> {
                                _voiceError.value = msg
                                finish(ListenResult.FatalError(msg))
                            }
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (text.isNotBlank()) {
                            finish(ListenResult.Transcript(text))
                        } else {
                            finish(ListenResult.TransientSilence("কোনো কথা বোঝা যায়নি — আবার বলুন।"))
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) _partialTranscript.value = partial
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                _isListening.value = true
                sr.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                val msg = e.localizedMessage ?: "ভয়েস রিকগনিশন চালু করা যায়নি।"
                _voiceError.value = msg
                onComplete(ListenResult.FatalError(msg))
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopListeningNow() }
    }

    private fun stopListeningNow() {
        _isListening.value = false
        _partialTranscript.value = ""
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    fun clearVoiceError() {
        _voiceError.value = null
    }

    fun release() {
        stopSpeaking()
        mainHandler.post { stopListeningNow() }
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }
}
