package com.example.data.remote

import android.util.Base64
import com.example.data.local.ExtractedTask
import com.example.data.local.LogCategory
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GeminiTriageResponse(
    val title: String? = null,
    val category: String? = null,
    @Json(name = "clean_text") val cleanText: String? = null,
    @Json(name = "action_items") val actionItems: List<String>? = null,
    val tags: List<String>? = null,
    @Json(name = "raw_transcript") val rawTranscript: String? = null
)

sealed class TriageResult {
    data class Success(
        val title: String,
        val category: LogCategory,
        val cleanSummary: String,
        val rawTranscript: String,
        val extractedTasks: List<ExtractedTask>,
        val tags: List<String>,
        val modelUsed: String
    ) : TriageResult()

    data class RetryableError(val message: String) : TriageResult()
    data class FatalError(val message: String) : TriageResult()
}

sealed class ModelsFetchResult {
    data class Success(val models: List<String>) : ModelsFetchResult()
    data class Error(val message: String) : ModelsFetchResult()
}

class GeminiTriageService {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val triageAdapter = moshi.adapter(GeminiTriageResponse::class.java)

    /**
     * Queries GET /v1beta/models to verify the API key and discover live models
     * supporting generateContent for this specific key & region.
     */
    suspend fun fetchAvailableModels(apiKey: String): ModelsFetchResult = withContext(Dispatchers.IO) {
        val cleanedKey = apiKey.trim()
        if (cleanedKey.isEmpty()) {
            return@withContext ModelsFetchResult.Error("API key is empty.")
        }

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
            .addHeader("x-goog-api-key", cleanedKey)
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ModelsFetchResult.Error(extractApiError(body, response.code))
                }
                val root = JSONObject(body)
                val modelsArr = root.optJSONArray("models") ?: JSONArray()
                val supported = mutableListOf<String>()
                for (i in 0 until modelsArr.length()) {
                    val obj = modelsArr.optJSONObject(i) ?: continue
                    val fullName = obj.optString("name", "")
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    var supportsGenerate = false
                    if (methods != null) {
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                    }
                    if (supportsGenerate && fullName.startsWith("models/gemini")) {
                        val id = fullName.removePrefix("models/")
                        // Exclude image/tts/embedding/robotics-only endpoints
                        val lower = id.lowercase()
                        if (!lower.contains("embedding") &&
                            !lower.contains("imagen") &&
                            !lower.contains("tts") &&
                            !lower.contains("image") &&
                            !lower.contains("robotics") &&
                            !lower.contains("veo")
                        ) {
                            supported.add(id)
                        }
                    }
                }
                if (supported.isEmpty()) {
                    ModelsFetchResult.Error("Key connected, but no Gemini generateContent models were returned.")
                } else {
                    ModelsFetchResult.Success(prioritizeModels(supported))
                }
            }
        } catch (e: IOException) {
            ModelsFetchResult.Error("Network error: ${e.javaClass.simpleName}: ${e.localizedMessage ?: "No internet access"}")
        } catch (e: Exception) {
            ModelsFetchResult.Error("Unexpected error: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }

    suspend fun triageAudioFile(
        apiKey: String,
        model: String,
        audioFilePath: String,
        allowNotFoundFallback: Boolean = true,
        onStatusUpdate: (suspend (String) -> Unit)? = null
    ): TriageResult = withContext(Dispatchers.IO) {
        val file = File(audioFilePath)
        if (!file.exists() || file.length() == 0L) {
            return@withContext TriageResult.FatalError("Audio file missing or empty on device.")
        }

        val audioBytes = runCatching { file.readBytes() }.getOrElse {
            return@withContext TriageResult.FatalError("Failed to read audio file: ${it.localizedMessage}")
        }
        val sizeKb = (audioBytes.size / 1024).coerceAtLeast(1)
        onStatusUpdate?.invoke("Uploading ${sizeKb}KB audio to $model…")

        val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
        val parts = JSONArray().apply {
            put(JSONObject().put("text", AUDIO_TRIAGE_PROMPT))
            put(JSONObject().put("inlineData", JSONObject().apply {
                put("mimeType", "audio/mp4")
                put("data", base64Audio)
            }))
        }

        executeWithModelFallback(
            apiKey = apiKey,
            preferredModel = model,
            parts = parts,
            fallbackTranscript = "",
            allowNotFoundFallback = allowNotFoundFallback,
            onStatusUpdate = onStatusUpdate
        )
    }

    suspend fun triageTranscript(
        apiKey: String,
        model: String,
        rawTranscript: String,
        allowNotFoundFallback: Boolean = true,
        onStatusUpdate: (suspend (String) -> Unit)? = null
    ): TriageResult = withContext(Dispatchers.IO) {
        if (rawTranscript.isBlank()) {
            return@withContext TriageResult.FatalError("Transcript is empty.")
        }

        onStatusUpdate?.invoke("Triaging transcript with $model…")
        val parts = JSONArray().apply {
            put(JSONObject().put("text", "$TEXT_TRIAGE_PROMPT\n\nTranscript:\n$rawTranscript"))
        }

        executeWithModelFallback(
            apiKey = apiKey,
            preferredModel = model,
            parts = parts,
            fallbackTranscript = rawTranscript,
            allowNotFoundFallback = allowNotFoundFallback,
            onStatusUpdate = onStatusUpdate
        )
    }

    /**
     * Executes generateContent against [preferredModel].
     * - If HTTP 400 complains about responseSchema, retries without responseSchema (still JSON mode).
     * - If HTTP 404 (model deprecated/unavailable), automatically queries GET /v1beta/models
     *   to discover live Flash models on this API key and retries with the top supported model.
     */
    private suspend fun executeWithModelFallback(
        apiKey: String,
        preferredModel: String,
        parts: JSONArray,
        fallbackTranscript: String,
        allowNotFoundFallback: Boolean,
        onStatusUpdate: (suspend (String) -> Unit)?
    ): TriageResult {
        val cleanModel = preferredModel.trim().removePrefix("models/")
        val firstAttempt = executeSingleRequest(
            apiKey = apiKey,
            model = cleanModel,
            parts = parts,
            fallbackTranscript = fallbackTranscript,
            useResponseSchema = true
        )

        if (firstAttempt is SingleCallOutcome.Result) {
            return firstAttempt.result
        }

        if (firstAttempt is SingleCallOutcome.SchemaRejected) {
            onStatusUpdate?.invoke("Retrying $cleanModel in standard JSON mode…")
            val retryNoSchema = executeSingleRequest(
                apiKey = apiKey,
                model = cleanModel,
                parts = parts,
                fallbackTranscript = fallbackTranscript,
                useResponseSchema = false
            )
            return when (retryNoSchema) {
                is SingleCallOutcome.Result -> retryNoSchema.result
                is SingleCallOutcome.SchemaRejected -> TriageResult.FatalError(retryNoSchema.message)
                is SingleCallOutcome.ModelNotFound -> {
                    if (allowNotFoundFallback) {
                        handleModelNotFound(
                            apiKey, cleanModel, parts, fallbackTranscript, onStatusUpdate, retryNoSchema.message
                        )
                    } else {
                        TriageResult.FatalError(retryNoSchema.message)
                    }
                }
            }
        }

        if (firstAttempt is SingleCallOutcome.ModelNotFound) {
            return if (allowNotFoundFallback) {
                handleModelNotFound(
                    apiKey, cleanModel, parts, fallbackTranscript, onStatusUpdate, firstAttempt.message
                )
            } else {
                TriageResult.FatalError(firstAttempt.message)
            }
        }

        return TriageResult.FatalError("Unknown Gemini request state.")
    }

    private suspend fun handleModelNotFound(
        apiKey: String,
        failedModel: String,
        parts: JSONArray,
        fallbackTranscript: String,
        onStatusUpdate: (suspend (String) -> Unit)?,
        originalError: String
    ): TriageResult {
        onStatusUpdate?.invoke("Model $failedModel unavailable — switching to active model…")
        val recommendedFromError = Regex("""use\s+models/([a-zA-Z0-9._-]+)""", RegexOption.IGNORE_CASE)
            .find(originalError)
            ?.groupValues
            ?.getOrNull(1)

        val fetched = fetchAvailableModels(apiKey)
        val discovered = if (fetched is ModelsFetchResult.Success) fetched.models else emptyList()

        val candidates = buildList {
            recommendedFromError?.let { add(it) }
            add("gemini-3.1-flash-lite")
            add("gemini-3.8-flash")
            add("gemini-3.6-flash")
            add("gemini-3.5-flash-lite")
            addAll(discovered)
        }.map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() && it != failedModel }
            .distinct()
            .take(4)

        if (candidates.isEmpty()) {
            return TriageResult.FatalError("Model '$failedModel' unavailable: $originalError")
        }

        var lastError = originalError
        for (candidate in candidates) {
            onStatusUpdate?.invoke("Trying available model $candidate…")
            val outcome = executeSingleRequest(
                apiKey = apiKey,
                model = candidate,
                parts = parts,
                fallbackTranscript = fallbackTranscript,
                useResponseSchema = true
            )
            when (outcome) {
                is SingleCallOutcome.Result -> {
                    if (outcome.result is TriageResult.Success) {
                        return outcome.result
                    }
                    lastError = when (val r = outcome.result) {
                        is TriageResult.FatalError -> r.message
                        is TriageResult.RetryableError -> r.message
                        is TriageResult.Success -> ""
                    }
                    // If auth/network error, stop looping
                    if (outcome.result is TriageResult.RetryableError) {
                        return outcome.result
                    }
                }
                is SingleCallOutcome.SchemaRejected -> {
                    val noSchema = executeSingleRequest(
                        apiKey = apiKey,
                        model = candidate,
                        parts = parts,
                        fallbackTranscript = fallbackTranscript,
                        useResponseSchema = false
                    )
                    if (noSchema is SingleCallOutcome.Result && noSchema.result is TriageResult.Success) {
                        return noSchema.result
                    }
                    lastError = outcome.message
                }
                is SingleCallOutcome.ModelNotFound -> {
                    lastError = outcome.message
                }
            }
        }
        return TriageResult.FatalError("Tried fallback models (${candidates.joinToString()}): $lastError")
    }

    private sealed class SingleCallOutcome {
        data class Result(val result: TriageResult) : SingleCallOutcome()
        data class ModelNotFound(val message: String) : SingleCallOutcome()
        data class SchemaRejected(val message: String) : SingleCallOutcome()
    }

    private fun executeSingleRequest(
        apiKey: String,
        model: String,
        parts: JSONArray,
        fallbackTranscript: String,
        useResponseSchema: Boolean
    ): SingleCallOutcome {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

        val generationConfig = JSONObject().apply {
            put("temperature", 0.2)
            put("responseMimeType", "application/json")
            if (useResponseSchema) {
                put("responseSchema", buildResponseSchema())
            }
        }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_INSTRUCTION)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", parts)
            }))
            put("generationConfig", generationConfig)
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = extractApiError(bodyStr, response.code)
                    val lower = errorMsg.lowercase()
                    return when {
                        response.code == 404 ||
                            lower.contains("not found") ||
                            lower.contains("no longer available") ||
                            lower.contains("not supported for generatecontent") ||
                            lower.contains("deprecated") -> {
                            SingleCallOutcome.ModelNotFound(errorMsg)
                        }
                        response.code == 400 && useResponseSchema &&
                            (lower.contains("schema") || lower.contains("json")) -> {
                            SingleCallOutcome.SchemaRejected(errorMsg)
                        }
                        response.code == 400 || response.code == 401 || response.code == 403 -> {
                            SingleCallOutcome.Result(TriageResult.FatalError(errorMsg))
                        }
                        response.code == 429 ||
                            response.code in 500..599 ||
                            lower.contains("high demand") ||
                            lower.contains("overloaded") ||
                            lower.contains("resource exhausted") ||
                            lower.contains("temporarily unavailable") ||
                            lower.contains("rate limit") -> {
                            SingleCallOutcome.Result(TriageResult.RetryableError(errorMsg))
                        }
                        else -> SingleCallOutcome.Result(TriageResult.FatalError(errorMsg))
                    }
                }
                SingleCallOutcome.Result(parseGeminiResponse(bodyStr, fallbackTranscript, model))
            }
        } catch (e: IOException) {
            SingleCallOutcome.Result(
                TriageResult.RetryableError(
                    "Network error (${e.javaClass.simpleName}): ${e.localizedMessage ?: "Unable to reach Gemini"}"
                )
            )
        } catch (e: Exception) {
            SingleCallOutcome.Result(
                TriageResult.FatalError("Request error: ${e.localizedMessage ?: e.javaClass.simpleName}")
            )
        }
    }

    private fun buildResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put("properties", JSONObject().apply {
            put("title", JSONObject().put("type", "STRING"))
            put("category", JSONObject().apply {
                put("type", "STRING")
                put("enum", JSONArray(listOf("TASK", "IDEA", "NOTE")))
            })
            put("clean_text", JSONObject().put("type", "STRING"))
            put("action_items", JSONObject().apply {
                put("type", "ARRAY")
                put("items", JSONObject().put("type", "STRING"))
            })
            put("tags", JSONObject().apply {
                put("type", "ARRAY")
                put("items", JSONObject().put("type", "STRING"))
            })
            put("raw_transcript", JSONObject().put("type", "STRING"))
        })
        put("required", JSONArray(listOf("title", "category", "clean_text", "action_items", "tags")))
    }

    private fun parseGeminiResponse(
        bodyStr: String,
        fallbackTranscript: String,
        modelUsed: String
    ): TriageResult {
        return try {
            val root = JSONObject(bodyStr)
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason")
                return TriageResult.FatalError(
                    if (!blockReason.isNullOrBlank()) "Blocked by Gemini safety filter: $blockReason"
                    else "Gemini returned an empty response."
                )
            }
            val firstCandidate = candidates.getJSONObject(0)
            val content = firstCandidate.optJSONObject("content")
                ?: return TriageResult.FatalError("Gemini candidate missing content.")
            val respParts = content.optJSONArray("parts")
                ?: return TriageResult.FatalError("Gemini candidate missing parts.")

            // Skip internal thinking parts (`"thought": true`) returned by Gemini 2.5/3/4 thinking models
            var rawText: String? = null
            for (i in 0 until respParts.length()) {
                val part = respParts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "").trim()
                if (text.isNotEmpty()) {
                    rawText = text
                    break
                }
            }
            if (rawText.isNullOrBlank()) {
                // Fallback to last text part if all parts were flagged
                for (i in respParts.length() - 1 downTo 0) {
                    val text = respParts.optJSONObject(i)?.optString("text", "").orEmpty().trim()
                    if (text.isNotEmpty()) {
                        rawText = text
                        break
                    }
                }
            }

            if (rawText.isNullOrBlank()) {
                return TriageResult.FatalError("Gemini returned no text output.")
            }

            val jsonText = extractJsonObject(rawText)
            val parsed = triageAdapter.fromJson(jsonText)
                ?: return TriageResult.FatalError("Malformed JSON from Gemini.")

            val category = when (parsed.category.orEmpty().uppercase().trim()) {
                "TASK" -> LogCategory.TASK
                "IDEA" -> LogCategory.IDEA
                "NOTE" -> LogCategory.NOTE
                else -> LogCategory.NOTE
            }
            val tasks = parsed.actionItems.orEmpty()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { ExtractedTask(text = it, isCompleted = false) }

            val tags = parsed.tags.orEmpty()
                .map { it.trim().lowercase().removePrefix("#").replace(" ", "-") }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(5)

            val cleanSummary = parsed.cleanText.orEmpty().trim()
            val transcript = parsed.rawTranscript?.trim().takeUnless { it.isNullOrBlank() }
                ?: fallbackTranscript.ifBlank { cleanSummary }

            TriageResult.Success(
                title = parsed.title.orEmpty().trim().ifBlank { "Voice Capture" },
                category = category,
                cleanSummary = cleanSummary,
                rawTranscript = transcript,
                extractedTasks = tasks,
                tags = tags,
                modelUsed = modelUsed
            )
        } catch (e: Exception) {
            TriageResult.FatalError("Failed to parse Gemini JSON: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
    }

    private fun extractJsonObject(text: String): String {
        val stripped = text.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = stripped.indexOf('{')
        val lastBrace = stripped.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            stripped.substring(firstBrace, lastBrace + 1)
        } else {
            stripped
        }
    }

    private fun prioritizeModels(models: List<String>): List<String> {
        val nonLegacy = models.filterNot {
            val l = it.lowercase()
            l.startsWith("gemini-1.") || l.startsWith("gemini-2.0") || l.startsWith("gemini-2.5")
        }
        val pool = if (nonLegacy.isNotEmpty()) nonLegacy else models
        fun rank(name: String): Int {
            val l = name.lowercase()
            return when {
                l == "gemini-3.1-flash-lite" -> 1
                l == "gemini-3.8-flash" -> 2
                l == "gemini-3.6-flash" -> 3
                l == "gemini-3.5-flash-lite" -> 4
                l == "gemini-4-neon" -> 5
                l == "gemini-4-carbon" -> 6
                l.contains("3.1") && l.contains("flash") -> 7
                l.contains("3.8") && l.contains("flash") -> 8
                l.contains("flash") && !l.contains("exp") && !l.contains("thinking") -> 10
                l.contains("flash") -> 20
                l.contains("4-") -> 25
                l.contains("pro") -> 30
                else -> 50
            }
        }
        return pool.distinct().sortedWith(compareBy<String> { rank(it) }.thenBy { it })
    }

    private fun extractApiError(bodyStr: String, code: Int): String {
        val parsedMsg = runCatching {
            JSONObject(bodyStr).optJSONObject("error")?.optString("message")
        }.getOrNull()
        return when {
            code == 401 || code == 403 -> {
                if (!parsedMsg.isNullOrBlank()) "API key error (HTTP $code): $parsedMsg"
                else "Invalid or unauthorized Gemini API key (HTTP $code)."
            }
            !parsedMsg.isNullOrBlank() -> "HTTP $code: $parsedMsg"
            else -> "Gemini request failed (HTTP $code)."
        }
    }

    companion object {
        private const val SYSTEM_INSTRUCTION = """
You are TapLog's ultra-fast voice-to-action triage engine.
Rules:
1. Strip spoken filler words ("um", "uh", "like", "you know", "basically", "actually", "matlab", "toh umm") while preserving crisp natural meaning.
2. Handle mixed English and Hindi (Hinglish) phrasing cleanly and naturally — DO NOT stiffly translate Hindi/Hinglish phrases away or lose the speaker's original intent and tone. Keep Hinglish readable in Roman script (e.g., "kal subah client call set karni hai" -> "Schedule client call tomorrow morning" or clean natural Hinglish if culturally clearer).
3. Classify into exactly one category:
   - TASK: contains concrete deliverables, reminders, follow-ups, or deadlines.
   - IDEA: product thoughts, creative sparks, brainstorms, hypotheses.
   - NOTE: reference info, meeting takeaways, journal thoughts, observations.
4. Keep "title" punchy (3 to 7 words).
5. "clean_text" should be a crisp, edited version of the note with zero fluff.
6. "action_items" must contain concrete, checkable next steps (empty array if none).
7. "tags" should contain 1 to 4 concise lowercase keywords (no # prefix).
8. Always return strictly valid JSON matching:
   { "title": string, "category": "TASK"|"IDEA"|"NOTE", "clean_text": string, "action_items": [string], "tags": [string], "raw_transcript": string }
"""

        private const val AUDIO_TRIAGE_PROMPT =
            "Listen carefully to this voice recording. Return strictly valid JSON with title, category (TASK, IDEA, or NOTE), clean_text, action_items, tags, and raw_transcript."

        private const val TEXT_TRIAGE_PROMPT =
            "Analyze this captured voice transcript. Strip fillers, preserve mixed English/Hindi intent cleanly, and return strictly valid JSON with title, category (TASK, IDEA, or NOTE), clean_text, action_items, tags, and raw_transcript."
    }
}

/**
 * Lightweight on-device cleanup & fallback triage used when On-Device SpeechRecognizer
 * captures a note offline or when staying strictly on-device.
 */
object LocalHeuristicTriage {

    private val fillerRegex = Regex(
        """\b(um+|uh+|erm+|hmm+|you know|like,|basically|actually|toh um+|matlab)\b""",
        RegexOption.IGNORE_CASE
    )

    fun cleanFillerWords(input: String): String {
        return input
            .replace(fillerRegex, "")
            .replace(Regex("""\s{2,}"""), " ")
            .replace(Regex("""\s+([.,!?])"""), "$1")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    fun inferTitle(cleaned: String): String {
        if (cleaned.isBlank()) return "Voice Capture"
        val firstSentence = cleaned.split(Regex("""[.!?\n]""")).firstOrNull().orEmpty().trim()
        val words = firstSentence.split(Regex("""\s+""")).filter { it.isNotBlank() }
        return if (words.size <= 7) {
            firstSentence.ifBlank { "Voice Capture" }
        } else {
            words.take(7).joinToString(" ") + "…"
        }
    }

    fun inferCategory(cleaned: String): LogCategory {
        val lower = cleaned.lowercase()
        val taskKeywords = listOf(
            "todo", "to-do", "remind", "send", "call", "email", "buy", "fix",
            "finish", "schedule", "book", "karna", "karni", "bhejna", "deadline", "tomorrow", "kal"
        )
        val ideaKeywords = listOf(
            "idea", "what if", "maybe we could", "concept", "feature", "build", "prototype", "soch raha"
        )
        return when {
            taskKeywords.any { lower.contains(it) } -> LogCategory.TASK
            ideaKeywords.any { lower.contains(it) } -> LogCategory.IDEA
            else -> LogCategory.NOTE
        }
    }

    fun extractSimpleTasks(cleaned: String, category: LogCategory): List<ExtractedTask> {
        if (category != LogCategory.TASK) return emptyList()
        val clauses = cleaned
            .split(Regex("""(?i)\b(?:and also|also|then|aur)\b|[.;\n]"""))
            .map { it.trim() }
            .filter { it.length >= 5 }
        return clauses.take(5).map { ExtractedTask(text = it, isCompleted = false) }
    }
}
