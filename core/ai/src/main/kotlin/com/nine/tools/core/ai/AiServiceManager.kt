package com.nine.tools.core.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.nine.tools.core.common.AppError
import com.nine.tools.core.common.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException

enum class AiConnectionStatus {
    NOT_CONFIGURED,
    TESTING,
    CONNECTED,
    ERROR
}

data class AiModelConfig(
    val providerName: String = "Google Gemini API",
    val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    val textVisionModel: String = "gemini-2.5-flash",
    val imageEditModel: String = "gemini-2.5-flash-image",
    val availableModels: List<String> = emptyList()
)

data class AiStatusSnapshot(
    val status: AiConnectionStatus = AiConnectionStatus.NOT_CONFIGURED,
    val statusMessageFa: String = "کلید API تنظیم نشده است",
    val statusMessageEn: String = "API key not configured",
    val config: AiModelConfig = AiModelConfig()
) {
    fun message(lang: AppLanguage): String =
        if (lang == AppLanguage.FA) statusMessageFa else statusMessageEn
}

data class AiGeneratedImageResult(
    val imageBytes: ByteArray,
    val mimeType: String,
    val caption: String
)

interface InpaintingProvider {
    val providerName: String
    val isConfigured: Boolean
    suspend fun inpaint(
        originalImageBytes: ByteArray,
        maskImageBytes: ByteArray,
        mimeType: String,
        prompt: String
    ): Result<AiGeneratedImageResult>
}

enum class ImagePromptPreset(val labelFa: String, val labelEn: String, val focusSpec: String) {
    PHOTOGRAPHY(
        "عکاسی واقعی",
        "Photography",
        "camera body/lens feel, focal length, aperture depth-of-field, natural lighting direction, shadow contrast, color grading, film/sensor texture"
    ),
    DIGITAL_ART(
        "هنر دیجیتال",
        "Digital Art",
        "illustration medium, brushstroke/linework, atmospheric lighting, palette harmony, stylization, focal composition"
    ),
    PRODUCT(
        "تجاری / محصول",
        "Product / Studio",
        "subject materials, surface reflections, studio key/fill/rim lighting setup, backdrop, crisp commercial framing"
    ),
    ARCHITECTURE(
        "معماری / سه‌بعدی",
        "Architecture / 3D",
        "architectural form, geometry, materials (concrete/glass/wood), perspective lines, ambient daylight/interior illumination, render finish"
    ),
    UI_GRAPHIC(
        "گرافیک / پوستر",
        "Graphic / Poster",
        "layout hierarchy, typography mood, vector/editorial aesthetic, flat vs textured finish, high-contrast color palette"
    ),
    MINIMAL_CLEAN(
        "مینیمال و دقیق",
        "Minimal Clean",
        "core subject, key action/pose, setting, lighting mood, color palette"
    )
}

object AiPromptTemplates {
    fun imageExpandPrompt(
        stylePreset: String,
        directions: String,
        aspectHint: String?,
        customPrompt: String
    ): String = buildString {
        append("Role: Precision image outpainting editor. ")
        append("Task: Seamlessly extend the original photo into all solid bright-magenta (#FF00FF) border regions ($directions")
        if (!aspectHint.isNullOrBlank()) append(", target framing $aspectHint")
        append("). ")
        append("Rules: Preserve every pixel of the original inner photograph untouched; continue natural geometry, horizon, shadows, lighting, grain, and textures across the boundary with zero visible seam or magenta tint. ")
        append("Direction style: $stylePreset. ")
        if (customPrompt.isNotBlank()) append("User detail: ${customPrompt.trim()}.")
    }

    fun imageEnhancePrompt(intensityPct: Int, strictPreserve: Boolean): String = buildString {
        append("Role: Photo restoration and super-resolution specialist. ")
        append("Task: Upscale clarity, recover crisp micro-textures, remove compression artifacts/noise/motion blur, and balance natural micro-contrast. ")
        append("Intensity: $intensityPct%. ")
        if (strictPreserve) {
            append("Rules: Strictly preserve exact subject identities, facial geometry, text, colors, lighting, and framing; do not add, remove, or alter any object.")
        } else {
            append("Rules: Preserve overall scene composition and subjects faithfully while naturally refining lighting clarity and detail.")
        }
    }

    fun objectRemoverPrompt(): String =
        "Role: Seamless image inpainting editor. Input 1 is the source photo. Input 2 is a binary mask where pure white marks the region to remove and black marks pixels to preserve. Remove every object covered by the white mask and reconstruct the occluded background with matching perspective, lighting, shadows, and surface texture. Keep all black-masked areas completely unchanged."

    fun imageToPromptInstruction(
        preset: ImagePromptPreset,
        detailed: Boolean,
        outputLanguage: AppLanguage
    ): String {
        val targetLang = if (outputLanguage == AppLanguage.FA) "Persian (فارسی)" else "English"
        return if (detailed) {
            """Role: Senior visual prompt engineer.
Output language: $targetLang.
Target profile: ${preset.labelEn} (${preset.focusSpec}).
Task: Inspect the image and return a structured, ready-to-use generation prompt.
Rules: Output ONLY the sections below with zero conversational intro, filler, or disclaimers. Never guess real people's names.
Format:
Subject: ...
Composition & Framing: ...
Lighting & Color: ...
Materials & Style: ...
Combined Prompt: <one cohesive high-impact prompt paragraph ready to paste into an image generator>"""
        } else {
            """Role: Senior visual prompt engineer.
Output language: $targetLang.
Target profile: ${preset.labelEn} (${preset.focusSpec}).
Task: Write ONE concise, high-signal generation prompt describing this image.
Rules: Output ONLY the prompt paragraph—no headings, no bullet list, no intro/outro text. Never guess personal identities."""
        }
    }

    fun imageOcrInstruction(): String =
        "Role: Precision multilingual OCR engine. Extract all visible text faithfully (Persian, Arabic, English, or any script), preserving original line breaks, paragraph structure, and reading order. Output the exact extracted text ONLY—do not add markdown fences, summaries, or conversational text."

    fun videoSubtitleInstruction(targetSubLang: String): String =
        """Role: Professional subtitle transcriber & timer.
Task: Transcribe the attached audio clip (≤60s) and output valid SubRip (.srt) subtitles in $targetSubLang.
Rules: Output ONLY raw SRT cues (sequential index, `HH:MM:SS,mmm --> HH:MM:SS,mmm`, concise 1–2 line subtitle text, blank line between cues). Never wrap in markdown code fences or add commentary."""

    fun audioToTextInstruction(speechMode: Boolean, songTitleHint: String): String = if (speechMode) {
        "Role: Accurate audio transcriber. Transcribe all spoken words in the attached audio in their original spoken language, formatted into clean paragraphs. Output ONLY the transcript with no conversational filler. If the audio is a copyrighted commercial song rather than speech/dictation, provide a concise theme and musical mood summary instead of full copyrighted lyrics."
    } else {
        "Role: Music & audio analyst. Provide a concise, structured summary (Genre/Mood, Instruments/Vocals, Main Theme) for this audio${if (songTitleHint.isNotBlank()) " (Title hint: ${songTitleHint.trim()})" else ""}. Do not reproduce copyrighted lyrics and omit conversational filler."
    }

    fun pdfOcrInstruction(): String =
        "Role: Document OCR specialist. Transcribe all text from this PDF page accurately, preserving reading order and paragraph breaks. Format any detected table using pipe `|` columns. Output extracted content ONLY with no commentary."
}

object GeminiModelCatalogFilter {
    private val excludedTokens = listOf(
        "embedding",
        "aqa",
        "-tts",
        "native-audio",
        "live",
        "robotics",
        "imagen",
        "veo",
        "computer-use",
        "customtools"
    )

    fun filterGenerateContentModels(rawModels: List<String>): List<String> =
        rawModels
            .map { it.removePrefix("models/").trim() }
            .filter { name ->
                name.isNotBlank() && excludedTokens.none { token -> name.contains(token, ignoreCase = true) }
            }
            .distinct()

    fun textVisionCandidates(models: List<String>): List<String> =
        models.filter { !it.contains("image", ignoreCase = true) }

    fun imageEditCandidates(models: List<String>): List<String> =
        models.filter { it.contains("image", ignoreCase = true) }

    fun pickBestTextModel(models: List<String>, current: String): String {
        val textModels = textVisionCandidates(models)
        if (current in textModels) return current
        val preferredOrder = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash",
            "gemini-flash-latest"
        )
        for (pref in preferredOrder) {
            textModels.firstOrNull { it.equals(pref, ignoreCase = true) }?.let { return it }
        }
        return textModels.firstOrNull {
            it.contains("flash", ignoreCase = true) && !it.contains("lite", ignoreCase = true)
        }
            ?: textModels.firstOrNull { it.contains("flash", ignoreCase = true) }
            ?: textModels.firstOrNull()
            ?: models.firstOrNull()
            ?: current
    }

    fun pickBestImageModel(models: List<String>, current: String): String {
        val imageModels = imageEditCandidates(models)
        if (current in imageModels) return current
        val preferredOrder = listOf(
            "gemini-2.5-flash-image",
            "gemini-2.5-flash-image-preview",
            "gemini-2.0-flash-exp-image-generation",
            "gemini-2.0-flash-preview-image-generation",
            "gemini-3.1-flash-image-preview",
            "gemini-3-pro-image-preview"
        )
        for (pref in preferredOrder) {
            imageModels.firstOrNull { it.equals(pref, ignoreCase = true) }?.let { return it }
        }
        return imageModels.firstOrNull() ?: current
    }
}

class AiServiceManager(
    private val context: Context,
    val keyStore: SecureApiKeyStore
) {
    private val _status = MutableStateFlow(
        if (keyStore.loadKey() != null) {
            AiStatusSnapshot(
                status = AiConnectionStatus.NOT_CONFIGURED,
                statusMessageFa = "کلید API ذخیره شده (در حال بررسی اتصال)",
                statusMessageEn = "API key saved (verifying connection...)"
            )
        } else {
            AiStatusSnapshot()
        }
    )
    val status: StateFlow<AiStatusSnapshot> = _status.asStateFlow()

    private val modelPrefs = context.getSharedPreferences("nine_tools_ai_models", Context.MODE_PRIVATE)

    init {
        val savedTextModel = modelPrefs.getString("text_model", null)
        val savedImageModel = modelPrefs.getString("image_model", null)
        if (savedTextModel != null || savedImageModel != null) {
            _status.value = _status.value.copy(
                config = _status.value.config.copy(
                    textVisionModel = savedTextModel ?: _status.value.config.textVisionModel,
                    imageEditModel = savedImageModel ?: _status.value.config.imageEditModel
                )
            )
        }
    }

    fun setSelectedModels(textVisionModel: String, imageEditModel: String) {
        modelPrefs.edit()
            .putString("text_model", textVisionModel)
            .putString("image_model", imageEditModel)
            .apply()
        _status.value = _status.value.copy(
            config = _status.value.config.copy(
                textVisionModel = textVisionModel,
                imageEditModel = imageEditModel
            )
        )
    }

    private val testEpoch = AtomicLong(0L)

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun validateKeyFormat(key: String): Boolean {
        val cleaned = SecureApiKeyStore.sanitizeKey(key)
        return cleaned.length >= 20
    }

    suspend fun saveAndTestKey(rawKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleaned = SecureApiKeyStore.sanitizeKey(rawKey)
        if (!validateKeyFormat(cleaned)) {
            _status.value = _status.value.copy(
                status = AiConnectionStatus.ERROR,
                statusMessageFa = "فرمت کلید API نامعتبر است (حداقل ۲۰ کاراکتر بدون فاصله).",
                statusMessageEn = "Invalid API key format (at least 20 valid characters)."
            )
            return@withContext Result.failure(IllegalArgumentException("Invalid API key format"))
        }
        try {
            keyStore.saveApiKey(cleaned)
        } catch (t: Throwable) {
            _status.value = _status.value.copy(
                status = AiConnectionStatus.ERROR,
                statusMessageFa = "خطا در ذخیره‌سازی امن کلید: ${t.localizedMessage ?: t.javaClass.simpleName}",
                statusMessageEn = "Failed to save key securely: ${t.localizedMessage ?: t.javaClass.simpleName}"
            )
            return@withContext Result.failure(t)
        }
        testSavedKey()
    }

    fun deleteKey() {
        testEpoch.incrementAndGet()
        keyStore.deleteApiKey()
        _status.value = AiStatusSnapshot(
            status = AiConnectionStatus.NOT_CONFIGURED,
            statusMessageFa = "کلید API حذف شد",
            statusMessageEn = "API key removed",
            config = _status.value.config.copy(availableModels = emptyList())
        )
    }

    suspend fun testSavedKey(): Result<List<String>> = withContext(Dispatchers.IO) {
        val epoch = testEpoch.incrementAndGet()
        val apiKey = keyStore.loadKey()?.let { SecureApiKeyStore.sanitizeKey(it) }
        if (apiKey.isNullOrBlank()) {
            _status.value = _status.value.copy(
                status = AiConnectionStatus.NOT_CONFIGURED,
                statusMessageFa = "کلید API وارد نشده است",
                statusMessageEn = "No API key configured"
            )
            return@withContext Result.failure(IllegalStateException("Missing API key"))
        }

        _status.value = _status.value.copy(
            status = AiConnectionStatus.TESTING,
            statusMessageFa = "در حال آزمایش اتصال به Gemini API...",
            statusMessageEn = "Testing connection to Gemini API..."
        )

        try {
            var names = fetchGenerateContentModels(apiKey)
            if (names.isEmpty()) {
                // Fallback: verify live generateContent works directly even if /models returned empty
                verifyMinimalGeneratePing(apiKey)
                names = listOf("gemini-2.5-flash", "gemini-2.5-flash-image")
            }
            if (epoch != testEpoch.get()) {
                return@withContext Result.success(names)
            }
            val currentConfig = _status.value.config
            val bestText = GeminiModelCatalogFilter.pickBestTextModel(names, currentConfig.textVisionModel)
            val bestImage = GeminiModelCatalogFilter.pickBestImageModel(names, currentConfig.imageEditModel)

            modelPrefs.edit()
                .putString("text_model", bestText)
                .putString("image_model", bestImage)
                .apply()

            _status.value = AiStatusSnapshot(
                status = AiConnectionStatus.CONNECTED,
                statusMessageFa = "متصل شد (${names.size} مدل آماده)",
                statusMessageEn = "Connected (${names.size} models ready)",
                config = currentConfig.copy(
                    textVisionModel = bestText,
                    imageEditModel = bestImage,
                    availableModels = names
                )
            )
            Result.success(names)
        } catch (t: Throwable) {
            if (epoch == testEpoch.get()) {
                val mapped = mapThrowableToMessages(t)
                _status.value = _status.value.copy(
                    status = AiConnectionStatus.ERROR,
                    statusMessageFa = mapped.first,
                    statusMessageEn = mapped.second
                )
            }
            Result.failure(t)
        }
    }

    private fun fetchGenerateContentModels(apiKey: String): List<String> {
        val cleanKey = SecureApiKeyStore.sanitizeKey(apiKey)
        val rawNames = mutableListOf<String>()
        var pageToken: String? = null
        var pages = 0

        do {
            val query = buildString {
                append("?pageSize=200")
                if (!pageToken.isNullOrBlank()) {
                    append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
                }
            }
            val url = URL("${_status.value.config.baseUrl}/models$query")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("x-goog-api-key", cleanKey)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
            conn.disconnect()

            if (code !in 200..299) {
                val (msgFa, msgEn) = parseApiErrorMessage(code, body)
                throw GeminiHttpException(code, msgEn, msgFa)
            }

            val json = JSONObject(body)
            val modelsArr = json.optJSONArray("models") ?: JSONArray()
            for (i in 0 until modelsArr.length()) {
                val m = modelsArr.optJSONObject(i) ?: continue
                val fullName = m.optString("name").removePrefix("models/")
                val methods = m.optJSONArray("supportedGenerationMethods")
                var supportsGenerate = false
                if (methods != null) {
                    for (j in 0 until methods.length()) {
                        if (methods.optString(j) == "generateContent") {
                            supportsGenerate = true
                            break
                        }
                    }
                }
                if (fullName.isNotBlank() && supportsGenerate) {
                    rawNames.add(fullName)
                }
            }
            pageToken = json.optString("nextPageToken").takeIf { it.isNotBlank() }
            pages++
        } while (pageToken != null && pages < 5)

        return GeminiModelCatalogFilter.filterGenerateContentModels(rawNames)
    }

    private fun verifyMinimalGeneratePing(apiKey: String) {
        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "OK")))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 4))
        postGenerateContent("gemini-2.5-flash", apiKey, payload)
    }

    private fun ensureModelsLoadedSync(apiKey: String) {
        if (_status.value.config.availableModels.isNotEmpty()) return
        runCatching {
            val names = fetchGenerateContentModels(apiKey)
            if (names.isNotEmpty()) {
                val cur = _status.value.config
                val bestText = GeminiModelCatalogFilter.pickBestTextModel(names, cur.textVisionModel)
                val bestImage = GeminiModelCatalogFilter.pickBestImageModel(names, cur.imageEditModel)
                modelPrefs.edit()
                    .putString("text_model", bestText)
                    .putString("image_model", bestImage)
                    .apply()
                _status.value = AiStatusSnapshot(
                    status = AiConnectionStatus.CONNECTED,
                    statusMessageFa = "متصل شد (${names.size} مدل آماده)",
                    statusMessageEn = "Connected (${names.size} models ready)",
                    config = cur.copy(
                        textVisionModel = bestText,
                        imageEditModel = bestImage,
                        availableModels = names
                    )
                )
            }
        }
    }

    suspend fun generateText(
        prompt: String,
        inlineParts: List<Pair<String, ByteArray>> = emptyList(),
        modelOverride: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = keyStore.loadKey()?.let { SecureApiKeyStore.sanitizeKey(it) }
        if (apiKey.isNullOrBlank()) {
            syncStatusFromCallError(MissingApiKeyException())
            return@withContext Result.failure(MissingApiKeyException())
        }

        val totalBytes = inlineParts.sumOf { it.second.size }
        if (totalBytes > 18 * 1024 * 1024) {
            return@withContext Result.failure(PayloadTooLargeException())
        }

        ensureModelsLoadedSync(apiKey)

        val partsJson = JSONArray()
        for ((mime, bytes) in inlineParts) {
            val cleanMime = normalizeInlineMime(mime)
            partsJson.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", cleanMime)
                        .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                )
            )
        }
        partsJson.put(JSONObject().put("text", prompt))

        val payload = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("parts", partsJson))
        )

        val availableText = GeminiModelCatalogFilter.textVisionCandidates(_status.value.config.availableModels)
        val primary = modelOverride ?: _status.value.config.textVisionModel
        val candidates = (listOf(primary) + availableText.take(4)).distinct()

        var lastError: Throwable? = null
        for (model in candidates) {
            try {
                val responseJson = postGenerateContent(model, apiKey, payload)
                checkBlockedOrEmpty(responseJson)?.let { blockErr ->
                    return@withContext Result.failure(IllegalStateException(blockErr))
                }
                val text = extractTextFromResponse(responseJson)
                if (text.isNotBlank()) {
                    if (modelOverride == null && model != _status.value.config.textVisionModel) {
                        setSelectedModels(model, _status.value.config.imageEditModel)
                    }
                    markConnectedIfNeeded()
                    return@withContext Result.success(text)
                }
                lastError = IllegalStateException("Empty response from Gemini ($model)")
            } catch (e: GeminiHttpException) {
                lastError = e
                // Only fall back to another model if the model itself is missing/unsupported (400/404)
                if (e.code != 404 && e.code != 400) {
                    syncStatusFromCallError(e)
                    return@withContext Result.failure(e)
                }
            } catch (t: Throwable) {
                syncStatusFromCallError(t)
                return@withContext Result.failure(t)
            }
        }
        lastError?.let { syncStatusFromCallError(it) }
        Result.failure(lastError ?: IllegalStateException("Gemini API request failed"))
    }

    suspend fun generateOrEditImage(
        prompt: String,
        inlineImages: List<Pair<String, ByteArray>>,
        modelOverride: String? = null
    ): Result<AiGeneratedImageResult> = withContext(Dispatchers.IO) {
        val apiKey = keyStore.loadKey()?.let { SecureApiKeyStore.sanitizeKey(it) }
        if (apiKey.isNullOrBlank()) {
            syncStatusFromCallError(MissingApiKeyException())
            return@withContext Result.failure(MissingApiKeyException())
        }

        val totalBytes = inlineImages.sumOf { it.second.size }
        if (totalBytes > 18 * 1024 * 1024) {
            return@withContext Result.failure(PayloadTooLargeException())
        }

        ensureModelsLoadedSync(apiKey)

        val partsJson = JSONArray()
        for ((mime, bytes) in inlineImages) {
            partsJson.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", normalizeInlineMime(mime))
                        .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                )
            )
        }
        partsJson.put(JSONObject().put("text", prompt))

        val availableImageModels = GeminiModelCatalogFilter.imageEditCandidates(_status.value.config.availableModels)
        val preferred = modelOverride ?: _status.value.config.imageEditModel
        val fallbacks = listOf(
            "gemini-2.5-flash-image",
            "gemini-2.5-flash-image-preview",
            "gemini-2.0-flash-exp-image-generation",
            "gemini-3.1-flash-image-preview",
            "gemini-3-pro-image-preview"
        )
        val candidates = (listOf(preferred) + availableImageModels + fallbacks)
            .filter { it.isNotBlank() }
            .distinct()

        var lastError: Throwable? = null

        for (model in candidates) {
            val modalityAttempts = listOf(
                JSONArray().put("TEXT").put("IMAGE"),
                JSONArray().put("IMAGE")
            )
            for (modalities in modalityAttempts) {
                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", partsJson)))
                    .put("generationConfig", JSONObject().put("responseModalities", modalities))

                try {
                    val responseJson = postGenerateContent(model, apiKey, payload)
                    checkBlockedOrEmpty(responseJson)?.let { blockMsg ->
                        lastError = IllegalStateException(blockMsg)
                        break
                    }
                    val firstCandidate = responseJson.optJSONArray("candidates")?.optJSONObject(0)
                    val parts = firstCandidate?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()

                    var imageBytes: ByteArray? = null
                    var imageMime = "image/png"
                    val textBuilder = StringBuilder()

                    for (i in 0 until parts.length()) {
                        val p = parts.optJSONObject(i) ?: continue
                        if (p.has("text")) {
                            textBuilder.append(p.optString("text")).append('\n')
                        }
                        val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                        if (inline != null && imageBytes == null) {
                            val dataStr = inline.optString("data")
                            val mimeStr = inline.optString("mimeType", inline.optString("mime_type", "image/png"))
                            if (dataStr.isNotBlank()) {
                                imageBytes = Base64.decode(dataStr, Base64.DEFAULT)
                                imageMime = mimeStr
                            }
                        }
                    }

                    if (imageBytes != null) {
                        if (modelOverride == null && model != _status.value.config.imageEditModel) {
                            setSelectedModels(_status.value.config.textVisionModel, model)
                        }
                        markConnectedIfNeeded()
                        return@withContext Result.success(
                            AiGeneratedImageResult(
                                imageBytes = imageBytes,
                                mimeType = imageMime,
                                caption = textBuilder.toString().trim()
                            )
                        )
                    } else {
                        val note = textBuilder.toString().trim()
                        lastError = IllegalStateException(
                            if (note.isNotBlank()) "$model returned text without image: $note"
                            else "Model $model did not return an image."
                        )
                    }
                } catch (e: GeminiHttpException) {
                    lastError = e
                    if (e.code !in listOf(400, 404)) {
                        syncStatusFromCallError(e)
                        return@withContext Result.failure(e)
                    }
                    // If 404, skip second modality attempt and move to next candidate model
                    if (e.code == 404) break
                } catch (t: Throwable) {
                    syncStatusFromCallError(t)
                    return@withContext Result.failure(t)
                }
            }
        }

        lastError?.let { syncStatusFromCallError(it) }
        Result.failure(
            lastError ?: IllegalStateException("No available Gemini image editing model returned an image.")
        )
    }

    private fun markConnectedIfNeeded() {
        val current = _status.value
        if (current.status != AiConnectionStatus.CONNECTED) {
            val count = current.config.availableModels.size
            _status.value = current.copy(
                status = AiConnectionStatus.CONNECTED,
                statusMessageFa = if (count > 0) "متصل شد ($count مدل آماده)" else "متصل شد",
                statusMessageEn = if (count > 0) "Connected ($count models ready)" else "Connected"
            )
        }
    }

    private fun syncStatusFromCallError(t: Throwable) {
        when (t) {
            is MissingApiKeyException -> {
                _status.value = _status.value.copy(
                    status = AiConnectionStatus.NOT_CONFIGURED,
                    statusMessageFa = "کلید API وارد نشده است",
                    statusMessageEn = "No API key configured"
                )
            }
            is UnknownHostException -> {
                val mapped = mapThrowableToMessages(t)
                _status.value = _status.value.copy(
                    status = AiConnectionStatus.ERROR,
                    statusMessageFa = mapped.first,
                    statusMessageEn = mapped.second
                )
            }
            is GeminiHttpException -> {
                if (t.code in listOf(400, 401, 403)) {
                    val mapped = mapThrowableToMessages(t)
                    _status.value = _status.value.copy(
                        status = AiConnectionStatus.ERROR,
                        statusMessageFa = mapped.first,
                        statusMessageEn = mapped.second
                    )
                }
            }
        }
    }

    fun createGeminiInpaintingProvider(): InpaintingProvider = object : InpaintingProvider {
        override val providerName: String
            get() = "Google Gemini (${_status.value.config.imageEditModel})"
        override val isConfigured: Boolean
            get() = !keyStore.loadKey().isNullOrBlank()

        override suspend fun inpaint(
            originalImageBytes: ByteArray,
            maskImageBytes: ByteArray,
            mimeType: String,
            prompt: String
        ): Result<AiGeneratedImageResult> {
            return generateOrEditImage(
                prompt = prompt,
                inlineImages = listOf(
                    mimeType to originalImageBytes,
                    "image/png" to maskImageBytes
                )
            )
        }
    }

    internal fun normalizeInlineMime(rawMime: String): String {
        val m = rawMime.lowercase().trim()
        return when {
            m == "audio/x-wav" || m == "audio/wave" -> "audio/wav"
            m == "audio/x-m4a" || m == "audio/m4a" || m == "audio/mp4a-latm" -> "audio/mp4"
            m == "audio/x-aac" || m == "audio/aac-adts" -> "audio/aac"
            m == "audio/x-flac" -> "audio/flac"
            m == "image/jpg" -> "image/jpeg"
            m.isBlank() || m == "application/octet-stream" -> "audio/mp4"
            else -> m
        }
    }

    private fun checkBlockedOrEmpty(json: JSONObject): String? {
        val promptFeedback = json.optJSONObject("promptFeedback")
        val blockReason = promptFeedback?.optString("blockReason").orEmpty()
        if (blockReason.isNotBlank()) {
            return "Request blocked by Gemini safety filter ($blockReason)."
        }
        val candidates = json.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            return "Gemini returned no response candidates."
        }
        val first = candidates.optJSONObject(0) ?: return "Gemini returned an empty candidate."
        val finish = first.optString("finishReason")
        if (finish in listOf("SAFETY", "RECITATION", "IMAGE_SAFETY", "PROHIBITED_CONTENT", "NO_IMAGE")) {
            return "Gemini stopped generation ($finish). Try adjusting the prompt or image."
        }
        return null
    }

    private fun postGenerateContent(model: String, apiKey: String, payload: JSONObject): JSONObject {
        val cleanKey = SecureApiKeyStore.sanitizeKey(apiKey)
        val cleanModel = model.removePrefix("models/")
        val url = URL("${_status.value.config.baseUrl}/models/$cleanModel:generateContent")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", cleanKey)
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload.toString())
            writer.flush()
        }
        val code = conn.responseCode
        val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
        conn.disconnect()

        if (code !in 200..299) {
            val (msgFa, msgEn) = parseApiErrorMessage(code, body)
            throw GeminiHttpException(code, msgEn, msgFa)
        }
        return JSONObject(body)
    }

    private fun extractTextFromResponse(json: JSONObject): String {
        val candidates = json.optJSONArray("candidates") ?: return ""
        val first = candidates.optJSONObject(0) ?: return ""
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return buildString {
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text")
                if (!t.isNullOrBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(t)
                }
            }
        }.trim()
    }

    private fun readStream(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun parseApiErrorMessage(code: Int, body: String): Pair<String, String> {
        val serverMsg = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()

        if (serverMsg.contains("location is not supported", ignoreCase = true)) {
            return "موقعیت جغرافیایی یا IP شما توسط Google Gemini پشتیبانی نمی‌شود (لطفاً VPN را روشن کنید)." to
                "User location is not supported for Gemini API (enable a supported VPN)."
        }

        return when (code) {
            400 -> if (serverMsg.contains("API key", ignoreCase = true) || serverMsg.contains("API_KEY_INVALID", ignoreCase = true)) {
                "کلید API نامعتبر است. کلید خود را بررسی کنید." to "Invalid API key. Check your key."
            } else {
                "درخواست نامعتبر (400): $serverMsg" to "Bad request (400): $serverMsg"
            }
            401, 403 -> {
                val detail = if (serverMsg.isNotBlank()) " ($serverMsg)" else ""
                "کلید API نامعتبر است یا دسترسی ندارد$detail." to "API key is invalid or unauthorized$detail."
            }
            404 -> "مدل انتخاب‌شده در دسترس نیست (404): $serverMsg" to "Selected model unavailable (404): $serverMsg"
            413 -> "حجم فایل ارسالی بیش از حد مجاز است." to "Uploaded file exceeds size limit."
            429 -> "محدودیت درخواست یا پایان سهمیه API (429)." to "Rate limit or API quota exceeded (429)."
            in 500..599 -> "خطای سرور Gemini ($code). کمی بعد تلاش کنید." to "Gemini server error ($code). Try again later."
            else -> "خطای سرویس ($code): $serverMsg" to "Service error ($code): $serverMsg"
        }
    }

    private fun mapThrowableToMessages(t: Throwable): Pair<String, String> = when (t) {
        is MissingApiKeyException ->
            "کلید API تنظیم نشده است. ابتدا کلید خود را در بخش AI وارد کنید." to
                "API key not configured. Enter your key in the AI screen first."
        is UnknownHostException ->
            "عدم اتصال به سرور Google Gemini یا خطای DNS (اینترنت/VPN را بررسی کنید)." to
                "Cannot reach Google Gemini server or DNS failure (check internet/VPN)."
        is ConnectException ->
            "اتصال به سرور Google Gemini برقرار نشد." to "Failed to connect to Google Gemini server."
        is SSLException ->
            "خطای امنیتی SSL در اتصال به Google Gemini (ساعت دستگاه یا VPN را بررسی کنید)." to
                "SSL handshake error reaching Google Gemini (check device time or VPN)."
        is SocketTimeoutException ->
            "زمان انتظار پاسخ سرور به پایان رسید." to "Request timed out while waiting for AI response."
        is PayloadTooLargeException ->
            "حجم فایل بیش از سقف مجاز (۱۸ مگابایت) است." to "File size exceeds 18 MB upload limit."
        is GeminiHttpException -> {
            if (t.messageFa.isNotBlank() || t.message.orEmpty().isNotBlank()) {
                (t.messageFa.ifBlank { t.message ?: "خطای API (${t.code})" }) to
                    (t.message ?: "API error (${t.code})")
            } else {
                parseApiErrorMessage(t.code, "")
            }
        }
        else -> "خطای هوش مصنوعی: ${t.localizedMessage ?: t.javaClass.simpleName}" to
            "AI error: ${t.localizedMessage ?: t.javaClass.simpleName}"
    }

    fun toAppError(t: Throwable): AppError {
        val (fa, en) = mapThrowableToMessages(t)
        val code = (t as? GeminiHttpException)?.code
        return AppError.ApiError(code = code, detail = en, messageFa = fa, messageEn = en)
    }
}

class MissingApiKeyException : Exception("API key is not configured")
class PayloadTooLargeException : Exception("Payload exceeds 18MB limit")
class GeminiHttpException(
    val code: Int,
    message: String,
    val messageFa: String = message
) : Exception(message)
