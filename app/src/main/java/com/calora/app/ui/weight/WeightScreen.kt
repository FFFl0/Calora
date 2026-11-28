package com.calora.app.ui.weight

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.calora.app.AppContainer
import com.calora.app.data.db.Goal
import com.calora.app.data.db.UnitSystem
import com.calora.app.ui.profile.Units
import com.calora.app.data.db.ProfileEntity
import com.calora.app.data.db.WeightEntity
import com.calora.app.domain.Achievement
import com.calora.app.domain.Achievements
import com.calora.app.domain.Fmt
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.CaloraSheet
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.LinePoint
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.Tag
import com.calora.app.ui.components.TinyRing
import com.calora.app.ui.components.TrendLine
import com.calora.app.ui.components.VRule
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class WeightState(
    val loading: Boolean = true,
    val weights: List<WeightEntity> = emptyList(),
    val profile: ProfileEntity? = null,
    val achievements: List<Achievement> = emptyList(),
    val units: UnitSystem = UnitSystem.METRIC,
) {
    fun w(kg: Double) = Units.weight(kg, units)
    fun delta(kg: Double, digits: Int = 1) = Fmt.signed(Units.fromKg(kg, units), digits) + if (units == UnitSystem.METRIC) " кг" else " lb"
    val current get() = weights.lastOrNull()
    val start get() = profile?.startWeightKg ?: weights.firstOrNull()?.weightKg

    /** Least-squares slope over the last 28 days, in kg per week. Robust to daily water noise. */
    val weeklyTrend: Double? get() {
        val last = current ?: return null
        val pts = weights.filter { it.date >= last.date - 27 }
        if (pts.size < 3 || pts.last().date - pts.first().date < 6) return null
        val xs = pts.map { it.date.toDouble() }; val ys = pts.map { it.weightKg }
        val mx = xs.average(); val my = ys.average()
        val num = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) }
        val den = xs.indices.sumOf { (xs[it] - mx) * (xs[it] - mx) }
        return if (den == 0.0) null else num / den * 7
    }
}

class WeightViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    val state = combine(c.weights.observe(userId), c.profiles.observe(userId), c.settings.settings(userId)) { w, p, s ->
        val dates = c.diary.loggedDates(userId)
        WeightState(false, w, p, if (p == null) emptyList() else Achievements.compute(w, dates, p.goal, p.targetWeightKg), s.units)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WeightState())

    fun log(date: LocalDate, kg: Double, note: String, onError: (String) -> Unit, onOk: () -> Unit) = viewModelScope.launch {
        try {
            c.weights.log(userId, date, kg, note)
            val latest = c.weights.all(userId).lastOrNull()
            if (latest != null) c.profiles.onWeightLogged(userId, latest.weightKg)
            onOk()
        } catch (e: Exception) { onError(e.message ?: "Ошибка") }
    }
    fun delete(w: WeightEntity) = viewModelScope.launch { c.weights.delete(w) }
    fun restore(w: WeightEntity) = viewModelScope.launch { c.weights.restore(w) }
}

private enum class Range(val label: String, val days: Long?) { M1("Месяц", 30), M3("3 месяца", 90), ALL("Всё время", null) }

@Composable
fun WeightScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "weight-$uid") { WeightViewModel(it, uid) }
    val s by vm.state.collectAsStateWithLifecycle()
    val c = Calora.colors
    var sheet by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(Range.M3) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    Page(
        kicker = "Вес и прогресс", title = null, onBack = { nav.popBackStack() },
        bottom = { CaloraButton("Записать вес", { sheet = true }, Modifier.fillMaxWidth(), icon = CaloraIcons.Plus) },
    ) {
        val cur = s.current
        if (!s.loading && cur == null) {
            EmptyState("Пока нет взвешиваний", "Записывайте вес утром, натощак, раз в несколько дней — так тренд будет честным.", icon = CaloraIcons.Weight)
            return@Page
        }
        val p = s.profile
        Kicker("Текущий вес", index = "01")
        Row(verticalAlignment = Alignment.Bottom) {
            Text(cur?.let { Fmt.weight(Units.fromKg(it.weightKg, s.units)) } ?: "—", style = Calora.type.hero, color = c.ink)
            Spacer(Modifier.width(8.dp))
            Text(Units.weightSuffix(s.units), style = Calora.type.labelStrong, color = c.inkMute, modifier = Modifier.padding(bottom = 16.dp))
        }
        cur?.let { Text("${Fmt.relativeDay(LocalDate.ofEpochDay(it.date))}, ${Fmt.dayMonth(LocalDate.ofEpochDay(it.date))}".uppercase(), style = Calora.type.label, color = c.inkMute) }
        Spacer(Modifier.height(Space.xl))
        if (p != null && cur != null && s.start != null) GoalTrack(s.start!!, cur.weightKg, p.targetWeightKg, p.goal, s.units)
        Spacer(Modifier.height(Space.l))
        Hairline()
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 12.dp)) {
            Stat("От старта", s.start?.let { st -> cur?.let { s.delta(it.weightKg - st) } } ?: "—", Modifier.weight(1f))
            VRule()
            Stat("Тренд / неделя", s.weeklyTrend?.let { s.delta(it) } ?: "мало данных", Modifier.weight(1f).padding(start = 12.dp))
            VRule()
            Stat("До цели", if (p != null && cur != null) s.w(kotlin.math.abs(p.targetWeightKg - cur.weightKg)) else "—", Modifier.weight(1f).padding(start = 12.dp))
        }
        Hairline()
        val trend = s.weeklyTrend
        if (p != null && cur != null && trend != null && p.goal != Goal.MAINTAIN) {
            val remaining = p.targetWeightKg - cur.weightKg
            val sameDir = remaining * trend > 0 && kotlin.math.abs(trend) > 0.05
            Spacer(Modifier.height(8.dp))
            Text(
                if (sameDir) "При текущем темпе цель — примерно через ${(kotlin.math.abs(remaining / trend)).toInt().coerceAtLeast(1)} нед." else "Тренд пока не движется к цели. Смотрите на 2–3 недели, а не на отдельные дни.",
                style = Calora.type.small, color = c.inkSoft,
            )
        }

        Spacer(Modifier.height(Space.section))
        SectionHead("Динамика", index = "02")
        RuledTabs(Range.entries, range, { range = it }, { it.label })
        Spacer(Modifier.height(Space.l))
        val latest = cur?.date ?: LocalDate.now().toEpochDay()
        val shown = s.weights.filter { w -> range.days == null || w.date >= latest - range.days!! }
        if (shown.size < 2) Text("Для графика нужно хотя бы два взвешивания в выбранном периоде.", style = Calora.type.small, color = c.inkMute)
        else {
            val first = shown.first().date; val span = (shown.last().date - first).coerceAtLeast(1)
            TrendLine(
                shown.map { LinePoint((it.date - first).toFloat() / span, Units.fromKg(it.weightKg, s.units), Fmt.dayMonth(LocalDate.ofEpochDay(it.date))) },
                target = p?.targetWeightKg?.let { Units.fromKg(it, s.units) }, height = 220.dp,
                unit = if (s.units == UnitSystem.METRIC) "кг" else "lb",
                startLabel = Fmt.dayMonthShort(LocalDate.ofEpochDay(first)).uppercase(), endLabel = Fmt.dayMonthShort(LocalDate.ofEpochDay(shown.last().date)).uppercase(),
            )
        }

        Spacer(Modifier.height(Space.section))
        SectionHead("Достижения", index = "03")
        s.achievements.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TinyRing(if (a.achievedOn != null) 1f else a.progress)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.title, style = Calora.type.bodyStrong, color = if (a.achievedOn != null) c.ink else c.inkSoft)
                    Text(a.detail, style = Calora.type.small, color = c.inkMute)
                }
                Text(a.achievedOn?.let { Fmt.dayMonthShort(it).uppercase() } ?: Fmt.percent(a.progress.toDouble()), style = Calora.type.label, color = if (a.achievedOn != null) c.olive else c.inkMute)
            }
            Hairline()
        }

        Spacer(Modifier.height(Space.section))
        SectionHead("История измерений", index = "04")
        s.weights.reversed().forEachIndexed { i, w ->
            val prev = s.weights.reversed().getOrNull(i + 1)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${Fmt.weekdayShort(LocalDate.ofEpochDay(w.date))}, ${Fmt.dayMonth(LocalDate.ofEpochDay(w.date))}", style = Calora.type.body, color = c.ink)
                    if (w.note.isNotBlank()) Text(w.note, style = Calora.type.small, color = c.inkMute)
                }
                prev?.let { Text(Fmt.signed(Units.fromKg(w.weightKg - it.weightKg, s.units)), style = Calora.type.label, color = c.inkMute, modifier = Modifier.padding(end = 12.dp)) }
                Text(s.w(w.weightKg), style = Calora.type.bodyStrong, color = c.ink)
                CaloraIconButton(CaloraIcons.Trash, "Удалить измерение", {
                    vm.delete(w)
                    scope.launch { if (snackbar.showSnackbar("Измерение удалено", actionLabel = "Вернуть") == SnackbarResult.ActionPerformed) vm.restore(w) }
                }, tint = c.inkMute, size = 40.dp, iconSize = 18.dp)
            }
            Hairline()
        }
    }

    if (sheet) LogWeightSheet(s.current?.weightKg, s.units, onDismiss = { sheet = false }) { date, kg, note, onErr ->
        vm.log(date, kg, note, onErr) { sheet = false; scope.launch { snackbar.showSnackbar("Записано: ${s.w(kg)}") } }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Kicker(label)
        Spacer(Modifier.height(2.dp))
        Text(value, style = Calora.type.figureSmall, color = Calora.colors.ink)
    }
}

/** Start → target as a ruler; the current weight is a caret on it. */
@Composable
private fun GoalTrack(start: Double, current: Double, target: Double, goal: Goal, units: UnitSystem) {
    val c = Calora.colors
    val span = target - start
    val progress = if (kotlin.math.abs(span) < 0.05) 1f else ((current - start) / span).toFloat().coerceIn(0f, 1f)
    Column {
        Row {
            Text("СТАРТ ${Units.weight(start, units).uppercase()}", style = Calora.type.label, color = c.inkMute, modifier = Modifier.weight(1f))
            Text("ЦЕЛЬ ${Units.weight(target, units).uppercase()}", style = Calora.type.labelStrong, color = c.ink)
        }
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(18.dp)) {
            Box(Modifier.fillMaxWidth().height(6.dp).offset(y = 6.dp).background(c.sand))
            Box(Modifier.fillMaxWidth(progress).height(6.dp).offset(y = 6.dp).background(if (goal == Goal.MAINTAIN) c.olive else c.ink))
            Box(Modifier.offset(x = (maxWidth * progress - 1.dp).coerceAtLeast(0.dp)).width(2.dp).height(18.dp).background(c.tomato))
        }
        Spacer(Modifier.height(4.dp))
        Text("ПРОЙДЕНО ${Fmt.percent(progress.toDouble())}", style = Calora.type.label, color = c.inkSoft)
    }
}

@Composable
private fun LogWeightSheet(last: Double?, units: UnitSystem, onDismiss: () -> Unit, onSave: (LocalDate, Double, String, (String) -> Unit) -> Unit) {
    var value by remember { mutableStateOf(last?.let { Fmt.weight(Units.fromKg(it, units)) } ?: "") }
    var note by remember { mutableStateOf("") }
    var daysAgo by remember { mutableStateOf(0L) }
    var err by remember { mutableStateOf<String?>(null) }
    CaloraSheet(onDismiss) {
        Kicker("Новое измерение")
        Spacer(Modifier.height(8.dp))
        Text("Сколько показали весы?", style = Calora.type.title, color = Calora.colors.ink)
        Spacer(Modifier.height(Space.xl))
        LineField(value, { value = it.take(5); err = null }, "Вес", suffix = Units.weightSuffix(units), keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done, error = err,
            textStyle = Calora.type.figure)
        Spacer(Modifier.height(Space.l))
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            listOf(0L to "Сегодня", 1L to "Вчера", 2L to "2 дня назад").forEach { (d, l) -> Tag(l, selected = daysAgo == d, onClick = { daysAgo = d }) }
        }
        Spacer(Modifier.height(Space.l))
        LineField(note, { note = it.take(100) }, "Заметка — необязательно", placeholder = "После тренировки")
        Spacer(Modifier.height(Space.xl))
        CaloraButton("Сохранить", {
            val kg = Fmt.parse(value)?.let { Units.toKg(it, units) }
            if (kg == null || kg !in 25.0..350.0) err = if (units == UnitSystem.METRIC) "От 25 до 350 кг" else "От 55 до 770 lb"
            else onSave(LocalDate.now().minusDays(daysAgo), kg, note) { err = it }
        }, Modifier.fillMaxWidth())
    }
}
