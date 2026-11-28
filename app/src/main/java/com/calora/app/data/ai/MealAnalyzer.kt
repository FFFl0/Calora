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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.time.Duration
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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

enum class AnalyzerEngine { ON_DEVICE, CLAUDE }

class AnalysisException(message: String) : Exception(message)

/**
 * Two engines behind one interface:
 *  • ON_DEVICE — ML Kit image labelling (free, offline). Produces food *candidates*
 *    that are matched against the catalogue; portions start at a typical serving.
 *  • CLAUDE — vision model returns a structured breakdown with per-ingredient gram
 *    estimates (Premium, needs the user's API key).
 * Neither is a measurement: the UI always routes the result through a review step.
 */
class MealAnalyzer(private val context: Context) {

    // ── On-device ────────────────────────────────────────────────
    /** Returns English food labels with confidence, most likely first. */
    suspend fun labelOnDevice(uri: Uri): List<Pair<String, Float>> = withContext(Dispatchers.Default) {
        val bitmap = loadBitmap(uri, 1024)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.45f).build())
        try {
            suspendCancellableCoroutine { cont ->
                labeler.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { labels -> cont.resume(labels.map { it.text to it.confidence }) }
                    .addOnFailureListener { cont.resumeWithException(AnalysisException("Не удалось распознать изображение")) }
            }
        } finally {
            labeler.close()
        }
    }

    // ── Claude ───────────────────────────────────────────────────
    suspend fun analyzeWithClaude(uri: Uri, apiKey: String, hint: String?): MealAnalysis = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw AnalysisException("Добавьте ключ Claude API в профиле, чтобы включить расширенный анализ")
        val b64 = encodeJpeg(loadBitmap(uri, 1280))

        val client = AnthropicOkHttpClient.builder()
            .apiKey(apiKey)
            .timeout(Duration.ofSeconds(90))
            .maxRetries(2)
            .build()

        val params = MessageCreateParams.builder()
            .model(MODEL)
            .maxTokens(16000L)
            .system(SYSTEM_PROMPT)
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
                    ContentBlockParam.ofText(
                        TextBlockParam.builder().text(
                            buildString {
                                append("Разбери блюдо на фото на компоненты и оцени массу каждого.")
                                if (!hint.isNullOrBlank()) append(" Уточнение от пользователя: ").append(hint.trim())
                            }
                        ).build()
                    ),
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
        val text = message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
        val parsed = runCatching { Network.json.decodeFromString(MealAnalysis.serializer(), text) }
            .getOrElse { throw AnalysisException("Ответ модели не удалось разобрать. Попробуйте ещё раз") }
        if (parsed.items.isEmpty()) throw AnalysisException("Еда на фото не найдена. Попробуйте снять ближе и при хорошем свете")
        parsed.copy(items = parsed.items.filter { it.grams > 0 && it.kcal100 >= 0 }.map {
            it.copy(grams = it.grams.coerceIn(1.0, 2000.0), confidence = it.confidence.coerceIn(0.0, 1.0))
        })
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

        /** Maps ML Kit's English labels to catalogue search terms (Russian). */
        val LABEL_QUERIES: Map<String, String> = mapOf(
            "pizza" to "пицца", "bread" to "хлеб", "cake" to "печенье", "cookie" to "печенье",
            "fruit" to "яблоко", "apple" to "яблоко", "banana" to "банан", "orange" to "апельсин",
            "strawberry" to "клубника", "grape" to "виноград", "vegetable" to "салат из свежих овощей",
            "salad" to "салат", "egg" to "яйцо", "meat" to "говядина", "steak" to "стейк",
            "chicken" to "куриная грудка", "fish" to "лосось", "seafood" to "креветки", "shrimp" to "креветки",
            "sushi" to "суши", "noodle" to "лапша", "pasta" to "паста", "spaghetti" to "спагетти",
            "rice" to "рис", "soup" to "суп", "sandwich" to "хлеб", "hamburger" to "бургер",
            "burger" to "бургер", "hot dog" to "сосиски", "french fries" to "картофель фри",
            "potato" to "картофель", "cheese" to "сыр", "milk" to "молоко", "coffee" to "кофе",
            "tea" to "чай", "juice" to "сок", "drink" to "сок", "ice cream" to "мороженое",
            "chocolate" to "шоколад", "dessert" to "мороженое", "pancake" to "блины", "cereal" to "гранола",
            "breakfast" to "овсяная каша", "porridge" to "каша", "berry" to "черника", "nut" to "миндаль",
            "tomato" to "помидор", "cucumber" to "огурец", "carrot" to "морковь", "broccoli" to "брокколи",
            "avocado" to "авокадо", "mushroom" to "шампиньоны", "corn" to "кукуруза", "bean" to "фасоль",
            "yogurt" to "йогурт", "dumpling" to "пельмени", "pie" to "выпечка", "croissant" to "круассан",
            "wine" to "вино", "beer" to "пиво", "lemon" to "грейпфрут", "watermelon" to "арбуз",
        )
    }
}
