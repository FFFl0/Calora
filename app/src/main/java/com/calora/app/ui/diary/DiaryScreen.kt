package com.calora.app.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.calora.app.domain.Fmt
import com.calora.app.domain.RU
import com.calora.app.domain.mealFor
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.EnergySplit
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import com.calora.app.ui.today.DayViewModel
import com.calora.app.ui.today.MealBlock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

@Composable
fun DiaryScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "diary-$uid") { DayViewModel(it, uid) }
    val s by vm.state.collectAsStateWithLifecycle()
    val month by vm.monthTotals.collectAsStateWithLifecycle()
    val c = Calora.colors
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()

    Measure {
        LazyColumn(Modifier.fillMaxSize().background(c.paper).statusBarsPadding()) {
            item {
                Column(Modifier.padding(horizontal = Space.gutter)) {
                    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Kicker("Дневник", color = c.ink)
                        Spacer(Modifier.weight(1f))
                        Text("${s.date.year}", style = Calora.type.labelStrong, color = c.inkMute)
                    }
                    InkRule()
                    Row(Modifier.fillMaxWidth().padding(top = Space.l), verticalAlignment = Alignment.CenterVertically) {
                        Text(Fmt.month(s.date), style = Calora.type.display, color = c.ink, modifier = Modifier.weight(1f))
                        CaloraIconButton(CaloraIcons.ChevronLeft, "Предыдущий месяц", { vm.goTo(s.date.minusMonths(1).withDayOfMonth(1)) })
                        CaloraIconButton(
                            CaloraIcons.ChevronRight, "Следующий месяц",
                            { vm.goTo(s.date.plusMonths(1).withDayOfMonth(1).let { if (it.isAfter(today)) today else it }) },
                            enabled = s.date.withDayOfMonth(1).isBefore(today.withDayOfMonth(1)),
                        )
                    }
                    Spacer(Modifier.height(Space.m))
                    MonthGrid(
                        selected = s.date, goal = s.goal.toDouble(),
                        totals = month.associate { it.date to it.kcal },
                        onSelect = { if (!it.isAfter(today)) vm.goTo(it) },
                    )
                    Spacer(Modifier.height(Space.xl))
                    // Day summary
                    SectionHead(Fmt.weekday(s.date) + ", " + Fmt.dayMonth(s.date), index = "Д")
                    Row(Modifier.fillMaxWidth().padding(vertical = Space.l), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Kicker("Съедено")
                            Text(Fmt.kcal(s.eaten.kcal), style = Calora.type.figure, color = c.ink)
                        }
                        Column(Modifier.weight(1f)) {
                            Kicker("Цель + активность")
                            Text(Fmt.kcal(s.budget), style = Calora.type.figure, color = c.inkMute)
                        }
                    }
                    EnergySplit(s.eaten.protein, s.eaten.fat, s.eaten.carbs)
                    Spacer(Modifier.height(Space.l))
                    Hairline()
                    if (!s.loading && s.isEmpty) {
                        EmptyState(
                            if (s.date == today) "День только начинается" else "В этот день записей нет",
                            "Добавьте продукт поиском («гречка», «банан»), отсканируйте штрихкод на упаковке или сфотографируйте тарелку.",
                            action = "Добавить еду", onAction = { nav.navigate(Routes.add(s.date, mealFor())) },
                        )
                        TextAction("Скопировать предыдущий день", onClick = {
                            vm.copyFromPrevious { n -> scope.launch { snackbar.showSnackbar(if (n == 0) "В предыдущий день записей нет" else "Скопировано: $n") } }
                        })
                    }
                }
            }
            if (!s.isEmpty) items(s.meals, key = { "d-" + it.meal.name }) { g ->
                MealBlock(g, onAdd = { nav.navigate(Routes.add(s.date, g.meal)) }, onEntry = { nav.navigate(Routes.entry(it.id)) })
            }
            item { DayNote(s.note, s.date) { vm.setNote(it) } }
            item { Spacer(Modifier.height(Space.section)) }
        }
    }
}

@Composable
private fun DayNote(note: String, date: LocalDate, onSave: (String) -> Unit) {
    var text by remember(date) { mutableStateOf(note) }
    LaunchedEffect(note, date) { if (text.isEmpty()) text = note }
    // Debounced autosave — no explicit save button for a note.
    LaunchedEffect(text) { if (text != note) { delay(600); onSave(text) } }
    Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.section)) {
        SectionHead("Заметка дня", index = "✎")
        Spacer(Modifier.height(Space.m))
        LineField(text, { text = it.take(500) }, "Самочувствие, сон, тренировка", placeholder = "Например: мало спала, тянуло на сладкое", singleLine = false)
    }
}

/**
 * Month grid. Each logged day shows a short bar under the number whose length is
 * kcal/goal (capped), tomato when over goal by >10% — the month reads at a glance.
 */
@Composable
private fun MonthGrid(selected: LocalDate, goal: Double, totals: Map<Long, Double>, onSelect: (LocalDate) -> Unit) {
    val c = Calora.colors
    val first = selected.withDayOfMonth(1)
    val start = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val today = LocalDate.now()
    Column {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach {
                Text(
                    it.getDisplayName(TextStyle.SHORT, RU).uppercase(), style = Calora.type.label, color = c.inkMute,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Hairline()
        var d = start
        val last = first.plusMonths(1).minusDays(1)
        while (!d.isAfter(last)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                repeat(7) {
                    val day = d
                    val inMonth = day.month == first.month
                    val kcal = totals[day.toEpochDay()]
                    val isSel = day == selected
                    val future = day.isAfter(today)
                    Column(
                        Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp)
                            .then(if (isSel) Modifier.background(c.ink, Corners.control) else if (day == today) Modifier.border(1.dp, c.ink, Corners.control) else Modifier)
                            .clickable(enabled = inMonth && !future) { onSelect(day) }
                            .semantics { contentDescription = "${day.dayOfMonth} ${Fmt.dayMonth(day)}" + (kcal?.let { ", ${it.roundToInt()} ккал" } ?: "") },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (inMonth) {
                            Text(
                                "${day.dayOfMonth}", style = Calora.type.bodyStrong,
                                color = when { isSel -> c.paper; future -> c.inkMute.copy(alpha = 0.5f); else -> c.ink },
                            )
                            Spacer(Modifier.height(4.dp))
                            val ratio = if (kcal == null || goal <= 0) 0f else (kcal / goal).toFloat().coerceIn(0.1f, 1f)
                            val over = kcal != null && goal > 0 && kcal > goal * 1.1
                            Box(Modifier.width(18.dp).height(3.dp).background(if (isSel) c.paper.copy(alpha = 0.25f) else c.sand)) {
                                if (kcal != null) Box(Modifier.fillMaxWidth(ratio).height(3.dp).background(if (over) c.tomato else if (isSel) c.paper else c.olive))
                            }
                        }
                    }
                    d = d.plusDays(1)
                }
            }
        }
        Hairline()
    }
}
