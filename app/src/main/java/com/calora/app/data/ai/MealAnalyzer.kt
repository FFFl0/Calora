package com.calora.app.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.models.messages.Base64ImageSource
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.ImageBlockParam
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.calora.app.data.remote.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/** One component the analyser believes is on the plate. Values are estimates. */
@Serializable
data class DetectedItem(
    val name: String,
    val nameEn: String = "",
    val grams: Double,
    val kcal100: Double,
    val protein100: Double,
    val fat100: Double,
    val carbs100: Double,
    /** 0..1 — how sure the analyser is that this item is present. */
    val confidence: Double,
)

@Serializable
data class MealAnalysis(
    val dish: String,
    val items: List<DetectedItem>,
    val notes: String = "",
)

open class AnalysisException(message: String) : Exception(message)

/** HTTP 400 from a provider — e.g. a model that doesn't support the requested output format. */
private class BadRequestException(message: String) : AnalysisException(message)

/**
 * Photo meal analysis via Claude vision (Premium, needs the user's API key): returns a
 * structured breakdown with per-ingredient gram estimates. It is an estimate, not a
 * measurement, so the UI always routes the result through a review step.
 */
class MealAnalyzer(private val context: Context) {

    // ── Claude ───────────────────────────────────────────────────
    /** Catalogue names appended to the prompt so the model reuses them verbatim. */
    private val catalogueNames: String by lazy {
        val names = runCatching {
            context.assets.open("foods_seed.csv").bufferedReader().readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.substringBefore(';') }
        }.getOrDefault(emptyList())
        if (names.isEmpty()) "" else "\n\nНазвания из справочника (если компонент совпадает, используй название дословно, " +
            "учитывая состояние: «отварной», а не «сухой», если продукт приготовлен): " + names.joinToString("; ")
    }

    /** Analyses the photo with the chosen provider; values are estimates for the review step. */
    suspend fun analyze(uri: Uri, provider: AiProvider, apiKey: String, model: String, hint: String?): MealAnalysis = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw AnalysisException("Добавьте API-ключ в профиле, чтобы включить анализ по фото")
        val b64 = encodeJpeg(loadBitmap(uri, 1280))
        val ask = buildString {
            append("Разбери блюдо на фото на компоненты и оцени массу каждого.")
            if (!hint.isNullOrBlank()) append(" Уточнение от пользователя: ").append(hint.trim())
        }
        val text = when (provider) {
            AiProvider.ANTHROPIC -> claude(b64, apiKey, model.ifBlank { MODEL }, ask)
            AiProvider.OPENAI -> openAiCompatible(OPENAI_URL, b64, apiKey, model, ask, provider)
            AiProvider.OPENROUTER -> openAiCompatible(OPENROUTER_URL, b64, apiKey, model, ask, provider)
            AiProvider.GEMINI -> gemini(b64, apiKey, model, ask)
        }
        val parsed = runCatching { Network.json.decodeFromString(MealAnalysis.serializer(), extractJson(text)) }
            .getOrElse { throw AnalysisException("Ответ модели не удалось разобрать. Попробуйте ещё раз или выберите другую модель") }
        if (parsed.items.isEmpty()) throw AnalysisException("Еда на фото не найдена. Попробуйте снять ближе и при хорошем свете")
        parsed.copy(items = parsed.items.filter { it.grams > 0 && it.kcal100 >= 0 }.map {
            it.copy(grams = it.grams.coerceIn(1.0, 2000.0), confidence = it.confidence.coerceIn(0.0, 1.0))
        })
    }

    private fun claude(b64: String, apiKey: String, model: String, ask: String): String {

        val client = AnthropicOkHttpClient.builder()
            .apiKey(apiKey)
            .timeout(Duration.ofSeconds(90))
            .maxRetries(2)
            .build()

        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .system(SYSTEM_PROMPT + catalogueNames)
            .outputConfig(
                OutputConfig.builder()
                    .effort(OutputConfig.Effort.MEDIUM)
                    .format(JsonOutputFormat.builder().schema(schema()).build())
                    .build()
            )
            // Server-side refusal fallback: if the primary model declines, the API
            // retries on a fallback model it picks by refusal category.
            .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .addUserMessageOfContentBlockParams(
                listOf(
                    ContentBlockParam.ofImage(
                        ImageBlockParam.builder().source(
                            Base64ImageSource.builder().mediaType(Base64ImageSource.MediaType.IMAGE_JPEG).data(b64).build()
                        ).build()
                    ),
                    ContentBlockParam.ofText(TextBlockParam.builder().text(ask).build()),
                )
            )
            .build()

        val message = try {
            client.messages().create(params)
        } catch (e: UnauthorizedException) {
            throw AnalysisException("Ключ Claude API не принят. Проверьте его в профиле")
        } catch (e: RateLimitException) {
            throw AnalysisException("Слишком много запросов. Попробуйте через минуту")
        } catch (e: AnthropicServiceException) {
            throw AnalysisException("Сервис анализа недоступен (${e.statusCode()})")
        } catch (e: AnthropicIoException) {
            throw AnalysisException("Нет соединения. Анализ по фото требует интернета")
        } finally {
            client.close()
        }

        if (message.stopReason().orElse(null) == StopReason.REFUSAL)
            throw AnalysisException("Не удалось проанализировать это изображение")
        return message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
    }

    // ── OpenAI and OpenRouter (Chat Completions) ─────────────────
    private fun openAiCompatible(url: String, b64: String, apiKey: String, model: String, ask: String, provider: AiProvider): String =
        try {
            openAiCompatible(url, b64, apiKey, model, ask, provider, strictSchema = true)
        } catch (e: BadRequestException) {
            // Not every OpenRouter model accepts json_schema: retry with the schema in the prompt.
            if (provider != AiProvider.OPENROUTER) throw e
            openAiCompatible(url, b64, apiKey, model, ask + "\n\nОтветь только JSON по схеме: " + jsonSchema(), provider, strictSchema = false)
        }

    private fun openAiCompatible(url: String, b64: String, apiKey: String, model: String, ask: String, provider: AiProvider, strictSchema: Boolean): String {
        val body = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", SYSTEM_PROMPT + catalogueNames) }
                addJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        addJsonObject { put("type", "text"); put("text", ask) }
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") { put("url", "data:image/jpeg;base64,$b64") }
                        }
                    }
                }
            }
            if (strictSchema) putJsonObject("response_format") {
                put("type", "json_schema")
                putJsonObject("json_schema") { put("name", "meal_analysis"); put("strict", true); put("schema", jsonSchema()) }
            }
        }
        val headers = buildMap {
            put("Authorization", "Bearer $apiKey")
            if (provider == AiProvider.OPENROUTER) put("X-Title", "Calora")
        }
        val root = post(url, headers, body, provider)
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw AnalysisException("Модель вернула пустой ответ")
        val msg = choice["message"]?.jsonObject
        msg?.get("refusal")?.jsonPrimitive?.contentOrNull?.let { throw AnalysisException("Не удалось проанализировать это изображение") }
        return msg?.get("content")?.jsonPrimitive?.contentOrNull ?: throw AnalysisException("Модель вернула пустой ответ")
    }

    // ── Google Gemini ────────────────────────────────────────────
    private fun gemini(b64: String, apiKey: String, model: String, ask: String): String {
        val body = buildJsonObject {
            putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", SYSTEM_PROMPT + catalogueNames) } } }
            putJsonArray("contents") {
                addJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        addJsonObject { putJsonObject("inlineData") { put("mimeType", "image/jpeg"); put("data", b64) } }
                        addJsonObject { put("text", ask + "\n\nОтветь только JSON по схеме: " + jsonSchema()) }
                    }
                }
            }
            putJsonObject("generationConfig") { put("responseMimeType", "application/json") }
        }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent"
        val root = post(url, mapOf("x-goog-api-key" to apiKey), body, AiProvider.GEMINI)
        val cand = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw AnalysisException("Не удалось проанализировать это изображение")
        return cand["content"]?.jsonObject?.get("parts")?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }?.joinToString("")
            ?.takeIf { it.isNotBlank() } ?: throw AnalysisException("Модель вернула пустой ответ")
    }

    private val http by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun post(url: String, headers: Map<String, String>, body: JsonObject, provider: AiProvider): JsonObject {
        val req = okhttp3.Request.Builder().url(url)
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val (code, text) = try {
            http.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: java.io.IOException) {
            throw AnalysisException("Нет соединения. Анализ по фото требует интернета")
        }
        val root = runCatching { Network.json.parseToJsonElement(text).jsonObject }.getOrNull()
        if (code !in 200..299) {
            val detail = root?.get("error")?.let { e -> (e as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: (e as? JsonPrimitive)?.contentOrNull }
            if (code == 400) throw BadRequestException("Сервис ${provider.title} отклонил запрос" + (detail?.let { ": " + it.take(160) } ?: ""))
            throw AnalysisException(
                when (code) {
                    401, 403 -> "Ключ ${provider.title} не принят. Проверьте его в профиле"
                    404 -> "Модель не найдена. Проверьте название модели в профиле"
                    429 -> "Слишком много запросов или закончился баланс. Попробуйте позже"
                    else -> "Сервис ${provider.title} ответил ошибкой ($code)" + (detail?.let { ": " + it.take(160) } ?: "")
                }
            )
        }
        return root ?: throw AnalysisException("Ответ модели не удалось разобрать")
    }

    /** Some models wrap JSON in a code fence or add a sentence around it. */
    private fun extractJson(text: String): String {
        val start = text.indexOf('{'); val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else text
    }

    /** The same schema as the Claude request, as plain JSON for the other providers. */
    private fun jsonSchema(): JsonObject {
        fun str() = buildJsonObject { put("type", "string") }
        fun num() = buildJsonObject { put("type", "number") }
        val itemKeys = listOf("name", "nameEn", "grams", "kcal100", "protein100", "fat100", "carbs100", "confidence")
        val item = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { itemKeys.forEach { k -> put(k, if (k == "name" || k == "nameEn") str() else num()) } }
            putJsonArray("required") { itemKeys.forEach { add(JsonPrimitive(it)) } }
            put("additionalProperties", false)
        }
        return buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                put("dish", str())
                putJsonObject("items") { put("type", "array"); put("items", item) }
                put("notes", str())
            }
            putJsonArray("required") { listOf("dish", "items", "notes").forEach { add(JsonPrimitive(it)) } }
            put("additionalProperties", false)
        }
    }

    private fun schema(): JsonOutputFormat.Schema {
        val num = mapOf("type" to "number")
        val item = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "name" to mapOf("type" to "string", "description" to "Название компонента по-русски, как в справочнике продуктов (например «Рис белый отварной»)"),
                "nameEn" to mapOf("type" to "string"),
                "grams" to num + ("description" to "Оценка массы компонента на тарелке в граммах"),
                "kcal100" to num, "protein100" to num, "fat100" to num, "carbs100" to num,
                "confidence" to num + ("description" to "Уверенность 0..1 в том, что компонент присутствует"),
            ),
            "required" to listOf("name", "nameEn", "grams", "kcal100", "protein100", "fat100", "carbs100", "confidence"),
            "additionalProperties" to false,
        )
        return JsonOutputFormat.Schema.builder()
            .putAdditionalProperty("type", JsonValue.from("object"))
            .putAdditionalProperty(
                "properties", JsonValue.from(
                    mapOf(
                        "dish" to mapOf("type" to "string"),
                        "items" to mapOf("type" to "array", "items" to item),
                        "notes" to mapOf("type" to "string", "description" to "Что могло исказить оценку: скрытые масла, соусы, размер тарелки"),
                    )
                )
            )
            .putAdditionalProperty("required", JsonValue.from(listOf("dish", "items", "notes")))
            .putAdditionalProperty("additionalProperties", JsonValue.from(false))
            .build()
    }

    // ── Image helpers ────────────────────────────────────────────
    internal fun loadBitmap(uri: Uri, maxSide: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // inJustDecodeBounds always returns null — success is judged by the filled-in size.
        val opened = runCatching { resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds); true } }.getOrNull()
        if (opened != true || bounds.outWidth <= 0 || bounds.outHeight <= 0) throw AnalysisException("Не удалось открыть фото")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val raw = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw AnalysisException("Не удалось прочитать фото")
        val rotation = runCatching { resolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } }.getOrNull() ?: 0f
        val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height))
        if (rotation == 0f && scale == 1f) return raw
        val m = Matrix().apply { postRotate(rotation); postScale(scale, scale) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    }

    private fun encodeJpeg(b: Bitmap): String {
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        const val MODEL = "claude-opus-5-5"
        private const val OPENAI_URL = "https://api.openai.com/v1/chat/completions"
        private const val OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions"

        private val SYSTEM_PROMPT = """
            Ты — модуль оценки состава блюда в приложении-дневнике питания. По фотографии ты
            перечисляешь видимые компоненты блюда и оцениваешь массу каждого в граммах,
            а также типичную пищевую ценность на 100 г (ккал, белки, жиры, углеводы).
            Опирайся на размер посуды, приборов и рук в кадре как на масштаб. Учитывай вероятные
            скрытые компоненты (масло для жарки, заправка), если они типичны для блюда, и укажи их
            отдельными строками с пониженной уверенностью. Названия давай по-русски в форме
            справочника продуктов («Куриная грудка запечённая», «Рис белый отварной»).
            Это оценка, не измерение: пользователь проверит и исправит результат. Если еды на фото
            нет, верни пустой список items.
        """.trimIndent()

    }
}
