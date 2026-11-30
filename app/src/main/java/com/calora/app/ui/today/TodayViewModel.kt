package com.calora.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.Meal
import com.calora.app.data.db.ProfileEntity
import com.calora.app.data.db.UserEntity
import com.calora.app.data.db.WeightEntity
import com.calora.app.domain.Macros
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

data class MealGroup(val meal: Meal, val entries: List<DiaryEntryEntity>) {
    val total: Macros get() = entries.fold(Macros()) { a, e -> a + Macros(e.kcal, e.protein, e.fat, e.carbs) }
    val firstAt: Long? get() = entries.minOfOrNull { it.eatenAt }
    val photos: List<String> get() = entries.mapNotNull { it.photoUri }.distinct()
}

data class DayState(
    val loading: Boolean = true,
    val date: LocalDate = LocalDate.now(),
    val user: UserEntity? = null,
    val profile: ProfileEntity? = null,
    val meals: List<MealGroup> = Meal.entries.map { MealGroup(it, emptyList()) },
    val activityKcal: Int = 0,
    val note: String = "",
    val waterMl: Int = 0,
    val steps: Int = 0,
    val weights: List<WeightEntity> = emptyList(),
    val units: com.calora.app.data.db.UnitSystem = com.calora.app.data.db.UnitSystem.METRIC,
) {
    val eaten: Macros get() = meals.fold(Macros()) { a, g -> a + g.total }
    val goal: Int get() = profile?.kcalTarget ?: 0
    val budget: Double get() = (goal + activityKcal).toDouble()
    val remaining: Double get() = budget - eaten.kcal
    val isEmpty: Boolean get() = meals.all { it.entries.isEmpty() }
    val latestWeight: WeightEntity? get() = weights.lastOrNull()
    /** ~30 ml per kg of body weight, rounded to a glass (250 ml), 1.5–3.5 l. */
    val waterGoalMl: Int get() {
        val kg = latestWeight?.weightKg ?: profile?.startWeightKg ?: return 2000
        return ((kg * 30 / 250).roundToInt() * 250).coerceIn(1500, 3500)
    }
    /** Change vs the measurement closest to 7 days before the latest one. */
    val weeklyDelta: Double? get() {
        val last = latestWeight ?: return null
        val ref = weights.filter { it.date <= last.date - 6 }.maxByOrNull { it.date } ?: return null
        return last.weightKg - ref.weightKg
    }
}

/** A food that would close today's protein gap within the remaining calories. */
data class FoodTip(val foodId: String, val name: String, val grams: Double, val kcal: Double, val protein: Double)

/** Protein-dense, ready-to-eat catalogue foods used for tips, best first. */
private val TIP_FOODS = listOf(
    "Творог 5%", "Йогурт греческий 2%", "Куриная грудка запечённая", "Яйцо варёное",
    "Тунец консервированный в собственном соку", "Креветки варёные", "Кефир 1%", "Протеиновый коктейль", "Творог 0%",
)

/**
 * Up to three tips when protein lags: each portion is sized to the gap, capped at a
 * sensible serving and at the calories left for the day.
 */
fun proteinTips(s: DayState, seed: Map<String, FoodEntity>): List<FoodTip> {
    val p = s.profile ?: return emptyList()
    val gap = p.proteinG - s.eaten.protein
    val kcalLeft = s.remaining
    if (gap < 15 || kcalLeft < 80 || s.date != LocalDate.now()) return emptyList()
    return TIP_FOODS.mapNotNull { seed[it] }.mapNotNull { f ->
        if (f.protein100 <= 0) return@mapNotNull null
        val byGap = gap / f.protein100 * 100
        val byKcal = kcalLeft / f.kcal100 * 100
        val grams = (minOf(byGap, byKcal, f.servingG * 2) / 10).roundToInt() * 10.0
        if (grams < 30) null else FoodTip(f.id, f.name, grams, f.kcal100 * grams / 100, f.protein100 * grams / 100)
    }.sortedByDescending { it.protein / it.kcal }.take(3)
}

/** Shared by Today and Diary: one day of the user's diary, reactive to every write. */
@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    val date = MutableStateFlow(LocalDate.now())

    val state: StateFlow<DayState> = date.flatMapLatest { d ->
        combine(
            c.diary.observeDay(userId, d),
            c.profiles.observe(userId),
            c.diary.observeDayLog(userId, d),
            c.weights.observe(userId),
            combine(c.auth.observeUser(userId), c.settings.settings(userId)) { u, s -> u to s.units },
        ) { entries, profile, log, weights, (user, units) ->
            DayState(
                loading = false, date = d, user = user, profile = profile,
                meals = Meal.entries.map { m -> MealGroup(m, entries.filter { it.meal == m }) },
                activityKcal = log?.activityKcal ?: 0, note = log?.note.orEmpty(), waterMl = log?.waterMl ?: 0, steps = log?.steps ?: 0, weights = weights, units = units,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DayState())

    /** Daily totals for the month around the selected date (calendar marks in Diary). */
    val monthTotals = date.flatMapLatest { d ->
        val first = d.withDayOfMonth(1)
        c.diary.observeTotals(userId, first, first.plusMonths(1).minusDays(1))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val seed = MutableStateFlow<Map<String, FoodEntity>>(emptyMap())
    val tips: StateFlow<List<FoodTip>> = combine(state, seed) { st, sd -> if (st.loading) emptyList() else proteinTips(st, sd) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch { c.foods.ensureSeeded(); seed.value = c.foods.seedByName() }
        viewModelScope.launch { c.health.syncIfEnabled(userId) }
    }

    fun shift(days: Long) { date.value = date.value.plusDays(days).coerceAtMost(LocalDate.now().plusDays(1)) }
    fun goTo(d: LocalDate) { date.value = d }

    fun setActivity(kcal: Int, onError: (String) -> Unit) = viewModelScope.launch {
        runCatching { c.diary.setActivity(userId, date.value, kcal) }.onFailure { onError(it.message ?: "Ошибка") }
    }

    fun setNote(note: String) = viewModelScope.launch { c.diary.setNote(userId, date.value, note) }

    fun saveSet(name: String, entries: List<DiaryEntryEntity>, onDone: (String?) -> Unit) = viewModelScope.launch {
        onDone(runCatching { c.mealSets.saveFrom(userId, name, entries) }.exceptionOrNull()?.message)
    }

    fun addWater(ml: Int) = viewModelScope.launch { c.diary.addWater(userId, date.value, ml) }

    fun delete(e: DiaryEntryEntity) = viewModelScope.launch { c.diary.delete(e) }
    fun restore(e: DiaryEntryEntity) = viewModelScope.launch { c.diary.restore(e) }

    fun copyFromPrevious(onDone: (Int) -> Unit) = viewModelScope.launch {
        onDone(c.diary.copyDay(userId, date.value.minusDays(1), date.value))
    }
}

private fun LocalDate.coerceAtMost(max: LocalDate) = if (isAfter(max)) max else this
