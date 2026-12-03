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
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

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

class AiServiceManager(
    private val context: Context,
    val keyStore: SecureApiKeyStore
) {
    private val _status = MutableStateFlow(
        if (keyStore.loadKey() != null) {
            AiStatusSnapshot(
                status = AiConnectionStatus.CONNECTED,
                statusMessageFa = "کلید API ذخیره شده است (آماده آزمایش)",
                statusMessageEn = "API key saved (ready to test)"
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

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun validateKeyFormat(key: String): Boolean {
        val trimmed = key.trim()
        return trimmed.length >= 20 && !trimmed.contains(" ")
    }

    suspend fun saveAndTestKey(rawKey: String): Result<List<String>> {
        val trimmed = rawKey.trim()
        if (!validateKeyFormat(trimmed)) {
            _status.value = _status.value.copy(
                status = AiConnectionStatus.ERROR,
                statusMessageFa = "فرمت کلید API نامعتبر است.",
                statusMessageEn = "Invalid API key format."
            )
            return Result.failure(IllegalArgumentException("Invalid API key format"))
        }
        keyStore.saveApiKey(trimmed)
        return testSavedKey()
    }

    fun deleteKey() {
        keyStore.deleteApiKey()
        _status.value = AiStatusSnapshot(
            status = AiConnectionStatus.NOT_CONFIGURED,
            statusMessageFa = "کلید API حذف شد",
            statusMessageEn = "API key removed",
            config = _status.value.config.copy(availableModels = emptyList())
        )
    }

    suspend fun testSavedKey(): Result<List<String>> = withContext(Dispatchers.IO) {
        val apiKey = keyStore.loadKey()
        if (apiKey.isNullOrBlank()) {
            _status.value = _status.value.copy(
                status = AiConnectionStatus.NOT_CONFIGURED,
                statusMessageFa = "کلید API وارد نشده است",
                statusMessageEn = "No API key configured"
            )
            return@withContext Result.failure(IllegalStateException("Missing API key"))
        }
        if (!isNetworkAvailable()) {
            _status.value = _status.value.copy(
                status = AiConnectionStatus.ERROR,
                statusMessageFa = "اتصال اینترنت برقرار نیست",
                statusMessageEn = "No internet connection"
            )
            return@withContext Result.failure(UnknownHostException("No internet connection"))
        }

        _status.value = _status.value.copy(
            status = AiConnectionStatus.TESTING,
            statusMessageFa = "در حال آزمایش اتصال به Gemini API...",
            statusMessageEn = "Testing connection to Gemini API..."
        )

        try {
            val url = URL("${_status.value.config.baseUrl}/models")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("x-goog-api-key", apiKey)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
            conn.disconnect()

            if (code !in 200..299) {
                val errMsg = parseApiErrorMessage(code, body)
                _status.value = _status.value.copy(
                    status = AiConnectionStatus.ERROR,
                    statusMessageFa = errMsg.first,
                    statusMessageEn = errMsg.second
                )
                return@withContext Result.failure(GeminiHttpException(code, errMsg.second))
            }

            val json = JSONObject(body)
            val modelsArr = json.optJSONArray("models") ?: JSONArray()
            val names = mutableListOf<String>()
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
                    names.add(fullName)
                }
            }

            val currentConfig = _status.value.config
            val bestText = if (names.contains(currentConfig.textVisionModel)) {
                currentConfig.textVisionModel
            } else {
                names.firstOrNull { it.contains("flash", ignoreCase = true) && !it.contains("image") }
                    ?: names.firstOrNull()
                    ?: currentConfig.textVisionModel
            }
            val bestImage = if (names.contains(currentConfig.imageEditModel)) {
                currentConfig.imageEditModel
            } else {
                names.firstOrNull { it.contains("image", ignoreCase = true) }
                    ?: currentConfig.imageEditModel
            }

            _status.value = AiStatusSnapshot(
                status = AiConnectionStatus.CONNECTED,
                statusMessageFa = "متصل شد (${names.size} مدل در دسترس)",
                statusMessageEn = "Connected (${names.size} models available)",
                config = currentConfig.copy(
                    textVisionModel = bestText,
                    imageEditModel = bestImage,
                    availableModels = names
                )
            )
            Result.success(names)
        } catch (t: Throwable) {
            val mapped = mapThrowableToMessages(t)
            _status.value = _status.value.copy(
                status = AiConnectionStatus.ERROR,
                statusMessageFa = mapped.first,
                statusMessageEn = mapped.second
            )
            Result.failure(t)
        }
    }

    suspend fun generateText(
        prompt: String,
        inlineParts: List<Pair<String, ByteArray>> = emptyList(),
        modelOverride: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = keyStore.loadKey()
            ?: return@withContext Result.failure(MissingApiKeyException())
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(UnknownHostException("No internet connection"))
        }

        val totalBytes = inlineParts.sumOf { it.second.size }
        if (totalBytes > 18 * 1024 * 1024) {
            return@withContext Result.failure(PayloadTooLargeException())
        }

        val model = modelOverride ?: _status.value.config.textVisionModel
        val partsJson = JSONArray()
        for ((mime, bytes) in inlineParts) {
            partsJson.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", mime)
                        .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                )
            )
        }
        partsJson.put(JSONObject().put("text", prompt))

        val payload = JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("parts", partsJson))
        )

        try {
            val responseJson = postGenerateContent(model, apiKey, payload)
            val text = extractTextFromResponse(responseJson)
            if (text.isBlank()) {
                Result.failure(IllegalStateException("Empty response from Gemini API"))
            } else {
                Result.success(text)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun generateOrEditImage(
        prompt: String,
        inlineImages: List<Pair<String, ByteArray>>,
        modelOverride: String? = null
    ): Result<AiGeneratedImageResult> = withContext(Dispatchers.IO) {
        val apiKey = keyStore.loadKey()
            ?: return@withContext Result.failure(MissingApiKeyException())
        if (!isNetworkAvailable()) {
            return@withContext Result.failure(UnknownHostException("No internet connection"))
        }

        val model = modelOverride ?: _status.value.config.imageEditModel
        val partsJson = JSONArray()
        for ((mime, bytes) in inlineImages) {
            partsJson.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", mime)
                        .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                )
            )
        }
        partsJson.put(JSONObject().put("text", prompt))

        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))

        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", partsJson)))
            .put("generationConfig", generationConfig)

        try {
            val responseJson = postGenerateContent(model, apiKey, payload)
            val candidates = responseJson.optJSONArray("candidates")
                ?: return@withContext Result.failure(IllegalStateException("No candidates in response"))
            val firstCandidate = candidates.optJSONObject(0)
                ?: return@withContext Result.failure(IllegalStateException("Empty candidate"))
            val content = firstCandidate.optJSONObject("content")
            val parts = content?.optJSONArray("parts") ?: JSONArray()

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

            if (imageBytes == null) {
                val reason = textBuilder.toString().trim().ifBlank {
                    "Selected model ($model) did not return an edited image. Select an image-generation capable Gemini model in AI Settings."
                }
                return@withContext Result.failure(IllegalStateException(reason))
            }

            Result.success(
                AiGeneratedImageResult(
                    imageBytes = imageBytes,
                    mimeType = imageMime,
                    caption = textBuilder.toString().trim()
                )
            )
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun createGeminiInpaintingProvider(): InpaintingProvider = object : InpaintingProvider {
        override val providerName: String = "Google Gemini (${_status.value.config.imageEditModel})"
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

    private fun postGenerateContent(model: String, apiKey: String, payload: JSONObject): JSONObject {
        val cleanModel = model.removePrefix("models/")
        val url = URL("${_status.value.config.baseUrl}/models/$cleanModel:generateContent")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload.toString())
            writer.flush()
        }
        val code = conn.responseCode
        val body = readStream(if (code in 200..299) conn.inputStream else conn.errorStream)
        conn.disconnect()

        if (code !in 200..299) {
            val (_, msgEn) = parseApiErrorMessage(code, body)
            throw GeminiHttpException(code, msgEn)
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
        }
    }

    private fun readStream(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun parseApiErrorMessage(code: Int, body: String): Pair<String, String> {
        val serverMsg = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()

        return when (code) {
            400 -> if (serverMsg.contains("API key", ignoreCase = true)) {
                "کلید API نامعتبر است." to "Invalid API key."
            } else {
                "درخواست نامعتبر (400): $serverMsg" to "Bad request (400): $serverMsg"
            }
            401, 403 -> "کلید API نامعتبر است یا دسترسی ندارد." to "API key is invalid or unauthorized."
            404 -> "مدل انتخاب‌شده در دسترس نیست (404): $serverMsg" to "Selected model unavailable (404): $serverMsg"
            413 -> "حجم فایل ارسالی بیش از حد مجاز است." to "Uploaded file exceeds size limit."
            429 -> "محدودیت درخواست یا پایان سهمیه API (429)." to "Rate limit or API quota exceeded (429)."
            in 500..599 -> "خطای سرور Gemini ($code). کمی بعد تلاش کنید." to "Gemini server error ($code). Try again later."
            else -> "خطای سرویس ($code): $serverMsg" to "Service error ($code): $serverMsg"
        }
    }

    private fun mapThrowableToMessages(t: Throwable): Pair<String, String> = when (t) {
        is MissingApiKeyException ->
            "کلید API تنظیم نشده است. ابتدا در بخش راهنمای هوش مصنوعی کلید خود را وارد کنید." to
                "API key not configured. Enter your key in the AI Guide screen first."
        is UnknownHostException ->
            "عدم اتصال به اینترنت یا خطای DNS." to "No internet connection or DNS failure."
        is SocketTimeoutException ->
            "زمان انتظار پاسخ سرور به پایان رسید." to "Request timed out while waiting for AI response."
        is PayloadTooLargeException ->
            "حجم فایل بیش از سقف مجاز (۱۸ مگابایت) است." to "File size exceeds 18 MB upload limit."
        is GeminiHttpException -> {
            val (fa, en) = parseApiErrorMessage(t.code, t.message ?: "")
            fa to en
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
class GeminiHttpException(val code: Int, message: String) : Exception(message)
