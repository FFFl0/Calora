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
import com.calora.app.data.ai.AnalyzerEngine
import com.calora.app.data.ai.MealAnalyzer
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
    var engine by mutableStateOf(AnalyzerEngine.ON_DEVICE)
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
        viewModelScope.launch {
            val s = c.settings.get(userId)
            premium = s.premium; hasKey = s.claudeApiKey.isNotBlank()
            engine = if (premium && hasKey) AnalyzerEngine.CLAUDE else AnalyzerEngine.ON_DEVICE
            analyze()
        }
    }

    fun analyze() {
        job?.cancel()
        job = viewModelScope.launch {
            running = true; error = null; analyzed = false; items.clear(); notes = null
            try {
                stage = Stage.IMAGE
                val uri = Uri.parse(photoUri)
                if (engine == AnalyzerEngine.CLAUDE) {
                    val key = c.settings.get(userId).claudeApiKey
                    stage = Stage.DETECT
                    val res = c.analyzer.analyzeWithClaude(uri, key, hint)
                    stage = Stage.PORTION
                    dish = res.dish
                    notes = res.notes.takeIf { it.isNotBlank() }
                    stage = Stage.NUTRITION
                    res.items.forEach { d ->
                        // Prefer catalogue values when a close match exists; keep model grams.
                        val match = c.foods.searchLocal(d.name, userId).firstOrNull { closeEnough(it.name, d.name) }
                        items += ReviewItem(
                            name = match?.name ?: d.name, grams = Fmt.grams(d.grams),
                            per100 = match?.let { Macros(it.kcal100, it.protein100, it.fat100, it.carbs100) }
                                ?: Macros(d.kcal100, d.protein100, d.fat100, d.carbs100),
                            confidence = d.confidence, foodId = match?.id,
                        )
                    }
                    c.settings.countScan(userId, LocalDate.now().toEpochDay())
                } else {
                    stage = Stage.DETECT
                    val labels = c.analyzer.labelOnDevice(uri)
                    stage = Stage.PORTION
                    val seen = mutableSetOf<String>()
                    for ((label, conf) in labels) {
                        val q = MealAnalyzer.LABEL_QUERIES[label.lowercase()] ?: continue
                        val f = c.foods.searchLocal(q, userId).firstOrNull() ?: continue
                        if (!seen.add(f.id)) continue
                        items += ReviewItem(name = f.name, grams = Fmt.grams(f.servingG), per100 = f.macros(), confidence = conf.toDouble(), foodId = f.id)
                        if (items.size >= 4) break
                    }
                    stage = Stage.NUTRITION
                    dish = items.firstOrNull()?.name ?: ""
                    if (items.isEmpty()) error = "На устройстве не удалось уверенно определить блюдо. Добавьте продукты из базы вручную" +
                        if (!premium) " или включите расширенный анализ в Premium." else "."
                    else notes = "Быстрый анализ на устройстве распознаёт тип еды, но не измеряет порцию: вес выставлен по типичной порции. Проверьте его."
                }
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

    fun switchEngine(e: AnalyzerEngine) { if (engine != e) { engine = e; analyze() } }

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

    private fun closeEnough(a: String, b: String): Boolean {
        val x = a.lowercase().replace('ё', 'е'); val y = b.lowercase().replace('ё', 'е')
        if (x == y || x.startsWith(y) || y.startsWith(x)) return true
        val wa = x.split(' ').filter { it.length > 2 }.toSet(); val wb = y.split(' ').filter { it.length > 2 }.toSet()
        if (wa.isEmpty() || wb.isEmpty()) return false
        return wa.intersect(wb).size.toDouble() / minOf(wa.size, wb.size) >= 0.99
    }
}
