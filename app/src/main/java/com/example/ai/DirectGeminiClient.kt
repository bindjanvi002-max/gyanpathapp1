package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "DirectGeminiClient"
private const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

class MissingGeminiApiKeyException(message: String) : IllegalStateException(message)
class InvalidGeminiApiKeyException(message: String) : IllegalStateException(message)
class QuotaExceededException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class RequestTimeoutException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class ResponseStoppedException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class ServerException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
class GeminiHttpException(val httpCode: Int, message: String) : RuntimeException(message)

enum class ThinkingLevel(val wireValue: String) {
    MINIMAL("MINIMAL"),
    LOW("LOW"),
    MEDIUM("MEDIUM"),
    HIGH("HIGH")
}

data class ThinkingConfig(
    val thinkingLevel: ThinkingLevel? = null,
    val thinkingBudget: Int? = null
)

class ThinkingConfigBuilder {
    var thinkingLevel: ThinkingLevel? = null
    var thinkingBudget: Int? = null

    fun build(): ThinkingConfig = ThinkingConfig(
        thinkingLevel = thinkingLevel,
        thinkingBudget = thinkingBudget
    )
}

fun thinkingConfig(block: ThinkingConfigBuilder.() -> Unit): ThinkingConfig =
    ThinkingConfigBuilder().apply(block).build()

data class Schema(
    val type: String,
    val description: String? = null,
    val nullable: Boolean = false,
    val enumValues: List<String>? = null,
    val items: Schema? = null,
    val properties: Map<String, Schema>? = null,
    val optionalProperties: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", type)
        if (!description.isNullOrBlank()) put("description", description)
        if (nullable) put("nullable", true)
        if (!enumValues.isNullOrEmpty()) {
            put("enum", JSONArray().apply { enumValues.forEach { put(it) } })
        }
        if (items != null) {
            put("items", items.toJson())
        }
        if (properties != null) {
            val propsJson = JSONObject()
            val optionalSet = optionalProperties.toSet()
            val requiredArr = JSONArray()
            properties.forEach { (key, schema) ->
                propsJson.put(key, schema.toJson())
                if (key !in optionalSet) requiredArr.put(key)
            }
            put("properties", propsJson)
            if (requiredArr.length() > 0) put("required", requiredArr)
        }
    }

    companion object {
        fun obj(
            properties: Map<String, Schema>,
            optionalProperties: List<String> = emptyList(),
            description: String? = null,
            nullable: Boolean = false
        ): Schema = Schema(
            type = "OBJECT",
            description = description,
            nullable = nullable,
            properties = properties,
            optionalProperties = optionalProperties
        )

        fun array(
            items: Schema,
            description: String? = null,
            nullable: Boolean = false
        ): Schema = Schema(
            type = "ARRAY",
            description = description,
            nullable = nullable,
            items = items
        )

        fun string(description: String? = null, nullable: Boolean = false): Schema =
            Schema(type = "STRING", description = description, nullable = nullable)

        fun integer(description: String? = null, nullable: Boolean = false): Schema =
            Schema(type = "INTEGER", description = description, nullable = nullable)

        fun double(description: String? = null, nullable: Boolean = false): Schema =
            Schema(type = "NUMBER", description = description, nullable = nullable)

        fun boolean(description: String? = null, nullable: Boolean = false): Schema =
            Schema(type = "BOOLEAN", description = description, nullable = nullable)

        fun enumeration(
            values: List<String>,
            description: String? = null,
            nullable: Boolean = false
        ): Schema = Schema(
            type = "STRING",
            description = description,
            nullable = nullable,
            enumValues = values
        )
    }
}

data class GenerationConfig(
    val responseMimeType: String? = null,
    val responseSchema: Schema? = null,
    val maxOutputTokens: Int? = null,
    val temperature: Float? = null,
    val topP: Float? = null,
    val topK: Int? = null,
    val thinkingConfig: ThinkingConfig? = null
)

class GenerationConfigBuilder {
    var responseMimeType: String? = null
    var responseSchema: Schema? = null
    var maxOutputTokens: Int? = null
    var temperature: Float? = null
    var topP: Float? = null
    var topK: Int? = null
    var thinkingConfig: ThinkingConfig? = null

    fun build(): GenerationConfig = GenerationConfig(
        responseMimeType = responseMimeType,
        responseSchema = responseSchema,
        maxOutputTokens = maxOutputTokens,
        temperature = temperature,
        topP = topP,
        topK = topK,
        thinkingConfig = thinkingConfig
    )
}

fun generationConfig(block: GenerationConfigBuilder.() -> Unit): GenerationConfig =
    GenerationConfigBuilder().apply(block).build()

sealed class Tool {
    data object GoogleSearch : Tool()

    fun toJson(): JSONObject = when (this) {
        GoogleSearch -> JSONObject().put("google_search", JSONObject())
    }

    companion object {
        fun googleSearch(): Tool = GoogleSearch
    }
}

sealed class ContentPart {
    data class Text(val text: String) : ContentPart()
    data class InlineData(val bytes: ByteArray, val mimeType: String) : ContentPart()

    fun toJson(): JSONObject = when (this) {
        is Text -> JSONObject().put("text", text)
        is InlineData -> JSONObject().put(
            "inline_data",
            JSONObject()
                .put("mime_type", mimeType)
                .put("data", encodeBase64(bytes))
        )
    }
}

data class Content(
    val role: String = "user",
    val parts: List<ContentPart>
) {
    fun toJson(includeRole: Boolean = true): JSONObject = JSONObject().apply {
        if (includeRole && role.isNotBlank()) put("role", role)
        put("parts", JSONArray().apply { parts.forEach { put(it.toJson()) } })
    }
}

class ContentBuilder(private val role: String) {
    private val parts = mutableListOf<ContentPart>()

    fun text(value: String) {
        parts.add(ContentPart.Text(value))
    }

    fun inlineData(bytes: ByteArray, mimeType: String) {
        parts.add(ContentPart.InlineData(bytes, mimeType))
    }

    fun image(bitmap: Bitmap) {
        val maxDim = 1280
        val target = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val scale = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
            val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
            runCatching { Bitmap.createScaledBitmap(bitmap, w, h, true) }.getOrDefault(bitmap)
        } else {
            bitmap
        }
        val baos = ByteArrayOutputStream()
        target.compress(Bitmap.CompressFormat.JPEG, 76, baos)
        if (target !== bitmap && !target.isRecycled) {
            runCatching { target.recycle() }
        }
        parts.add(ContentPart.InlineData(baos.toByteArray(), "image/jpeg"))
    }

    fun build(): Content = Content(role = role, parts = parts.toList())
}

fun content(role: String = "user", block: ContentBuilder.() -> Unit): Content =
    ContentBuilder(role).apply(block).build()

data class WebGroundingChunk(
    val uri: String? = null,
    val title: String? = null,
    val domain: String? = null
)

data class GroundingChunk(
    val web: WebGroundingChunk? = null
)

data class GroundingMetadata(
    val webSearchQueries: List<String> = emptyList(),
    val groundingChunks: List<GroundingChunk> = emptyList()
)

data class Candidate(
    val text: String? = null,
    val finishReason: String? = null,
    val groundingMetadata: GroundingMetadata? = null
)

data class GenerateContentResponse(
    val text: String? = null,
    val candidates: List<Candidate> = emptyList()
)

object DirectGemini {
    @Volatile
    var apiKeyProvider: () -> String = { BuildConfig.GEMINI_API_KEY }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build()
    }

    fun isApiKeyConfigured(rawKey: String = apiKeyProvider()): Boolean {
        val trimmed = rawKey.trim()
        return trimmed.isNotEmpty() &&
            !trimmed.equals("YOUR_GEMINI_API_KEY", ignoreCase = true) &&
            !trimmed.startsWith("YOUR_", ignoreCase = true)
    }

    fun requireApiKey(): String {
        val key = apiKeyProvider().trim()
        if (!isApiKeyConfigured(key)) {
            throw MissingGeminiApiKeyException(
                "GEMINI_API_KEY is missing. Add GEMINI_API_KEY in the Secrets panel in AI Studio and rebuild."
            )
        }
        return key
    }

    fun generativeModel(
        modelName: String,
        generationConfig: GenerationConfig? = null,
        tools: List<Tool>? = null,
        systemInstruction: Content? = null
    ): GenerativeModel = GenerativeModel(
        modelName = modelName,
        generationConfig = generationConfig,
        tools = tools.orEmpty(),
        systemInstruction = systemInstruction
    )

    /**
     * Ensures model-compatible thinking settings so a request never triggers an avoidable
     * HTTP 400 or silently reverts to gemini-4-hydrogen's slow default HIGH thinking level.
     */
    internal fun normalizeThinkingConfig(
        modelName: String,
        config: ThinkingConfig?
    ): ThinkingConfig? {
        val isHydrogen = modelName.contains("hydrogen", ignoreCase = true)
        if (config == null) {
            return if (isHydrogen) ThinkingConfig(thinkingLevel = ThinkingLevel.LOW) else null
        }
        if (isHydrogen && config.thinkingLevel == ThinkingLevel.MINIMAL) {
            return config.copy(thinkingLevel = ThinkingLevel.LOW)
        }
        return config
    }

    internal fun buildRequestPayload(
        contents: List<Content>,
        generationConfig: GenerationConfig?,
        tools: List<Tool>,
        systemInstruction: Content?,
        includeThinkingConfig: Boolean = true,
        modelName: String = ""
    ): JSONObject = JSONObject().apply {
        if (systemInstruction != null && systemInstruction.parts.isNotEmpty()) {
            put("system_instruction", systemInstruction.toJson(includeRole = false))
        }
        put("contents", JSONArray().apply {
            contents.forEach { put(it.toJson(includeRole = true)) }
        })
        if (tools.isNotEmpty()) {
            put("tools", JSONArray().apply {
                tools.forEach { put(it.toJson()) }
            })
        }
        val effectiveThinking = if (includeThinkingConfig) {
            normalizeThinkingConfig(modelName, generationConfig?.thinkingConfig)
        } else {
            null
        }
        if (generationConfig != null || effectiveThinking != null) {
            val cfg = JSONObject()
            if (generationConfig != null) {
                if (!generationConfig.responseMimeType.isNullOrBlank()) {
                    cfg.put("responseMimeType", generationConfig.responseMimeType)
                }
                if (generationConfig.responseSchema != null) {
                    cfg.put("responseSchema", generationConfig.responseSchema.toJson())
                }
                if (generationConfig.maxOutputTokens != null) {
                    cfg.put("maxOutputTokens", generationConfig.maxOutputTokens)
                }
                if (generationConfig.temperature != null) {
                    cfg.put("temperature", generationConfig.temperature.toDouble())
                }
                if (generationConfig.topP != null) {
                    cfg.put("topP", generationConfig.topP.toDouble())
                }
                if (generationConfig.topK != null) {
                    cfg.put("topK", generationConfig.topK)
                }
            }
            if (effectiveThinking != null) {
                val tc = JSONObject()
                effectiveThinking.thinkingLevel?.let { tc.put("thinkingLevel", it.wireValue) }
                effectiveThinking.thinkingBudget?.let { tc.put("thinkingBudget", it) }
                if (tc.length() > 0) cfg.put("thinkingConfig", tc)
            }
            if (cfg.length() > 0) put("generationConfig", cfg)
        }
    }

    internal fun parseResponseJson(rawJson: String): GenerateContentResponse {
        val root = JSONObject(rawJson)
        val promptFeedback = root.optJSONObject("promptFeedback")
        val blockReason = promptFeedback?.optString("blockReason")?.trim().orEmpty()
        val candidatesArr = root.optJSONArray("candidates")

        if ((candidatesArr == null || candidatesArr.length() == 0) && blockReason.isNotEmpty()) {
            throw ResponseStoppedException("Response blocked by safety filter: $blockReason")
        }

        val candidates = mutableListOf<Candidate>()
        if (candidatesArr != null) {
            for (i in 0 until candidatesArr.length()) {
                val cObj = candidatesArr.optJSONObject(i) ?: continue
                val finishReason = cObj.optString("finishReason").trim().ifEmpty { null }
                val contentObj = cObj.optJSONObject("content")
                val partsArr = contentObj?.optJSONArray("parts")
                val textBuilder = StringBuilder()
                if (partsArr != null) {
                    for (p in 0 until partsArr.length()) {
                        val pObj = partsArr.optJSONObject(p) ?: continue
                        if (pObj.optBoolean("thought", false)) continue
                        val t = pObj.optString("text", "")
                        if (t.isNotEmpty()) textBuilder.append(t)
                    }
                }
                val groundingObj = cObj.optJSONObject("groundingMetadata")
                val grounding = groundingObj?.let(::parseGroundingMetadata)
                val cText = textBuilder.toString().ifEmpty { null }
                candidates.add(Candidate(text = cText, finishReason = finishReason, groundingMetadata = grounding))
            }
        }

        val primaryText = candidates.firstOrNull()?.text
        val firstFinish = candidates.firstOrNull()?.finishReason
        if (primaryText.isNullOrEmpty() && firstFinish in setOf("SAFETY", "RECITATION", "PROHIBITED_CONTENT", "BLOCKLIST")) {
            throw ResponseStoppedException("Response stopped due to $firstFinish")
        }

        return GenerateContentResponse(text = primaryText, candidates = candidates)
    }

    private fun parseGroundingMetadata(obj: JSONObject): GroundingMetadata {
        val queries = mutableListOf<String>()
        val queriesArr = obj.optJSONArray("webSearchQueries")
        if (queriesArr != null) {
            for (i in 0 until queriesArr.length()) {
                val q = queriesArr.optString(i).trim()
                if (q.isNotEmpty()) queries.add(q)
            }
        }
        val chunks = mutableListOf<GroundingChunk>()
        val chunksArr = obj.optJSONArray("groundingChunks")
        if (chunksArr != null) {
            for (i in 0 until chunksArr.length()) {
                val chObj = chunksArr.optJSONObject(i) ?: continue
                val webObj = chObj.optJSONObject("web") ?: continue
                val uri = webObj.optString("uri").trim().ifEmpty { null }
                val title = webObj.optString("title").trim().ifEmpty { null }
                val domain = webObj.optString("domain").trim().ifEmpty {
                    uri?.let { runCatching { URI(it).host?.removePrefix("www.") }.getOrNull() }
                }
                chunks.add(GroundingChunk(web = WebGroundingChunk(uri = uri, title = title, domain = domain)))
            }
        }
        return GroundingMetadata(webSearchQueries = queries, groundingChunks = chunks)
    }

    internal fun mapHttpFailure(code: Int, errorBody: String): Exception {
        val parsedMessage = runCatching {
            JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("").ifBlank { errorBody.take(300) }

        val lower = parsedMessage.lowercase()
        val detail = "HTTP $code: $parsedMessage".trim()

        if (code == 400 && ("api key not valid" in lower || "api_key_invalid" in lower)) {
            return InvalidGeminiApiKeyException(detail)
        }
        if (code == 401 || code == 403) {
            return InvalidGeminiApiKeyException(detail)
        }
        if (code == 429) {
            return QuotaExceededException(detail)
        }
        if (code in 500..599) {
            return ServerException(detail)
        }
        return GeminiHttpException(code, detail)
    }
}

class GenerativeModel(
    val modelName: String,
    private val generationConfig: GenerationConfig? = null,
    private val tools: List<Tool> = emptyList(),
    private val systemInstruction: Content? = null
) {
    suspend fun generateContent(prompt: String): GenerateContentResponse =
        generateContent(content("user") { text(prompt) })

    suspend fun generateContent(prompt: Content): GenerateContentResponse =
        executeGenerateContent(listOf(prompt))

    fun generateContentStream(prompt: String): Flow<GenerateContentResponse> =
        generateContentStream(content("user") { text(prompt) })

    fun generateContentStream(prompt: Content): Flow<GenerateContentResponse> =
        executeGenerateContentStream(listOf(prompt))

    fun startChat(history: List<Content> = emptyList()): DirectChat =
        DirectChat(model = this, initialHistory = history)

    internal suspend fun executeGenerateContent(contents: List<Content>): GenerateContentResponse {
        val apiKey = DirectGemini.requireApiKey()
        val url = "$GEMINI_API_BASE_URL/$modelName:generateContent"

        return withContext(Dispatchers.IO) {
            var includeThinking = true
            var attempts = 0
            while (true) {
                attempts++
                val payload = DirectGemini.buildRequestPayload(
                    contents = contents,
                    generationConfig = generationConfig,
                    tools = tools,
                    systemInstruction = systemInstruction,
                    includeThinkingConfig = includeThinking,
                    modelName = modelName
                ).toString()

                val request = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                try {
                    val (code, bodyText) = awaitCallBody(request)
                    if (code in 200..299) {
                        return@withContext DirectGemini.parseResponseJson(bodyText)
                    }
                    if (code == 400 && includeThinking && attempts == 1 && isThinkingConfigError(bodyText)) {
                        Log.w(TAG, "Model $modelName rejected thinkingConfig; retrying without thinkingConfig")
                        includeThinking = false
                        continue
                    }
                    throw DirectGemini.mapHttpFailure(code, bodyText)
                } catch (e: SocketTimeoutException) {
                    throw RequestTimeoutException("Gemini request timed out", e)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            throw IllegalStateException("Unreachable")
        }
    }

    internal fun executeGenerateContentStream(contents: List<Content>): Flow<GenerateContentResponse> = flow {
        val apiKey = DirectGemini.requireApiKey()
        val url = "$GEMINI_API_BASE_URL/$modelName:streamGenerateContent?alt=sse"
        var includeThinking = true
        var attempts = 0

        while (true) {
            attempts++
            currentCoroutineContext().ensureActive()
            val payload = DirectGemini.buildRequestPayload(
                contents = contents,
                generationConfig = generationConfig,
                tools = tools,
                systemInstruction = systemInstruction,
                includeThinkingConfig = includeThinking,
                modelName = modelName
            ).toString()

            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .header("Accept", "text/event-stream")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val call = DirectGemini.httpClient.newCall(request)
            var shouldRetryWithoutThinking = false

            try {
                val response = awaitCallResponse(call)
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        if (resp.code == 400 && includeThinking && attempts == 1 && isThinkingConfigError(errBody)) {
                            Log.w(TAG, "Stream model $modelName rejected thinkingConfig; retrying without thinkingConfig")
                            includeThinking = false
                            shouldRetryWithoutThinking = true
                        } else {
                            throw DirectGemini.mapHttpFailure(resp.code, errBody)
                        }
                    } else {
                        val source = resp.body?.source() ?: return@use
                        val eventData = StringBuilder()
                        while (!source.exhausted()) {
                            currentCoroutineContext().ensureActive()
                            val line = source.readUtf8Line() ?: break
                            when {
                                line.startsWith("data:") -> {
                                    val chunk = line.removePrefix("data:").trim()
                                    if (chunk == "[DONE]") break
                                    if (chunk.isNotEmpty()) {
                                        if (eventData.isNotEmpty()) eventData.append('\n')
                                        eventData.append(chunk)
                                    }
                                }
                                line.isBlank() -> {
                                    if (eventData.isNotEmpty()) {
                                        val jsonStr = eventData.toString()
                                        eventData.setLength(0)
                                        emit(DirectGemini.parseResponseJson(jsonStr))
                                    }
                                }
                            }
                        }
                        if (eventData.isNotEmpty()) {
                            emit(DirectGemini.parseResponseJson(eventData.toString()))
                        }
                    }
                }
                if (!shouldRetryWithoutThinking) break
            } catch (e: CancellationException) {
                call.cancel()
                throw e
            } catch (e: SocketTimeoutException) {
                call.cancel()
                throw RequestTimeoutException("Gemini stream timed out", e)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun isThinkingConfigError(body: String): Boolean {
        val lower = body.lowercase()
        return "thinking" in lower && ("unknown" in lower || "invalid" in lower || "not supported" in lower || "level" in lower || "budget" in lower)
    }
}

class DirectChat(
    private val model: GenerativeModel,
    initialHistory: List<Content> = emptyList()
) {
    private val history = initialHistory.toMutableList()

    suspend fun sendMessage(prompt: String): GenerateContentResponse =
        sendMessage(content("user") { text(prompt) })

    suspend fun sendMessage(prompt: Content): GenerateContentResponse {
        val requestContents = history + prompt
        val response = model.executeGenerateContent(requestContents)
        history.add(prompt)
        response.text?.takeIf { it.isNotEmpty() }?.let { reply ->
            history.add(content("model") { text(reply) })
        }
        return response
    }

    fun sendMessageStream(prompt: String): Flow<GenerateContentResponse> =
        sendMessageStream(content("user") { text(prompt) })

    fun sendMessageStream(prompt: Content): Flow<GenerateContentResponse> = flow {
        val requestContents = history + prompt
        val collected = StringBuilder()
        model.executeGenerateContentStream(requestContents).collect { chunk ->
            chunk.text?.let { collected.append(it) }
            emit(chunk)
        }
        history.add(prompt)
        if (collected.isNotEmpty()) {
            history.add(content("model") { text(collected.toString()) })
        }
    }
}

private suspend fun awaitCallBody(request: Request): Pair<Int, String> {
    val call = DirectGemini.httpClient.newCall(request)
    val response = awaitCallResponse(call)
    return response.use { resp ->
        resp.code to (resp.body?.string().orEmpty())
    }
}

private suspend fun awaitCallResponse(call: Call): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation {
        runCatching { call.cancel() }
    }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) {
                cont.resume(response)
            } else {
                response.close()
            }
        }
    })
}

private fun encodeBase64(bytes: ByteArray): String =
    runCatching {
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    }.getOrElse {
        Base64.getEncoder().encodeToString(bytes)
    }
