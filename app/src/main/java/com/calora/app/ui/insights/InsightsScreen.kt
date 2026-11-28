package com.calora.app.ui.insights

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.calora.app.CaloraApp
import com.calora.app.domain.Fmt
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.AdherenceGrid
import com.calora.app.ui.components.BarDatum
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.DayStatus
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.EnergySplit
import com.calora.app.ui.components.GoalBars
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LinePoint
import com.calora.app.ui.components.LoadingBlock
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.TrendLine
import com.calora.app.ui.components.VRule
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun InsightsScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "insights-$uid") { InsightsViewModel(it, uid) }
    val s by vm.state.collectAsStateWithLifecycle()
    val c = Calora.colors
    val context = LocalContext.current
    val container = (context.applicationContext as CaloraApp).container
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) scope.launch {
            exporting = true
            val name = container.db.users().byId(uid)?.displayName ?: ""
            runCatching { container.export.exportPdf(uid, s.from, s.to, uri, name) }
                .onSuccess { snackbar.showSnackbar("Отчёт сохранён") }
                .onFailure { snackbar.showSnackbar("Не удалось сохранить отчёт") }
            exporting = false
        }
    }

    Measure {
        Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Kicker("Insights · аналитика", color = c.ink)
                Spacer(Modifier.weight(1f))
                Text("${Fmt.dayMonthShort(s.from)} — ${Fmt.dayMonthShort(s.to)}".uppercase(), style = Calora.type.label, color = c.inkMute)
            }
            InkRule()
            RuledTabs(
                Period.entries, s.period,
                onSelect = { p -> if (p != Period.WEEK && !s.premium) nav.navigate(Routes.PREMIUM) else vm.period.value = p },
                label = { it.label }, locked = { it != Period.WEEK && !s.premium },
            )
            if (s.loading) { LoadingBlock("Считаем статистику"); return@Column }
            if (s.logged.isEmpty()) {
                EmptyState(
                    "Здесь появится ваша статистика",
                    "Запишите еду хотя бы за один день — и мы покажем калории, БЖУ и соблюдение цели за период.",
                    icon = CaloraIcons.Insights, action = "Добавить еду", onAction = { nav.navigate(Routes.add(LocalDate.now(), null)) },
                )
                return@Column
            }

            // 01 — the lead figure
            Spacer(Modifier.height(Space.xl))
            Kicker("Средняя калорийность", index = "01")
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Fmt.kcal(s.avgKcal), style = Calora.type.hero, color = c.ink)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.padding(bottom = 12.dp)) {
                    Text("KCAL / ДЕНЬ", style = Calora.type.labelStrong, color = c.inkMute)
                    val d = s.avgKcal - s.goal
                    Text("${Fmt.signed(d, 0)} К ЦЕЛИ", style = Calora.type.label, color = if (d > s.goal * 0.1) c.tomato else c.olive)
                }
            }
            Text("По ${s.logged.size} ${Fmt.plural(s.logged.size, "дню", "дням", "дням")} с записями из ${s.days.size}. Дни без записей не тянут среднее вниз.", style = Calora.type.small, color = c.inkSoft)
            Spacer(Modifier.height(Space.xl))

            // 02 — bars
            SectionHead(if (s.period == Period.QUARTER) "Калории по неделям" else "Калории по дням", index = "02")
            Spacer(Modifier.height(Space.m))
            val bars = if (s.period == Period.QUARTER) {
                s.days.chunked(7).map { week ->
                    val logged = week.mapNotNull { s.totals[it.toEpochDay()] }
                    BarDatum(Fmt.dayMonthShort(week.first()).take(6), if (logged.isEmpty()) 0.0 else logged.sumOf { it.kcal } / logged.size, "Неделя с ${Fmt.dayMonth(week.first())}")
                }
            } else s.days.map { d ->
                BarDatum(if (s.period == Period.WEEK) Fmt.weekdayShort(d).uppercase() else "${d.dayOfMonth}", s.totals[d.toEpochDay()]?.kcal ?: 0.0, "${Fmt.weekdayShort(d)}, ${Fmt.dayMonth(d)}")
            }
            GoalBars(bars, s.goal.toDouble(), showEveryLabel = if (s.period == Period.MONTH) 5 else if (s.period == Period.QUARTER) 3 else 1)
            Text("Нажмите на столбец, чтобы увидеть значение", style = Calora.type.small, color = c.inkMute)
            Spacer(Modifier.height(Space.section))

            // 03 — adherence
            SectionHead("Соблюдение цели", index = "03")
            Row(Modifier.fillMaxWidth().padding(vertical = Space.l), verticalAlignment = Alignment.Bottom) {
                Text("${s.withinCount}", style = Calora.type.figure, color = c.ink)
                Text(" / ${s.days.size}", style = Calora.type.figure, color = c.inkMute)
                Spacer(Modifier.width(12.dp))
                Text("ДНЕЙ В ПРЕДЕЛАХ ±10%", style = Calora.type.label, color = c.inkSoft, modifier = Modifier.padding(bottom = 8.dp))
            }
            AdherenceGrid(
                s.days.map { "${it.dayOfMonth}" to s.status(it) },
                columns = if (s.period == Period.QUARTER) 15 else 7,
            )
            Spacer(Modifier.height(Space.section))

            // 04 — macros: averages + small multiples (one hue per chart, labelled)
            SectionHead("Белки, жиры, углеводы", index = "04")
            Spacer(Modifier.height(Space.l))
            EnergySplit(s.avgProtein, s.avgFat, s.avgCarbs)
            Spacer(Modifier.height(Space.l))
            val p = s.profile
            listOf(
                Triple("Белки", p?.proteinG ?: 0, { t: com.calora.app.data.db.DayTotals -> t.protein }),
                Triple("Жиры", p?.fatG ?: 0, { t: com.calora.app.data.db.DayTotals -> t.fat }),
                Triple("Углеводы", p?.carbsG ?: 0, { t: com.calora.app.data.db.DayTotals -> t.carbs }),
            ).forEach { (name, target, pick) ->
                val pts = s.logged.map { t ->
                    LinePoint(ChronoUnit.DAYS.between(s.from, LocalDate.ofEpochDay(t.date)).toFloat() / (s.days.size - 1).coerceAtLeast(1), pick(t), Fmt.dayMonth(LocalDate.ofEpochDay(t.date)))
                }
                Hairline()
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                    Text(name, style = Calora.type.subtitle, color = c.ink, modifier = Modifier.weight(1f))
                    Text("СРЕДНЕЕ ${Fmt.grams(s.logged.sumOf(pick) / s.logged.size)} / $target Г", style = Calora.type.label, color = c.inkSoft)
                }
                TrendLine(pts, target = target.toDouble(), targetLabel = "НОРМА", unit = "г", height = 110.dp, format = { Fmt.grams(it) })
            }
            Spacer(Modifier.height(Space.section))

            // 05 — weight
            SectionHead("Вес за период", index = "05", action = "Подробнее", onAction = { nav.navigate(Routes.WEIGHT) })
            val pw = s.periodWeights
            if (pw.size < 2) {
                Text("Нужно минимум два взвешивания в периоде.", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(vertical = Space.l))
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = Space.l)) {
                    Column(Modifier.weight(1f)) { Kicker("Изменение"); Text("${Fmt.signed(s.weightDelta ?: 0.0)} кг", style = Calora.type.figureSmall.copy(fontSize = Calora.type.figureSmall.fontSize * 1.4f), color = c.ink) }
                    VRule()
                    Column(Modifier.weight(1f).padding(start = 12.dp)) { Kicker("Сейчас"); Text("${Fmt.weight(pw.last().weightKg)} кг", style = Calora.type.figureSmall.copy(fontSize = Calora.type.figureSmall.fontSize * 1.4f), color = c.ink) }
                }
                TrendLine(
                    pw.map { LinePoint(ChronoUnit.DAYS.between(s.from, LocalDate.ofEpochDay(it.date)).toFloat() / (s.days.size - 1).coerceAtLeast(1), it.weightKg, Fmt.dayMonth(LocalDate.ofEpochDay(it.date))) },
                    target = s.profile?.targetWeightKg, height = 160.dp,
                )
            }
            Spacer(Modifier.height(Space.section))

            // 06 — observations (Premium)
            SectionHead("Персональные наблюдения", index = "06")
            if (s.premium) {
                s.insights.forEachIndexed { i, ins ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                        Text("%02d".format(i + 1), style = Calora.type.labelStrong, color = c.tomato, modifier = Modifier.width(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ins.title, style = Calora.type.subtitle, color = c.ink)
                            Text(ins.text, style = Calora.type.body, color = c.inkSoft)
                        }
                    }
                    Hairline()
                }
                Spacer(Modifier.height(Space.l))
                CaloraButton("Экспорт отчёта в PDF", { pdf.launch("calora-report-${s.from}-${s.to}.pdf") }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, icon = CaloraIcons.Export, loading = exporting)
            } else {
                Text(
                    "Premium анализирует ваши записи и подсказывает, что поменять: нехватку белка, «дорогие» выходные, долю жиров. Плюс отчёт в PDF.",
                    style = Calora.type.body, color = c.inkSoft, modifier = Modifier.padding(vertical = Space.l),
                )
                CaloraButton("Открыть Premium", { nav.navigate(Routes.PREMIUM) }, Modifier.fillMaxWidth(), icon = CaloraIcons.Premium)
            }
            Spacer(Modifier.height(Space.section))

            // 07 — history
            SectionHead("История", index = "07")
            s.days.reversed().filter { s.totals.containsKey(it.toEpochDay()) }.take(30).forEach { d ->
                val t = s.totals[d.toEpochDay()]!!
                val st = s.status(d)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${Fmt.weekdayShort(d)}, ${Fmt.dayMonth(d)}", style = Calora.type.body, color = c.ink, modifier = Modifier.weight(1f))
                    Text("Б ${Fmt.grams(t.protein)} · Ж ${Fmt.grams(t.fat)} · У ${Fmt.grams(t.carbs)}", style = Calora.type.small, color = c.inkMute)
                    Spacer(Modifier.width(12.dp))
                    Text(Fmt.kcal(t.kcal), style = Calora.type.bodyStrong, color = if (st == DayStatus.OVER) c.tomato else c.ink, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                Hairline()
            }
            Spacer(Modifier.height(Space.section))
        }
    }
}
