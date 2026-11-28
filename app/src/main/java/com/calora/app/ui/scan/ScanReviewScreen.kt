package com.calora.app.ui.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.calora.app.data.ai.AnalyzerEngine
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.Meal
import com.calora.app.domain.Fmt
import com.calora.app.domain.mealFor
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.add.MacroTriplet
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.CaloraSheet
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.LineLoader
import com.calora.app.ui.components.NoteBlock
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.components.SearchStrip
import com.calora.app.ui.components.Tag
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun ScanReviewScreen(nav: NavHostController, uri: String, date: LocalDate, meal: Meal?) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "review-$uri") { ScanReviewViewModel(it, uid, uri, date, meal ?: mealFor()) }
    val c = Calora.colors
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var picker by remember { mutableStateOf<String?>(null) } // item key, or "" for a new item

    Page(
        kicker = "Food scanner · проверка", title = null, onBack = { nav.popBackStack() },
        bottom = if (!vm.analyzed && vm.items.isEmpty()) null else ({
            CaloraButton(
                "Записать в «${vm.meal.title}» · ≈${Fmt.kcal(vm.total.kcal)} ккал",
                { vm.save { n -> nav.popBackStack(); scope.launch { snackbar.showSnackbar("Добавлено позиций: $n") } } },
                Modifier.fillMaxWidth(), tone = ButtonTone.Tomato, loading = vm.saving, enabled = !vm.running,
            )
        }),
    ) {
        // Photo plate with engine stamp
        Box {
            AsyncImage(uri, "Фото блюда", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(Corners.plate).background(c.sand))
            Box(Modifier.padding(10.dp).background(c.ink, Corners.control).padding(horizontal = 8.dp, vertical = 5.dp)) {
                Text(if (vm.engine == AnalyzerEngine.CLAUDE) "РАСШИРЕННЫЙ АНАЛИЗ" else "АНАЛИЗ НА УСТРОЙСТВЕ", style = Calora.type.label, color = c.paper)
            }
        }
        Spacer(Modifier.height(Space.l))
        Kicker("Метод")
        RuledTabs(
            AnalyzerEngine.entries, vm.engine,
            onSelect = { e ->
                if (e == AnalyzerEngine.CLAUDE && !vm.premium) nav.navigate(Routes.PREMIUM)
                else if (e == AnalyzerEngine.CLAUDE && !vm.hasKey) nav.navigate(Routes.AI_KEY)
                else vm.switchEngine(e)
            },
            label = { if (it == AnalyzerEngine.CLAUDE) "Расширенный" else "Быстрый" },
            locked = { it == AnalyzerEngine.CLAUDE && !vm.premium },
        )
        Spacer(Modifier.height(Space.xl))

        if (vm.running) {
            Stages(vm.stage)
            return@Page
        }

        vm.error?.let {
            ErrorBlock(it, onRetry = { vm.analyze() })
            Spacer(Modifier.height(Space.l))
        }

        if (vm.analyzed || vm.items.isNotEmpty()) {
            Kicker("Оценка состава", index = "≈")
            Spacer(Modifier.height(6.dp))
            Text(vm.dish.ifBlank { "Блюдо" }, style = Calora.type.display, color = c.ink)
            Spacer(Modifier.height(Space.m))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("≈", style = Calora.type.figure, color = c.inkMute)
                Text(Fmt.kcal(vm.total.kcal), style = Calora.type.hero.copy(fontSize = Calora.type.hero.fontSize * 0.75f), color = c.ink)
                Spacer(Modifier.width(8.dp))
                Text("ККАЛ", style = Calora.type.labelStrong, color = c.inkMute, modifier = Modifier.padding(bottom = 10.dp))
            }
            InkRule()
            MacroTriplet(vm.total)
            Hairline()
            Spacer(Modifier.height(Space.l))
            NoteBlock("Это оценка, а не измерение: по фото сложно учесть масло, соус и точный вес. Исправьте состав и граммы — так запись будет честной.")
            vm.notes?.let { Spacer(Modifier.height(8.dp)); Text(it, style = Calora.type.small, color = c.inkSoft) }
            Spacer(Modifier.height(Space.xl))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Kicker("Компоненты · ${vm.items.size}", color = c.ink, modifier = Modifier.weight(1f))
                Text("ГРАММЫ", style = Calora.type.label, color = c.inkMute, modifier = Modifier.width(72.dp), textAlign = TextAlign.Center)
                Text("ККАЛ", style = Calora.type.label, color = c.inkMute, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
                Spacer(Modifier.width(36.dp))
            }
            Spacer(Modifier.height(6.dp))
            Hairline(color = c.ink)
            vm.items.forEach { item -> ItemRow(item, onGrams = { vm.setGrams(item.key, it) }, onReplace = { picker = item.key }, onRemove = { vm.remove(item.key) }) }
            TextAction("Добавить компонент", onClick = { picker = "" })
            Spacer(Modifier.height(Space.xl))
            Kicker("Приём пищи")
            RuledTabs(Meal.entries, vm.meal, { vm.meal = it }, { it.title })
            if (vm.engine == AnalyzerEngine.CLAUDE) {
                Spacer(Modifier.height(Space.xl))
                LineField(vm.hint, { vm.hint = it.take(140) }, "Уточнение для повторного анализа", placeholder = "Например: жарено на сливочном масле")
                TextAction("Проанализировать заново", onClick = { vm.analyze() })
            }
        }
    }

    picker?.let { key ->
        FoodPickerSheet(onDismiss = { picker = null }, search = vm::search) { f -> vm.replace(key.ifEmpty { null }, f); picker = null }
    }
}

@Composable
private fun Stages(current: Stage?) {
    val c = Calora.colors
    Column {
        Stage.entries.forEachIndexed { i, s ->
            val done = current != null && s.ordinal < current.ordinal
            val active = s == current
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("%02d".format(i + 1), style = Calora.type.labelStrong, color = if (active) c.tomato else c.inkMute, modifier = Modifier.width(32.dp))
                Text(s.title, style = Calora.type.bodyStrong, color = if (done || active) c.ink else c.inkMute, modifier = Modifier.weight(1f))
                when {
                    done -> Icon(CaloraIcons.Check, "Готово", tint = c.olive, modifier = Modifier.size(18.dp))
                    active -> LineLoader(Modifier.width(48.dp))
                }
            }
            Hairline()
        }
    }
}

@Composable
private fun ItemRow(item: ReviewItem, onGrams: (String) -> Unit, onReplace: () -> Unit, onRemove: () -> Unit) {
    val c = Calora.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClick = onReplace)) {
            Text(item.name, style = Calora.type.bodyStrong, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (item.foodId != null) "БАЗА" else "ОЦЕНКА", style = Calora.type.label, color = if (item.foodId != null) c.olive else c.tomato)
                item.confidence?.let { conf ->
                    Box(Modifier.width(36.dp).height(3.dp).background(c.sand)) { Box(Modifier.fillMaxWidth(conf.toFloat()).height(3.dp).background(c.inkSoft)) }
                    Text(Fmt.percent(conf), style = Calora.type.label, color = c.inkMute)
                }
                Text("· ЗАМЕНИТЬ", style = Calora.type.label, color = c.inkMute)
            }
        }
        val bad = (item.gramsValue ?: 0.0) !in 1.0..2000.0
        BasicTextField(
            item.grams, onGrams, singleLine = true,
            textStyle = Calora.type.figureSmall.copy(color = if (bad) c.tomato else c.ink, textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            cursorBrush = SolidColor(c.tomato),
            modifier = Modifier.width(72.dp).background(c.sand, Corners.control).padding(vertical = 8.dp),
        )
        Text(Fmt.kcal(item.total.kcal), style = Calora.type.figureSmall, color = c.ink, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
        CaloraIconButton(CaloraIcons.Close, "Убрать ${item.name}", onRemove, size = 36.dp, iconSize = 16.dp, tint = c.inkMute)
    }
    Hairline()
}

@Composable
fun FoodPickerSheet(onDismiss: () -> Unit, search: suspend (String) -> List<FoodEntity>, onPick: (FoodEntity) -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<FoodEntity>>(emptyList()) }
    LaunchedEffect(q) { delay(150); results = if (q.isBlank()) emptyList() else search(q) }
    val c = Calora.colors
    CaloraSheet(onDismiss) {
        Kicker("Выберите продукт из базы")
        Spacer(Modifier.height(Space.m))
        SearchStrip(q, { q = it }, "Например, рис отварной")
        Spacer(Modifier.height(Space.m))
        Column(Modifier.height(320.dp).let { it }) {
            androidx.compose.foundation.lazy.LazyColumn {
                items(results.size) { i ->
                    val f = results[i]
                    Row(Modifier.fillMaxWidth().clickable { onPick(f) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = Calora.type.bodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (f.brand.isNotBlank()) Text(f.brand, style = Calora.type.small, color = c.inkMute)
                        }
                        Tag("${Fmt.kcal(f.kcal100)} ккал")
                    }
                    Hairline()
                }
            }
        }
    }
}
