package com.calora.app.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.db.DayTotals
import com.calora.app.data.db.ProfileEntity
import com.calora.app.data.db.WeightEntity
import com.calora.app.domain.Fmt
import com.calora.app.ui.components.DayStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Period(val days: Int, val label: String) { WEEK(7, "Неделя"), MONTH(30, "Месяц"), QUARTER(90, "3 месяца") }

data class Insight(val title: String, val text: String)

data class InsightsState(
    val loading: Boolean = true,
    val period: Period = Period.WEEK,
    val from: LocalDate = LocalDate.now(),
    val to: LocalDate = LocalDate.now(),
    val days: List<LocalDate> = emptyList(),
    val totals: Map<Long, DayTotals> = emptyMap(),
    val activity: Map<Long, Int> = emptyMap(),
    val profile: ProfileEntity? = null,
    val weights: List<WeightEntity> = emptyList(),
    val premium: Boolean = false,
) {
    val goal: Int get() = profile?.kcalTarget ?: 0
    val logged: List<DayTotals> get() = days.mapNotNull { totals[it.toEpochDay()] }
    val avgKcal: Double get() = logged.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.kcal } / l.size } ?: 0.0
    val avgProtein: Double get() = logged.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.protein } / l.size } ?: 0.0
    val avgFat: Double get() = logged.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.fat } / l.size } ?: 0.0
    val avgCarbs: Double get() = logged.takeIf { it.isNotEmpty() }?.let { l -> l.sumOf { it.carbs } / l.size } ?: 0.0

    fun budget(d: LocalDate) = goal + (activity[d.toEpochDay()] ?: 0)

    fun status(d: LocalDate): DayStatus {
        val t = totals[d.toEpochDay()] ?: return DayStatus.NONE
        val b = budget(d).toDouble().takeIf { it > 0 } ?: return DayStatus.NONE
        return when {
            t.kcal > b * 1.1 -> DayStatus.OVER
            t.kcal < b * 0.9 -> DayStatus.UNDER
            else -> DayStatus.WITHIN
        }
    }
    val withinCount: Int get() = days.count { status(it) == DayStatus.WITHIN }

    val periodWeights: List<WeightEntity> get() = weights.filter { it.date in from.toEpochDay()..to.toEpochDay() }
    val weightDelta: Double? get() = periodWeights.takeIf { it.size >= 2 }?.let { it.last().weightKg - it.first().weightKg }

    /** Rule-based observations from the user's own data (Premium). */
    val insights: List<Insight> get() {
        val p = profile ?: return emptyList()
        val out = mutableListOf<Insight>()
        val l = logged
        if (l.size < 3) return listOf(Insight("Мало данных", "Наблюдения появятся, когда в периоде будет хотя бы 3 дня с записями."))
        val lowProtein = l.count { it.protein < p.proteinG * 0.8 }
        if (lowProtein >= l.size / 2.0) out += Insight(
            "Белка не хватает", "В $lowProtein из ${l.size} дней белка меньше 80% нормы (${p.proteinG} г). Добавьте источник белка в завтрак — творог, яйца или йогурт.",
        )
        val overDays = days.count { status(it) == DayStatus.OVER }
        if (overDays >= 2) out += Insight("Перебор по калориям", "$overDays ${Fmt.plural(overDays, "день", "дня", "дней")} сверх нормы больше чем на 10%. Посмотрите на ужины и перекусы этих дней.")
        val fatShare = l.sumOf { it.fat * 9 } / l.sumOf { it.kcal }.coerceAtLeast(1.0)
        if (fatShare > 0.38) out += Insight("Много жиров", "Жиры дают ${Fmt.percent(fatShare)} энергии — выше рекомендуемых 20–35%. Проверьте масла, соусы и сыр.")
        val weekdays = l.filter { LocalDate.ofEpochDay(it.date).dayOfWeek.value <= 5 }
        val weekend = l.filter { LocalDate.ofEpochDay(it.date).dayOfWeek.value > 5 }
        if (weekdays.isNotEmpty() && weekend.isNotEmpty()) {
            val diff = weekend.sumOf { it.kcal } / weekend.size - weekdays.sumOf { it.kcal } / weekdays.size
            if (diff > 250) out += Insight("Выходные дороже", "По выходным вы съедаете в среднем на ${Fmt.kcal(diff)} ккал больше, чем в будни.")
        }
        val wd = weightDelta
        if (wd != null && p.goal == com.calora.app.data.db.Goal.LOSE && wd > 0.3 && avgKcal < p.kcalTarget)
            out += Insight("Вес стоит на месте", "Калорийность в норме, но вес вырос на ${Fmt.weight(wd)} кг. Колебания воды нормальны; оценивайте тренд за 2–3 недели и проверяйте, всё ли записывается.")
        if (withinCount >= days.size * 0.7) out += Insight("Отличный ритм", "$withinCount из ${days.size} дней — в пределах цели. Так держать.")
        if (out.isEmpty()) out += Insight("Ровно", "Отклонений, на которые стоит обратить внимание, нет. Средняя калорийность ${Fmt.kcal(avgKcal)} при цели ${Fmt.kcal(p.kcalTarget)}.")
        return out
    }

    val macroSeries: Boolean get() = abs(avgProtein) > 0
}

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    val period = MutableStateFlow(Period.WEEK)

    val state: StateFlow<InsightsState> = period.flatMapLatest { p ->
        val to = LocalDate.now()
        val from = to.minusDays(p.days - 1L)
        combine(
            c.diary.observeTotals(userId, from, to),
            c.diary.observeDayLogs(userId, from, to),
            c.profiles.observe(userId),
            c.weights.observe(userId),
            c.settings.settings(userId),
        ) { totals, logs, profile, weights, settings ->
            InsightsState(
                loading = false, period = p, from = from, to = to,
                days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList(),
                totals = totals.associateBy { it.date }, activity = logs.associate { it.date to it.activityKcal },
                profile = profile, weights = weights, premium = settings.premium,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsState())

    fun round(v: Double) = v.roundToInt()
}
