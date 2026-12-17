package com.example

import com.example.ai.ContentPart
import com.example.ai.DirectGemini
import com.example.ai.GeminiHttpException
import com.example.ai.InvalidGeminiApiKeyException
import com.example.ai.MissingGeminiApiKeyException
import com.example.ai.QuotaExceededException
import com.example.ai.RequestTimeoutException
import com.example.ai.ResponseStoppedException
import com.example.ai.Schema
import com.example.ai.ServerException
import com.example.ai.ThinkingLevel
import com.example.ai.content
import com.example.ai.generationConfig
import com.example.ai.thinkingConfig
import com.example.data.AiErrorFormatter
import com.example.data.FirebaseAiSupport
import com.example.model.AppLanguage
import com.example.model.Timestamp
import com.example.util.PaperAnalysisUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DirectGeminiAndLocalPersistenceTest {

    private val originalProvider = DirectGemini.apiKeyProvider

    @After
    fun tearDown() {
        DirectGemini.apiKeyProvider = originalProvider
    }

    @Test
    fun `api key configuration check rejects blank and placeholder values`() {
        assertFalse(DirectGemini.isApiKeyConfigured(""))
        assertFalse(DirectGemini.isApiKeyConfigured("   "))
        assertFalse(DirectGemini.isApiKeyConfigured("YOUR_GEMINI_API_KEY"))
        assertFalse(DirectGemini.isApiKeyConfigured("your_custom_placeholder"))
        assertTrue(DirectGemini.isApiKeyConfigured("AIzaSyTestKey1234567890"))
    }

    @Test
    fun `requireApiKey throws MissingGeminiApiKeyException when unconfigured`() {
        DirectGemini.apiKeyProvider = { "YOUR_GEMINI_API_KEY" }
        try {
            DirectGemini.requireApiKey()
            fail("Expected MissingGeminiApiKeyException")
        } catch (e: MissingGeminiApiKeyException) {
            assertTrue(e.message.orEmpty().contains("GEMINI_API_KEY"))
        }

        DirectGemini.apiKeyProvider = { "  AIzaSyRealKeyExample  " }
        assertEquals("AIzaSyRealKeyExample", DirectGemini.requireApiKey())
    }

    @Test
    fun `mapHttpFailure classifies auth quota server and generic HTTP status codes`() {
        val e401 = DirectGemini.mapHttpFailure(401, "Unauthorized")
        assertTrue(e401 is InvalidGeminiApiKeyException)

        val e403 = DirectGemini.mapHttpFailure(403, "API key expired")
        assertTrue(e403 is InvalidGeminiApiKeyException)

        val e400InvalidKey = DirectGemini.mapHttpFailure(400, "API key not valid. Please pass a valid API key.")
        assertTrue(e400InvalidKey is InvalidGeminiApiKeyException)

        val e429 = DirectGemini.mapHttpFailure(429, "Resource exhausted")
        assertTrue(e429 is QuotaExceededException)

        val e503 = DirectGemini.mapHttpFailure(503, "Service unavailable")
        assertTrue(e503 is ServerException)

        val e404 = DirectGemini.mapHttpFailure(404, "Model not found")
        assertTrue(e404 is GeminiHttpException)
        assertEquals(404, (e404 as GeminiHttpException).httpCode)
    }

    @Test
    fun `AiErrorFormatter produces trilingual messages for missing and invalid Gemini API key`() {
        val missing = MissingGeminiApiKeyException("Missing GEMINI_API_KEY")
        val invalid = InvalidGeminiApiKeyException("HTTP 403: invalid key")

        assertTrue(FirebaseAiSupport.isMissingApiKeyError(missing))
        assertTrue(FirebaseAiSupport.isInvalidApiKeyError(invalid))

        val enMissing = AiErrorFormatter.format(missing, AppLanguage.EN)
        val hiMissing = AiErrorFormatter.format(missing, AppLanguage.HI)
        val mrMissing = AiErrorFormatter.format(missing, AppLanguage.MR)
        assertTrue(enMissing.contains("GEMINI_API_KEY"))
        assertTrue(hiMissing.contains("GEMINI_API_KEY"))
        assertTrue(mrMissing.contains("GEMINI_API_KEY"))

        val enInvalid = AiErrorFormatter.format(invalid, AppLanguage.EN)
        assertTrue(enInvalid.contains("rejected") || enInvalid.contains("GEMINI_API_KEY"))
        assertFalse(enInvalid.contains("App Check", ignoreCase = true))

        val timeoutMsg = AiErrorFormatter.format(RequestTimeoutException("timeout"), AppLanguage.EN)
        assertTrue(timeoutMsg.contains("timed out", ignoreCase = true))

        val safetyMsg = AiErrorFormatter.format(ResponseStoppedException("SAFETY"), AppLanguage.EN)
        assertTrue(safetyMsg.contains("safety", ignoreCase = true))
    }

    @Test
    fun `PaperAnalysisUtils humanizes missing API key cleanly without mentioning App Check`() {
        val msgEn = PaperAnalysisUtils.humanizeAnalysisError(
            MissingGeminiApiKeyException("GEMINI_API_KEY missing"),
            AppLanguage.EN
        )
        assertTrue(msgEn.contains("GEMINI_API_KEY"))
        assertFalse(msgEn.contains("App Check", ignoreCase = true))
        assertFalse(msgEn.contains("Google Sign-In", ignoreCase = true))
    }

    @Test
    fun `DirectGemini DSL builders construct schema generationConfig and multimodal content`() {
        val schema = Schema.obj(
            properties = mapOf(
                "answer" to Schema.string("Final answer"),
                "confidence" to Schema.double(),
                "tags" to Schema.array(Schema.string())
            ),
            optionalProperties = listOf("confidence")
        )
        val cfg = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            temperature = 0.2f
            maxOutputTokens = 2048
            thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
        }
        val prompt = content("user") {
            text("Solve x + 2 = 5")
            inlineData(byteArrayOf(1, 2, 3), "image/jpeg")
        }

        assertEquals("application/json", cfg.responseMimeType)
        assertEquals(ThinkingLevel.LOW, cfg.thinkingConfig?.thinkingLevel)
        assertEquals("user", prompt.role)
        assertEquals(2, prompt.parts.size)
        assertTrue(prompt.parts[0] is ContentPart.Text)
        assertTrue(prompt.parts[1] is ContentPart.InlineData)
    }

    @Test
    fun `LocalTimestamp preserves epoch milliseconds date conversion and sorting order`() {
        val earlierMs = 1_700_000_000_123L
        val laterMs = 1_700_000_050_456L

        val t1 = Timestamp.fromEpochMillis(earlierMs)
        val t2 = Timestamp.fromEpochMillis(laterMs)

        assertEquals(earlierMs, t1.toEpochMillis())
        assertEquals(laterMs, t2.toEpochMillis())
        assertEquals(earlierMs, t1.toDate().time)
        assertTrue(t1 < t2)
        assertTrue(Timestamp.now().seconds > 1_700_000_000L)
    }

    @Test
    fun `normalizeThinkingConfig prevents MINIMAL or uncapped HIGH thinking on gemini-4-hydrogen`() {
        val promoted = DirectGemini.normalizeThinkingConfig(
            modelName = "gemini-4-hydrogen",
            config = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
        )
        assertEquals(ThinkingLevel.LOW, promoted?.thinkingLevel)

        val cappedDefault = DirectGemini.normalizeThinkingConfig(
            modelName = "gemini-4-hydrogen",
            config = null
        )
        assertEquals(ThinkingLevel.LOW, cappedDefault?.thinkingLevel)

        val flashLiteMinimal = DirectGemini.normalizeThinkingConfig(
            modelName = "gemini-3.5-flash-lite",
            config = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
        )
        assertEquals(ThinkingLevel.MINIMAL, flashLiteMinimal?.thinkingLevel)

        val flashLiteLow = DirectGemini.normalizeThinkingConfig(
            modelName = "gemini-3.5-flash-lite",
            config = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
        )
        assertEquals(ThinkingLevel.LOW, flashLiteLow?.thinkingLevel)
    }

    @Test
    fun `isNonRetryableClientOrAuthError aborts on auth errors but allows model failover on HTTP 400`() {
        val model400 = GeminiHttpException(400, "HTTP 400: Invalid schema constraint for this model")
        assertFalse(FirebaseAiSupport.isNonRetryableClientOrAuthError(model400))

        val invalidKey400 = DirectGemini.mapHttpFailure(400, "API key not valid. Please pass a valid API key.")
        assertTrue(FirebaseAiSupport.isNonRetryableClientOrAuthError(invalidKey400))

        val unauth401 = DirectGemini.mapHttpFailure(401, "Unauthorized")
        assertTrue(FirebaseAiSupport.isNonRetryableClientOrAuthError(unauth401))

        val forbidden403 = DirectGemini.mapHttpFailure(403, "Permission denied")
        assertTrue(FirebaseAiSupport.isNonRetryableClientOrAuthError(forbidden403))

        val missingKey = MissingGeminiApiKeyException("GEMINI_API_KEY is missing")
        assertTrue(FirebaseAiSupport.isNonRetryableClientOrAuthError(missingKey))
    }

    @Test
    fun `parseTutorStreamOutput and formatLiveTutorPreview extract formula and subject without failing on plain text`() {
        val raw = """
            Let's solve this step by step:
            1. Given mass m = 2 kg and acceleration a = 3 m/s².
            2. Multiply mass and acceleration: F = 2 × 3 = 6 N.

            Key Formula: F = m × a
            Subject: Physics
        """.trimIndent()

        val livePreview = com.example.data.GeminiAcademicSuiteRepository.formatLiveTutorPreview(raw)
        assertFalse(livePreview.contains("Subject: Physics"))
        assertTrue(livePreview.contains("F = 2 × 3 = 6 N"))

        val parsed = com.example.data.GeminiAcademicSuiteRepository.parseTutorStreamOutput(raw, "JEE")
        assertEquals("Physics", parsed.subjectHint)
        assertEquals("F = m × a", parsed.takeawayFormula)
        assertTrue(parsed.replyText.contains("Multiply mass and acceleration"))
        assertFalse(parsed.replyText.contains("Subject:"))
        assertFalse(parsed.replyText.contains("Key Formula:"))

        // Plain Hindi/Marathi reply with no footer markers still parses cleanly without throwing
        val plainHindi = "न्यूटन का दूसरा नियम बताता है कि बल (F) = द्रव्यमान (m) × त्वरण (a)।"
        val parsedHindi = com.example.data.GeminiAcademicSuiteRepository.parseTutorStreamOutput(plainHindi, "NEET")
        assertEquals(plainHindi, parsedHindi.replyText)
        assertEquals("NEET", parsedHindi.subjectHint)
        assertEquals("", parsedHindi.takeawayFormula)
    }
}
