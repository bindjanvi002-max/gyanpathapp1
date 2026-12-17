package com.example.util

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

private const val TAG = "TutorVoicePlayer"

data class TtsPlaybackStatus(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val activeSpeechId: String? = null,
    val activeLanguage: AppLanguage = AppLanguage.EN,
)

class TutorVoicePlayer(context: Context) {

    private val appContext = context.applicationContext
    private val _status = MutableStateFlow(TtsPlaybackStatus())
    val status: StateFlow<TtsPlaybackStatus> = _status.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var initFailed = false

    private var pendingSpeakRequest: Triple<String, String, AppLanguage>? = null
    private var finalUtteranceKey: String? = null

    init {
        try {
            tts = TextToSpeech(appContext) { initStatus ->
                if (initStatus == TextToSpeech.SUCCESS) {
                    val engine = tts
                    engine?.setSpeechRate(0.95f)
                    engine?.setPitch(1.0f)
                    engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _status.update { it.copy(isSpeaking = true) }
                        }

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == null || utteranceId == finalUtteranceKey) {
                                _status.update {
                                    it.copy(isSpeaking = false, activeSpeechId = null)
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _status.update {
                                it.copy(isSpeaking = false, activeSpeechId = null)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            Log.w(TAG, "TTS utterance error code=$errorCode id=$utteranceId")
                            _status.update {
                                it.copy(isSpeaking = false, activeSpeechId = null)
                            }
                        }
                    })
                    _status.update { it.copy(isReady = true) }
                    pendingSpeakRequest?.let { (id, text, lang) ->
                        pendingSpeakRequest = null
                        speak(id, text, lang)
                    }
                } else {
                    initFailed = true
                    Log.w(TAG, "TextToSpeech initialization failed status=$initStatus")
                }
            }
        } catch (e: Exception) {
            initFailed = true
            Log.e(TAG, "Failed to create TextToSpeech engine", e)
        }
    }

    /**
     * Speaks [rawText] in [language] using Android TextToSpeech.
     * Returns null on success, or an actionable error message if the device cannot speak that language.
     */
    fun speak(
        speechId: String,
        rawText: String,
        language: AppLanguage
    ): String? {
        val cleanText = formatTextForSpeech(rawText, language)
        if (cleanText.isBlank()) return null

        val engine = tts
        if (initFailed) {
            return "Voice engine is unavailable on this device."
        }
        if (engine == null || !_status.value.isReady) {
            pendingSpeakRequest = Triple(speechId, cleanText, language)
            _status.update {
                it.copy(isSpeaking = true, activeSpeechId = speechId, activeLanguage = language)
            }
            return null
        }

        val resolvedLocale = resolveAvailableLocale(engine, language)
        if (resolvedLocale == null) {
            stop()
            return "Voice pack for ${language.nativeLabel} is not installed on this device. Please install it in Android Text-to-Speech settings."
        }

        engine.stop()
        engine.language = resolvedLocale
        val chunks = splitIntoSpeechChunks(cleanText, maxLen = 1400)
        if (chunks.isEmpty()) return null

        val lastKey = "${speechId}_${chunks.lastIndex}"
        finalUtteranceKey = lastKey
        _status.update {
            it.copy(isSpeaking = true, activeSpeechId = speechId, activeLanguage = language)
        }

        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val key = "${speechId}_$idx"
            val params = Bundle()
            engine.speak(chunk, mode, params, key)
        }
        return null
    }

    fun stop() {
        pendingSpeakRequest = null
        finalUtteranceKey = null
        runCatching { tts?.stop() }
        _status.update { it.copy(isSpeaking = false, activeSpeechId = null) }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun resolveAvailableLocale(engine: TextToSpeech, language: AppLanguage): Locale? {
        val candidates = when (language) {
            AppLanguage.EN -> listOf(Locale("en", "IN"), Locale.US, Locale.ENGLISH)
            AppLanguage.HI -> listOf(Locale("hi", "IN"), Locale("hi"))
            AppLanguage.MR -> listOf(Locale("mr", "IN"), Locale("mr"))
        }
        for (loc in candidates) {
            val avail = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                return loc
            }
        }
        return null
    }

    private fun splitIntoSpeechChunks(text: String, maxLen: Int): List<String> {
        if (text.length <= maxLen) return listOf(text)
        val result = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            val end = (start + maxLen).coerceAtMost(text.length)
            if (end == text.length) {
                result.add(text.substring(start).trim())
                break
            }
            val breakIdx = listOf(
                text.lastIndexOf('।', end),
                text.lastIndexOf('.', end),
                text.lastIndexOf('\n', end),
                text.lastIndexOf(',', end),
                text.lastIndexOf(' ', end)
            ).firstOrNull { it > start + 200 } ?: end
            result.add(text.substring(start, breakIdx).trim())
            start = breakIdx + 1
        }
        return result.filter { it.isNotEmpty() }
    }

    companion object {
        fun formatTextForSpeech(raw: String, language: AppLanguage): String {
            var s = raw
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace("•", ". ")
                .replace("→", when (language) {
                    AppLanguage.EN -> " gives "
                    AppLanguage.HI -> " से मिलता है "
                    AppLanguage.MR -> " म्हणजे "
                })
                .replace("±", if (language == AppLanguage.EN) " plus or minus " else " ± ")
                .replace("≠", if (language == AppLanguage.EN) " is not equal to " else " ≠ ")
                .replace("≤", if (language == AppLanguage.EN) " less than or equal to " else " ≤ ")
                .replace("≥", if (language == AppLanguage.EN) " greater than or equal to " else " ≥ ")
                .replace("π", " pi ")
                .replace("θ", " theta ")
                .replace("Δ", " delta ")

            s = when (language) {
                AppLanguage.EN -> s
                    .replace("²", " squared")
                    .replace("³", " cubed")
                    .replace("√", "square root of ")
                    .replace("×", " times ")
                    .replace("÷", " divided by ")
                AppLanguage.HI -> s
                    .replace("²", " वर्ग")
                    .replace("³", " घन")
                    .replace("√", "वर्गमूल ")
                    .replace("×", " गुणा ")
                    .replace("÷", " भाग ")
                AppLanguage.MR -> s
                    .replace("²", " वर्ग")
                    .replace("³", " घन")
                    .replace("√", "वर्गमूळ ")
                    .replace("×", " गुणिले ")
                    .replace("÷", " भागिले ")
            }
            return s.replace(Regex("\\s+"), " ").trim()
        }
    }
}
