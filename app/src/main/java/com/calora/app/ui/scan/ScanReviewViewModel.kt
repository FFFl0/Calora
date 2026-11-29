package com.calora.app.ui.scan

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.ai.AnalysisException
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.Meal
import com.calora.app.domain.Fmt
import com.calora.app.domain.Macros
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

/** An editable line of the review table. */
data class ReviewItem(
    val key: String = UUID.randomUUID().toString(),
    val name: String,
    val grams: String,
    val per100: Macros,
    val confidence: Double?,
    /** Catalogue food the values come from; null = model estimate only. */
    val foodId: String?,
) {
    val gramsValue get() = Fmt.parse(grams)
    val total get() = Macros.of(per100, gramsValue ?: 0.0)
}

enum class Stage(val title: String) {
    IMAGE("Подготовка изображения"), DETECT("Определение продуктов"), PORTION("Оценка массы"), NUTRITION("Расчёт КБЖУ")
}

class ScanReviewViewModel(private val c: AppContainer, private val userId: String, val photoUri: String, private val date: LocalDate, meal: Meal) : ViewModel() {
    var meal by mutableStateOf(meal)
    var stage by mutableStateOf<Stage?>(null); private set
    var running by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var dish by mutableStateOf("")
    var notes by mutableStateOf<String?>(null); private set
    var hint by mutableStateOf("")
    val items = mutableStateListOf<ReviewItem>()
    var analyzed by mutableStateOf(false); private set
    var premium by mutableStateOf(false); private set
    var hasKey by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set
    private var job: Job? = null

    val total: Macros get() = items.fold(Macros()) { a, i -> a + i.total }

    init {
        analyze()
    }

    fun analyze() {
        job?.cancel()
        job = viewModelScope.launch {
            running = true; error = null; analyzed = false; items.clear(); notes = null
            try {
                stage = Stage.IMAGE
                val uri = Uri.parse(photoUri)
                val settings = c.settings.get(userId)
                premium = settings.premium; hasKey = settings.claudeApiKey.isNotBlank()
                if (!premium) throw AnalysisException("Анализ по фото доступен в Premium")
                if (!hasKey) throw AnalysisException("Добавьте ключ Claude API в профиле, чтобы включить анализ по фото")
                val key = settings.claudeApiKey
                stage = Stage.DETECT
                val res = c.analyzer.analyzeWithClaude(uri, key, hint)
                stage = Stage.PORTION
                dish = res.dish
                notes = res.notes.takeIf { it.isNotBlank() }
                stage = Stage.NUTRITION
                res.items.forEach { d ->
                    // Prefer catalogue values when a close match exists; keep model grams.
                    val match = catalogueMatch(d)
                    items += ReviewItem(
                        name = match?.name ?: d.name, grams = Fmt.grams(d.grams),
                        per100 = match?.let { Macros(it.kcal100, it.protein100, it.fat100, it.carbs100) }
                            ?: Macros(d.kcal100, d.protein100, d.fat100, d.carbs100),
                        confidence = d.confidence, foodId = match?.id,
                    )
                }
                c.settings.countScan(userId, LocalDate.now().toEpochDay())
                analyzed = true
            } catch (e: AnalysisException) {
                error = e.message
            } catch (e: Exception) {
                error = "Не удалось проанализировать фото"
            } finally {
                running = false; stage = null
            }
        }
    }


    fun setGrams(key: String, g: String) {
        val i = items.indexOfFirst { it.key == key }; if (i >= 0) items[i] = items[i].copy(grams = g.filter { it.isDigit() || it == ',' || it == '.' }.take(5))
    }
    fun remove(key: String) { items.removeAll { it.key == key } }
    fun replace(key: String?, f: FoodEntity) {
        val i = items.indexOfFirst { it.key == key }
        val item = ReviewItem(name = f.name, grams = if (i >= 0) items[i].grams else Fmt.grams(f.servingG), per100 = f.macros(), confidence = null, foodId = f.id)
        if (i >= 0) items[i] = item else items += item
        if (dish.isBlank()) dish = f.name
    }

    fun save(onDone: (Int) -> Unit) {
        if (items.isEmpty()) { error = "Добавьте хотя бы один продукт"; return }
        if (items.any { (it.gramsValue ?: 0.0) !in 1.0..2000.0 }) { error = "Проверьте вес: от 1 до 2000 г"; return }
        saving = true
        viewModelScope.launch {
            try {
                items.forEach { i ->
                    c.diary.addRaw(
                        userId, date, meal, i.name, i.gramsValue!!, i.per100.kcal, i.per100.protein, i.per100.fat, i.per100.carbs,
                        foodId = i.foodId, photoUri = photoUri, estimated = true,
                    )
                }
                onDone(items.size)
            } catch (e: Exception) { error = e.message } finally { saving = false }
        }
    }

    suspend fun search(q: String) = c.foods.searchLocal(q, userId)

    private fun FoodEntity.macros() = Macros(kcal100, protein100, fat100, carbs100)

    private fun norm(s: String) = s.lowercase().replace('ё', 'е').trim()

    /**
     * Catalogue food for a model-detected item, or null to keep the model's own values.
     * Guards against the matches that used to skew totals: a bare "Рис" landing on dry
     * rice, "Куриная грудка" on raw breast — and, as a last check, any match whose
     * energy differs too much from what the model estimated for the cooked food.
     */
    private suspend fun catalogueMatch(d: com.calora.app.data.ai.DetectedItem): FoodEntity? {
        val want = norm(d.name)
        val words = want.split(' ', ',', '(', ')').filter { it.length > 2 }
        if (words.isEmpty()) return null
        val rawMarkers = setOf("сухой", "сухая", "сухие", "сырой", "сырая", "сырое", "хлопья", "мука")
        val pool = (c.foods.searchLocal(want, userId) + c.foods.searchLocal(words.first(), userId))
            .distinctBy { it.id }
            .filter { it.source == com.calora.app.data.db.FoodSource.SEED || it.source == com.calora.app.data.db.FoodSource.RECIPE || it.source == com.calora.app.data.db.FoodSource.CUSTOM }
        val match = pool.firstOrNull { norm(it.name) == want } ?: pool.filter { f ->
            val n = norm(f.name)
            words.all { it in n } &&
                rawMarkers.none { m -> m in n.split(' ') && m !in want.split(' ') }
        }.minByOrNull { it.name.length } ?: return null
        val ratio = if (d.kcal100 > 0) match.kcal100 / d.kcal100 else 1.0
        return match.takeIf { d.kcal100 <= 0 || ratio in 0.6..1.6 }
    }
}
