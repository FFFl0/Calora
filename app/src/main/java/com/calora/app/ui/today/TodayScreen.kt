package com.calora.app.ui.today

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.domain.Fmt
import com.calora.app.domain.index
import com.calora.app.domain.mealFor
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.CaloraSheet
import com.calora.app.ui.components.CalorieScale
import com.calora.app.ui.components.Avatar
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.MacroBar
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.SkeletonRows
import com.calora.app.ui.components.Tag
import com.calora.app.ui.components.VRule
import com.calora.app.ui.components.Wordmark
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.nav.Tab
import com.calora.app.ui.switchTab
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val HHMM = DateTimeFormatter.ofPattern("HH:mm")
fun timeOf(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().format(HHMM)

@Composable
fun TodayScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "today-$uid") { DayViewModel(it, uid) }
    val s by vm.state.collectAsStateWithLifecycle()
    val tips by vm.tips.collectAsStateWithLifecycle()
    val c = Calora.colors
    var activitySheet by remember { mutableStateOf(false) }
    var setSheet by remember { mutableStateOf<MealGroup?>(null) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(c.paper)) {
        Measure {
            LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
                item { Masthead(s, onAvatar = { nav.switchTab(Tab.PROFILE) }) }
                item { DaySwitcher(s.date, onShift = vm::shift, onToday = { vm.goTo(LocalDate.now()) }) }
                item { Hero(s, onActivity = { activitySheet = true }) }
                if (s.steps > 0) item {
                    Text(
                        "${Fmt.grams(s.steps.toDouble())} ${Fmt.plural(s.steps, "шаг", "шага", "шагов")} · Health Connect",
                        style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(horizontal = Space.gutter).padding(top = 6.dp),
                    )
                }
                item {
                    Column(Modifier.padding(horizontal = Space.gutter)) {
                        Gap(Space.section)
                        SectionHead("Белки · жиры · углеводы", index = "02")
                        Gap(Space.l)
                        val p = s.profile
                        MacroBar("Белки", s.eaten.protein, p?.proteinG ?: 0)
                        Gap(Space.l)
                        MacroBar("Жиры", s.eaten.fat, p?.fatG ?: 0)
                        Gap(Space.l)
                        MacroBar("Углеводы", s.eaten.carbs, p?.carbsG ?: 0)
                        if (tips.isNotEmpty()) {
                            Gap(Space.l)
                            ProteinTips(s, tips) { t -> nav.navigate(Routes.food(t.foodId, s.date, mealFor(), t.grams)) }
                        }
                        Gap(Space.section)
                        SectionHead(
                            "Приёмы пищи", index = "03",
                            action = if (s.isEmpty && !s.loading) "Как вчера" else null,
                            onAction = {
                                vm.copyFromPrevious { n ->
                                    scope.launch { snackbar.showSnackbar(if (n == 0) "Вчера записей не было" else "Скопировано $n ${Fmt.plural(n, "запись", "записи", "записей")}") }
                                }
                            },
                        )
                    }
                }
                if (s.loading) item { Box(Modifier.padding(horizontal = Space.gutter)) { SkeletonRows(4) } }
                else items(s.meals, key = { it.meal.name }) { g ->
                    MealBlock(
                        g,
                        onAdd = { nav.navigate(Routes.add(s.date, g.meal)) },
                        onEntry = { nav.navigate(Routes.entry(it.id)) },
                        onSaveSet = { setSheet = g },
                    )
                }
                item { WaterBlock(s.waterMl, s.waterGoalMl, onAdd = vm::addWater) }
                item { WeightLine(s, onClick = { nav.navigate(Routes.WEIGHT) }) }
                item { Gap(112.dp) }
            }
        }
        // The add action: a wide tomato bar docked bottom-right, not a floating circle.
        CaloraButton(
            "Добавить еду", { nav.navigate(Routes.add(s.date, mealFor())) },
            Modifier.align(Alignment.BottomEnd).padding(Space.gutter),
            tone = ButtonTone.Tomato, icon = CaloraIcons.Plus, height = 52.dp,
        )
    }

    setSheet?.let { g ->
        var name by remember(g.meal) { mutableStateOf("Мой ${g.meal.title.lowercase()}") }
        com.calora.app.ui.components.CaloraSheet(onDismiss = { setSheet = null }) {
            Kicker("Новый набор")
            Spacer(Modifier.height(Space.m))
            Text("${g.entries.size} ${Fmt.plural(g.entries.size, "позиция", "позиции", "позиций")} · ${Fmt.kcal(g.total.kcal)} ккал. Потом его можно добавить в любой приём пищи одним нажатием на экране «Добавить» → «Наборы».", style = Calora.type.small, color = c.inkSoft)
            Spacer(Modifier.height(Space.l))
            LineField(name, { name = it.take(60) }, "Название", placeholder = "Мой обычный завтрак")
            Spacer(Modifier.height(Space.l))
            CaloraButton("Сохранить набор", {
                vm.saveSet(name, g.entries) { err -> scope.launch { snackbar.showSnackbar(err ?: "Набор «$name» сохранён") } }
                setSheet = null
            }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
    if (activitySheet) ActivitySheet(s.activityKcal, onDismiss = { activitySheet = false }) { v ->
        vm.setActivity(v) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
        activitySheet = false
    }
}

@Composable
private fun Gap(h: androidx.compose.ui.unit.Dp) = Spacer(Modifier.height(h))

@Composable
private fun Masthead(s: DayState, onAvatar: () -> Unit) {
    Column(Modifier.padding(horizontal = Space.gutter)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Wordmark()
            Spacer(Modifier.weight(1f))
            Avatar(s.user?.displayName ?: "", onClick = onAvatar)
        }
        InkRule()
    }
}

@Composable
private fun DaySwitcher(date: LocalDate, onShift: (Long) -> Unit, onToday: () -> Unit) {
    val c = Calora.colors
    val today = LocalDate.now()
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        CaloraIconButton(CaloraIcons.ChevronLeft, "Предыдущий день", { onShift(-1) })
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Fmt.relativeDay(date, today), style = Calora.type.subtitle, color = c.ink)
            Text(Fmt.dayMonth(date).uppercase() + " · " + Fmt.weekdayShort(date).uppercase(), style = Calora.type.label, color = c.inkMute)
        }
        CaloraIconButton(CaloraIcons.ChevronRight, "Следующий день", { onShift(1) }, enabled = date.isBefore(today))
    }
    if (date != today) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Tag("К сегодняшнему дню", onClick = onToday) }
    Hairline(Modifier.padding(top = 6.dp))
}

@Composable
private fun Hero(s: DayState, onActivity: () -> Unit) {
    val c = Calora.colors
    val over = s.remaining < 0
    Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.xl)) {
        Kicker(if (over) "Сверх дневной нормы" else "Осталось на день", index = "01", color = if (over) c.tomato else c.inkMute)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedContent(Fmt.kcal(abs(s.remaining)), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "hero") { v ->
                Text(v, style = Calora.type.hero, color = if (over) c.tomato else c.ink, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Text("KCAL", style = Calora.type.labelStrong, color = c.inkMute, modifier = Modifier.padding(bottom = 16.dp))
        }
        Spacer(Modifier.height(Space.l))
        CalorieScale(eaten = s.eaten.kcal, budget = s.budget)
        Spacer(Modifier.height(Space.l))
        Hairline()
        // The formula, set as a three-column equation.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 12.dp)) {
            FormulaCell("Цель", Fmt.kcal(s.goal), Modifier.weight(1f))
            VRule()
            FormulaCell("− Съедено", Fmt.kcal(s.eaten.kcal), Modifier.weight(1f).padding(start = 12.dp))
            VRule()
            FormulaCell("+ Активность", Fmt.kcal(s.activityKcal), Modifier.weight(1f).padding(start = 12.dp).clickable(onClick = onActivity), editable = true)
        }
        Hairline()
    }
}

@Composable
private fun FormulaCell(label: String, value: String, modifier: Modifier = Modifier, editable: Boolean = false) {
    val c = Calora.colors
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label.uppercase(), style = Calora.type.label, color = c.inkMute, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (editable) { Spacer(Modifier.width(4.dp)); androidx.compose.material3.Icon(CaloraIcons.Pencil, "Изменить активность", tint = c.inkMute, modifier = Modifier.size(11.dp)) }
        }
        Spacer(Modifier.height(2.dp))
        Text(value, style = Calora.type.figureSmall, color = c.ink)
    }
}

@Composable
fun MealBlock(g: MealGroup, onAdd: () -> Unit, onEntry: (DiaryEntryEntity) -> Unit, onSaveSet: (() -> Unit)? = null) {
    val c = Calora.colors
    Column(Modifier.padding(horizontal = Space.gutter)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(g.meal.index, style = Calora.type.labelStrong, color = c.tomato, modifier = Modifier.width(30.dp))
            Column(Modifier.weight(1f)) {
                Text(g.meal.title, style = Calora.type.title, color = c.ink)
                Text(
                    (g.firstAt?.let { timeOf(it) + " · " } ?: "") +
                        if (g.entries.isEmpty()) "НЕТ ЗАПИСЕЙ" else "${g.entries.size} ${Fmt.plural(g.entries.size, "ПОЗИЦИЯ", "ПОЗИЦИИ", "ПОЗИЦИЙ")}",
                    style = Calora.type.label, color = c.inkMute,
                )
            }
            if (g.entries.isNotEmpty()) {
                Text(Fmt.kcal(g.total.kcal), style = Calora.type.figureSmall, color = c.ink)
                Text(" ккал", style = Calora.type.small, color = c.inkMute)
                Spacer(Modifier.width(6.dp))
            }
            CaloraIconButton(CaloraIcons.Plus, "Добавить в «${g.meal.title}»", onAdd, background = c.sand, size = 36.dp, iconSize = 18.dp)
        }
        if (g.photos.isNotEmpty()) {
            LazyRow(Modifier.padding(start = 30.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(g.photos) { uri ->
                    AsyncImage(uri, "Фото блюда", contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(Corners.control).background(c.sand))
                }
            }
        }
        g.entries.forEach { e ->
            Row(
                Modifier.fillMaxWidth().clickable { onEntry(e) }.padding(start = 30.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(e.name, style = Calora.type.body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        buildString {
                            append(Fmt.grams(e.grams)); append(" г")
                            if (e.brand.isNotBlank()) { append(" · "); append(e.brand) }
                            if (e.estimated) append(" · оценка по фото")
                        },
                        style = Calora.type.small, color = c.inkMute, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(Fmt.kcal(e.kcal), style = Calora.type.bodyStrong, color = c.ink)
            }
        }
        if (onSaveSet != null && g.entries.size >= 2) {
            com.calora.app.ui.components.TextAction("Сохранить как набор", onClick = onSaveSet, modifier = Modifier.padding(start = 30.dp))
        }
        Spacer(Modifier.height(10.dp))
        Hairline()
    }
}

@Composable
private fun WeightLine(s: DayState, onClick: () -> Unit) {
    val c = Calora.colors
    Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.section)) {
        SectionHead("Вес", index = "04")
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp), verticalAlignment = Alignment.Bottom) {
            val w = s.latestWeight
            if (w == null) {
                Text("Запишите первый вес", style = Calora.type.subtitle, color = c.ink, modifier = Modifier.weight(1f))
            } else {
                val u = s.units
                Text(Fmt.weight(com.calora.app.ui.profile.Units.fromKg(w.weightKg, u)), style = Calora.type.figure, color = c.ink)
                Text(if (u == com.calora.app.data.db.UnitSystem.METRIC) " кг" else " lb", style = Calora.type.body, color = c.inkMute, modifier = Modifier.padding(bottom = 6.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f).padding(bottom = 6.dp)) {
                    val d = s.weeklyDelta
                    Text(if (d == null) "ЗА НЕДЕЛЮ —" else "ЗА НЕДЕЛЮ ${Fmt.signed(com.calora.app.ui.profile.Units.fromKg(d, u))}", style = Calora.type.label, color = c.inkSoft)
                    Text("ЦЕЛЬ ${s.profile?.targetWeightKg?.let { com.calora.app.ui.profile.Units.weight(it, u).uppercase() } ?: "—"}", style = Calora.type.label, color = c.inkMute)
                }
            }
            androidx.compose.material3.Icon(CaloraIcons.ArrowRight, null, tint = c.ink, modifier = Modifier.size(20.dp).padding(bottom = 2.dp))
        }
        Hairline()
    }
}

@Composable
private fun ActivitySheet(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var v by remember { mutableStateOf(if (current == 0) "" else current.toString()) }
    var err by remember { mutableStateOf<String?>(null) }
    CaloraSheet(onDismiss) {
        Kicker("Активность за день")
        Spacer(Modifier.height(8.dp))
        Text("Сожжённые калории", style = Calora.type.title, color = Calora.colors.ink)
        Spacer(Modifier.height(4.dp))
        Text("Тренировка, прогулка, данные часов. Эта энергия добавится к дневному бюджету.", style = Calora.type.small, color = Calora.colors.inkSoft)
        Spacer(Modifier.height(Space.xl))
        LineField(v, { v = it.filter(Char::isDigit).take(4); err = null }, "Килокалории", suffix = "ККАЛ", keyboardType = KeyboardType.Number, imeAction = ImeAction.Done, error = err)
        Spacer(Modifier.height(Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(150, 300, 500).forEach { p -> Tag("+$p", onClick = { v = ((v.toIntOrNull() ?: 0) + p).toString() }) }
        }
        Spacer(Modifier.height(Space.xl))
        CaloraButton("Сохранить", {
            val n = if (v.isBlank()) 0 else v.toIntOrNull()
            if (n == null || n !in 0..6000) err = "От 0 до 6000 ккал" else onSave(n)
        }, Modifier.fillMaxWidth())
    }
}

/** Water for the day: glasses of 250 ml against a goal from body weight. */
@Composable
private fun WaterBlock(ml: Int, goalMl: Int, onAdd: (Int) -> Unit) {
    val c = Calora.colors
    val glasses = (goalMl / 250).coerceAtLeast(1)
    val filled = ml / 250
    Column(Modifier.padding(horizontal = Space.gutter)) {
        Gap(Space.section)
        SectionHead("Вода", index = "04")
        Gap(Space.m)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Fmt.decimal(ml / 1000.0), style = Calora.type.figure, color = c.ink)
            Text(" из ${Fmt.decimal(goalMl / 1000.0)} л", style = Calora.type.body, color = c.inkMute, modifier = Modifier.padding(bottom = 6.dp))
            Spacer(Modifier.weight(1f))
            if (ml >= goalMl) Text("НОРМА ВЫПОЛНЕНА", style = Calora.type.labelStrong, color = c.olive, modifier = Modifier.padding(bottom = 8.dp))
        }
        Gap(Space.m)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(glasses) { i ->
                Box(
                    Modifier.weight(1f).height(28.dp).clip(Corners.control)
                        .background(if (i < filled) c.olive else c.sand)
                        .clickable { onAdd(((i + 1) - filled) * 250) }
                        .semantics { contentDescription = "Стакан ${i + 1}" },
                )
            }
        }
        if (filled > glasses) Text("+${filled - glasses} ${Fmt.plural(filled - glasses, "стакан", "стакана", "стаканов")} сверх нормы", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 4.dp))
        Gap(Space.m)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tag("+ стакан 250 мл", onClick = { onAdd(250) })
            Tag("+ 500 мл", onClick = { onAdd(500) })
            if (ml > 0) Tag("− 250 мл", onClick = { onAdd(-250) })
        }
    }
}

@Composable
private fun ProteinTips(s: DayState, tips: List<FoodTip>, onTip: (FoodTip) -> Unit) {
    val c = Calora.colors
    val gap = (s.profile?.proteinG ?: 0) - s.eaten.protein
    Column(Modifier.fillMaxWidth().background(c.sand, Corners.control).padding(14.dp)) {
        Text("ДО НОРМЫ БЕЛКА ${Fmt.grams(gap)} Г", style = Calora.type.labelStrong, color = c.ink)
        Text("Осталось ${Fmt.kcal(s.remaining)} ккал. Например:", style = Calora.type.small, color = c.inkSoft, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
        tips.forEach { t ->
            Row(Modifier.fillMaxWidth().clickable { onTip(t) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${t.name} · ${Fmt.grams(t.grams)} г", style = Calora.type.body, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("+${Fmt.grams(t.protein)} г белка · ${Fmt.kcal(t.kcal)} ккал", style = Calora.type.small, color = c.inkMute)
            }
        }
    }
}
