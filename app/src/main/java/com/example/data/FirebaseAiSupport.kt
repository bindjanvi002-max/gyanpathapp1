package com.example.data

import com.example.ai.InvalidGeminiApiKeyException
import com.example.ai.MissingGeminiApiKeyException
import com.example.ai.QuotaExceededException
import com.example.ai.RequestTimeoutException
import com.example.ai.ResponseStoppedException
import com.example.ai.ServerException
import com.example.model.AppLanguage
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Shared Direct Gemini resilience, error classification, and trilingual (EN / HI / MR)
 * user-facing error formatting across every AI engine. Zero Firebase App Check dependency.
 */
object FirebaseAiSupport {

    private val NON_RETRYABLE_STATUS_REGEX = Regex("\\b(?:401|403)\\b")
    private val TRANSIENT_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")

    private val AUTH_KEYWORDS = listOf(
        "permission_denied",
        "permission denied",
        "unauthenticated",
        "api key not valid",
        "api_key_invalid",
        "gemini_api_key is missing"
    )

    private val TRANSIENT_PHRASES = listOf(
        "unavailable",
        "overloaded",
        "high demand",
        "resource exhausted",
        "resource_exhausted",
        "quota",
        "rate limit",
        "too many requests",
        "deadline exceeded",
        "timed out",
        "timeout",
        "temporarily",
        "connection reset",
        "empty response",
        "empty analysis",
        "no valid questions"
    )

    fun messageChain(error: Throwable?): String {
        if (error == null) return ""
        return generateSequence(error) { it.cause }
            .mapNotNull { t ->
                val simple = t.javaClass.simpleName
                val msg = t.message?.trim().orEmpty()
                if (msg.isNotEmpty()) "$simple: $msg" else simple
            }
            .joinToString(" | ")
    }

    fun isMissingApiKeyError(error: Throwable?): Boolean {
        if (error == null) return false
        return generateSequence(error) { it.cause }.any { it is MissingGeminiApiKeyException } ||
            "gemini_api_key is missing" in messageChain(error).lowercase()
    }

    fun isInvalidApiKeyError(error: Throwable?): Boolean {
        if (error == null) return false
        if (isMissingApiKeyError(error)) return false
        val chain = messageChain(error).lowercase()
        return generateSequence(error) { it.cause }.any { it is InvalidGeminiApiKeyException } ||
            "api key not valid" in chain ||
            "api_key_invalid" in chain ||
            "\\b401\\b".toRegex().containsMatchIn(chain) ||
            "\\b403\\b".toRegex().containsMatchIn(chain)
    }

    fun isNonRetryableClientOrAuthError(error: Throwable?): Boolean {
        if (error == null) return false
        if (isMissingApiKeyError(error) || isInvalidApiKeyError(error)) return true
        val chain = messageChain(error).lowercase()
        if (NON_RETRYABLE_STATUS_REGEX.containsMatchIn(chain)) return true
        return AUTH_KEYWORDS.any { it in chain }
    }

    fun isTransientAiFailure(error: Throwable?): Boolean {
        if (error == null) return false
        if (isNonRetryableClientOrAuthError(error)) return false
        val causeSeq = generateSequence(error) { it.cause }
        if (causeSeq.any {
                it is TimeoutCancellationException ||
                    it is RequestTimeoutException ||
                    it is QuotaExceededException ||
                    it is ResponseStoppedException ||
                    it is ServerException
            }
        ) {
            return true
        }
        val chain = messageChain(error).lowercase()
        return TRANSIENT_STATUS_REGEX.containsMatchIn(chain) ||
            TRANSIENT_PHRASES.any { it in chain }
    }

    /**
     * Pass-through wrapper preserved so all AI repositories remain clean without App Check.
     */
    suspend fun <T> executeWithAppCheckRefresh(
        @Suppress("UNUSED_PARAMETER") tag: String,
        block: suspend () -> T
    ): T = block()
}

object AiErrorFormatter {

    fun format(
        error: Throwable?,
        language: AppLanguage = AppLanguage.EN,
        fallback: String? = null
    ): String {
        val chain = FirebaseAiSupport.messageChain(error)
        val lower = chain.lowercase()

        if (FirebaseAiSupport.isMissingApiKeyError(error)) {
            return when (language) {
                AppLanguage.HI ->
                    "Gemini API कुंजी सेट नहीं है। कृपया AI Studio के Secrets पैनल में GEMINI_API_KEY जोड़ें और ऐप को दोबारा बिल्ड करें।"
                AppLanguage.MR ->
                    "Gemini API की सेट केलेली नाही. कृपया AI Studio च्या Secrets पॅनेलमध्ये GEMINI_API_KEY जोडा आणि अॅप पुन्हा बिल्ड करा."
                AppLanguage.EN ->
                    "Gemini API key is not configured. Add GEMINI_API_KEY in the Secrets panel in AI Studio and rebuild the APK."
            }
        }

        if (FirebaseAiSupport.isInvalidApiKeyError(error)) {
            return when (language) {
                AppLanguage.HI ->
                    "Gemini API कुंजी अमान्य है या अनुमति नहीं है (401/403)। कृपया AI Studio के Secrets पैनल में GEMINI_API_KEY की जाँच करें।"
                AppLanguage.MR ->
                    "Gemini API की अवैध आहे किंवा परवानगी नाही (401/403). कृपया AI Studio च्या Secrets पॅनेलमध्ये GEMINI_API_KEY तपासा."
                AppLanguage.EN ->
                    "Gemini API key was rejected (401/403). Please verify your GEMINI_API_KEY in the Secrets panel in AI Studio."
            }
        }

        val hasTimeout = generateSequence(error) { it.cause }.any {
            it is TimeoutCancellationException || it is RequestTimeoutException
        } || "timed out" in lower || "timeout" in lower || "deadline exceeded" in lower

        if (hasTimeout) {
            return when (language) {
                AppLanguage.HI -> "AI प्रतिक्रिया में समय सीमा समाप्त हो गई। कृपया स्पष्ट फ़ोटो या छोटे इनपुट के साथ पुनः प्रयास करें।"
                AppLanguage.MR -> "AI प्रतिसादाची वेळ संपली. कृपया स्पष्ट फोटो किंवा लहान इनपुटसह पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "AI request timed out. Please retry with a clearer photo or switch off Deep Reasoning for faster response."
            }
        }

        val hasQuota = generateSequence(error) { it.cause }.any { it is QuotaExceededException } ||
            "\\b429\\b".toRegex().containsMatchIn(lower) ||
            "resource exhausted" in lower ||
            "resource_exhausted" in lower ||
            "quota" in lower ||
            "rate limit" in lower

        if (hasQuota) {
            return when (language) {
                AppLanguage.HI -> "AI सेवा अभी बहुत व्यस्त है। कृपया कुछ सेकंड प्रतीक्षा करके पुनः प्रयास करें।"
                AppLanguage.MR -> "AI सेवा सध्या खूप व्यस्त आहे. कृपया काही सेकंद थांबून पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "AI service is currently busy due to high demand. Please wait a few seconds and retry."
            }
        }

        if ("\\b(?:500|502|503|504)\\b".toRegex().containsMatchIn(lower) || "unavailable" in lower || "overloaded" in lower) {
            return when (language) {
                AppLanguage.HI -> "AI सर्वर अस्थायी रूप से अनुपलब्ध है। कृपया थोड़ी देर में पुनः प्रयास करें।"
                AppLanguage.MR -> "AI सर्व्हर तात्पुरता उपलब्ध नाही. कृपया थोड्या वेळाने पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "AI server is temporarily unavailable. Please try again shortly."
            }
        }

        if ("\\b413\\b".toRegex().containsMatchIn(lower) || "too large" in lower || "payload" in lower || "exceeds" in lower) {
            return when (language) {
                AppLanguage.HI -> "अपलोड की गई फ़ाइल का आकार बहुत बड़ा है। कृपया कम पेज या छोटी PDF चुनें।"
                AppLanguage.MR -> "अपलोड केलेल्या फाइलचा आकार खूप मोठा आहे. कृपया कमी पाने किंवा लहान PDF निवडा."
                AppLanguage.EN -> "The uploaded pages or PDF are too large. Please upload fewer pages or a smaller file."
            }
        }

        if ("\\b400\\b".toRegex().containsMatchIn(lower) || "invalid_argument" in lower) {
            return when (language) {
                AppLanguage.HI -> "AI अनुरोध मान्य नहीं हो सका। कृपया इनपुट जांचकर पुनः प्रयास करें।"
                AppLanguage.MR -> "AI विनंती स्वीकारता आली नाही. कृपया इनपुट तपासून पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "The AI request could not be processed. Please simplify or check your input and retry."
            }
        }

        if ("unable to resolve host" in lower || "unknownhost" in lower || "network" in lower || "failed to connect" in lower || "connectexception" in lower) {
            return when (language) {
                AppLanguage.HI -> "इंटरनेट कनेक्शन नहीं है। कृपया नेटवर्क जांचकर पुनः प्रयास करें।"
                AppLanguage.MR -> "इंटरनेट कनेक्शन नाही. कृपया नेटवर्क तपासून पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "No internet connection detected. Please check your network and retry."
            }
        }

        val cleanLeaf = generateSequence(error) { it.cause }
            .mapNotNull { it.localizedMessage?.trim() }
            .lastOrNull { it.isNotBlank() && !it.startsWith("com.google.") && it.length <= 220 }

        return cleanLeaf ?: fallback ?: when (language) {
            AppLanguage.HI -> "कुछ गलत हो गया। कृपया पुनः प्रयास करें।"
            AppLanguage.MR -> "काहीतरी चूक झाली. कृपया पुन्हा प्रयत्न करा."
            AppLanguage.EN -> "Something went wrong. Please try again."
        }
    }
}
