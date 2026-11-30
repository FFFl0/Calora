package com.calora.app.ui.add

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.FoodSource
import com.calora.app.data.db.Meal
import com.calora.app.domain.Fmt
import com.calora.app.domain.mealFor
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.PageBar
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineLoader
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.components.SearchStrip
import com.calora.app.ui.components.VRule
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class Shelf(val label: String) { RECENT("Недавние"), FAVORITES("Избранное"), SETS("Наборы"), MINE("Мои") }

@Composable
fun AddFoodScreen(nav: NavHostController, date: LocalDate, initialMeal: Meal?) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "add-$uid-${date.toEpochDay()}") { AddFoodViewModel(it, uid, date, initialMeal ?: mealFor()) }
    val search by vm.search.collectAsStateWithLifecycle()
    val meal by vm.meal.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val mine by vm.mine.collectAsStateWithLifecycle()
    val sets by vm.sets.collectAsStateWithLifecycle()
    var shelf by rememberSaveable { mutableStateOf(Shelf.RECENT) }
    val c = Calora.colors
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    fun added(e: DiaryEntryEntity) = scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val r = snackbar.showSnackbar("${e.name} · ${Fmt.kcal(e.kcal)} ккал → ${e.meal.title}", actionLabel = "Отменить", duration = SnackbarDuration.Short)
        if (r == SnackbarResult.ActionPerformed) vm.undo(e)
    }

    Column(Modifier.fillMaxSize().background(c.paper).imePadding()) {
        PageBar("Добавить · ${Fmt.relativeDay(date)}", onBack = { nav.popBackStack() })
        Measure {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = Space.gutter)) {
                        RuledTabs(Meal.entries, meal, { vm.meal.value = it }, { it.title })
                        Spacer(Modifier.height(Space.l))
                        SearchStrip(search.query, vm::onQuery, "Продукт, блюдо или бренд")
                        Spacer(Modifier.height(Space.l))
                    }
                }
                if (search.query.isBlank()) {
                    item {
                        Methods(
                            onBarcode = { nav.navigate(Routes.scan(date, meal, "barcode")) },
                            onPhoto = { nav.navigate(Routes.scan(date, meal, "photo")) },
                            onManual = { nav.navigate(Routes.manual(date, meal)) },
                            onRecipe = { nav.navigate(Routes.recipe(null)) },
                        )
                    }
                    item {
                        Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.xl)) {
                            RuledTabs(Shelf.entries, shelf, { shelf = it }, { it.label })
                        }
                    }
                    when (shelf) {
                        Shelf.RECENT -> if (recent.isEmpty()) item {
                            Box(Modifier.padding(horizontal = Space.gutter)) {
                                EmptyState("Пока пусто", "Здесь появятся продукты, которые вы добавляете чаще всего. Начните с поиска: например, «овсянка», «яйцо» или «кофе».", icon = CaloraIcons.Clock)
                            }
                        } else items(recent, key = { "r-" + it.foodId }) { r ->
                            FoodRow(
                                name = r.name, sub = "${Fmt.grams(r.lastGrams)} г в прошлый раз · ${r.uses}×",
                                kcalPer100 = r.kcal100, image = null,
                                onClick = { nav.navigate(Routes.food(r.foodId, date, meal, r.lastGrams)) },
                                onQuick = { vm.quickAddRecent(r) { added(it) } },
                            )
                        }
                        Shelf.FAVORITES -> if (favorites.isEmpty()) item {
                            Box(Modifier.padding(horizontal = Space.gutter)) {
                                EmptyState("Нет избранного", "Откройте продукт, который едите постоянно, например «Творог 5%», и нажмите звёздочку в правом верхнем углу.", icon = CaloraIcons.Star)
                            }
                        } else items(favorites, key = { "f-" + it.id }) { f -> FoodEntityRow(f, nav, date, meal) { vm.quickAdd(f) { added(it) } } }
                        Shelf.SETS -> if (sets.isEmpty()) item {
                            Box(Modifier.padding(horizontal = Space.gutter)) {
                                EmptyState("Наборов пока нет", "Запишите привычный завтрак как обычно, а потом на экране «Сегодня» нажмите «Сохранить как набор» под этим приёмом пищи.", icon = CaloraIcons.Recipe)
                            }
                        } else items(sets, key = { "s-" + it.entity.id }) { set ->
                            val t = set.total
                            Column(Modifier.padding(horizontal = Space.gutter)) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(set.entity.name, style = Calora.type.bodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(set.items.joinToString(", ") { it.name }, style = Calora.type.small, color = c.inkMute, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(Fmt.kcal(t.kcal), style = Calora.type.figureSmall, color = c.ink)
                                        Text("ККАЛ", style = Calora.type.label, color = c.inkMute)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    CaloraIconButton(CaloraIcons.Plus, "Добавить набор ${set.entity.name}", {
                                        vm.applySet(set) { n -> scope.launch { snackbar.showSnackbar("«${set.entity.name}»: добавлено $n ${Fmt.plural(n, "позиция", "позиции", "позиций")} в «${meal.title}»") } }
                                    }, background = c.sand, size = 36.dp, iconSize = 18.dp)
                                    CaloraIconButton(CaloraIcons.Trash, "Удалить набор ${set.entity.name}", { vm.deleteSet(set) }, size = 36.dp, iconSize = 16.dp, tint = c.inkMute)
                                }
                                Hairline()
                            }
                        }
                        Shelf.MINE -> {
                            item {
                                Row(Modifier.padding(horizontal = Space.gutter).padding(top = 8.dp)) {
                                    com.calora.app.ui.components.TextAction("Мои продукты", onClick = { nav.navigate(Routes.MY_FOODS) })
                                    Spacer(Modifier.width(16.dp))
                                    com.calora.app.ui.components.TextAction("Рецепты", onClick = { nav.navigate(Routes.RECIPES) })
                                }
                            }
                            if (mine.isEmpty()) item {
                                Box(Modifier.padding(horizontal = Space.gutter)) {
                                    EmptyState("Своих блюд ещё нет", "Создайте продукт вручную или соберите рецепт из ингредиентов.", icon = CaloraIcons.Recipe)
                                }
                            } else items(mine, key = { "m-" + it.id }) { f -> FoodEntityRow(f, nav, date, meal) { vm.quickAdd(f) { added(it) } } }
                        }
                    }
                } else {
                    item { Box(Modifier.padding(horizontal = Space.gutter)) { Kicker("В базе Calora · ${search.local.size}", color = c.ink) } }
                    if (search.local.isEmpty()) item {
                        Text("Ничего не нашлось локально", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(horizontal = Space.gutter, vertical = 12.dp))
                    }
                    items(search.local, key = { "l-" + it.id }) { f -> FoodEntityRow(f, nav, date, meal) { vm.quickAdd(f) { added(it) } } }
                    item {
                        Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.xl)) {
                            InkRule()
                            Spacer(Modifier.height(10.dp))
                            Kicker("Open Food Facts", color = c.ink)
                            Spacer(Modifier.height(8.dp))
                            when {
                                search.query.trim().length < 3 -> Text("Введите минимум 3 символа для поиска по мировой базе", style = Calora.type.small, color = c.inkMute)
                                search.onlineLoading -> { LineLoader(Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); Text("ИЩЕМ…", style = Calora.type.label, color = c.inkMute) }
                                search.onlineError != null -> ErrorBlock(search.onlineError!!, onRetry = vm::retryOnline)
                                search.searchedOnline && search.online.isEmpty() -> Text("Нет совпадений", style = Calora.type.small, color = c.inkMute)
                            }
                        }
                    }
                    items(search.online, key = { "o-" + it.id }) { f -> FoodEntityRow(f, nav, date, meal) { vm.quickAdd(f) { added(it) } } }
                    item {
                        Column(Modifier.padding(Space.gutter)) {
                            Text("Не нашли продукт?", style = Calora.type.subtitle, color = c.ink)
                            com.calora.app.ui.components.TextAction("Добавить вручную", onClick = { nav.navigate(Routes.manual(date, meal)) })
                        }
                    }
                }
                item { Spacer(Modifier.height(Space.section)) }
            }
        }
    }
}

/** 2 × 2 ruled grid of entry methods — a contents box, not four cards. */
@Composable
private fun Methods(onBarcode: () -> Unit, onPhoto: () -> Unit, onManual: () -> Unit, onRecipe: () -> Unit) {
    Column(Modifier.padding(horizontal = Space.gutter)) {
        Hairline(color = Calora.colors.ink)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Method("Штрихкод", "Камера + Open Food Facts", CaloraIcons.Barcode, Modifier.weight(1f), onBarcode)
            VRule()
            Method("Фото блюда", "Оценка состава", CaloraIcons.Camera, Modifier.weight(1f), onPhoto)
        }
        Hairline()
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Method("Вручную", "Свой продукт по этикетке", CaloraIcons.Manual, Modifier.weight(1f), onManual)
            VRule()
            Method("Рецепт", "Блюдо из ингредиентов", CaloraIcons.Recipe, Modifier.weight(1f), onRecipe)
        }
        Hairline(color = Calora.colors.ink)
    }
}

@Composable
private fun Method(title: String, sub: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = Calora.colors
    Column(modifier.fillMaxHeight().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 16.dp)) {
        Icon(icon, null, tint = c.ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, style = Calora.type.subtitle, color = c.ink)
        Text(sub, style = Calora.type.small, color = c.inkMute, maxLines = 2)
    }
}

@Composable
private fun FoodEntityRow(f: FoodEntity, nav: NavHostController, date: LocalDate, meal: Meal, onQuick: () -> Unit) {
    val sub = listOf(
        f.brand.takeIf { it.isNotBlank() },
        when (f.source) { FoodSource.RECIPE -> "рецепт"; FoodSource.COMMUNITY -> "сообщество"; FoodSource.CUSTOM -> "мой продукт"; else -> f.category.takeIf { it.isNotBlank() } },
        "порция ${Fmt.grams(f.servingG)} г",
    ).filterNotNull().joinToString(" · ")
    FoodRow(f.name, sub, f.kcal100, f.imageUrl, onClick = { nav.navigate(Routes.food(f.id, date, meal)) }, onQuick = onQuick)
}

@Composable
fun FoodRow(name: String, sub: String, kcalPer100: Double, image: String?, onClick: () -> Unit, onQuick: (() -> Unit)?) {
    val c = Calora.colors
    Column(Modifier.padding(horizontal = Space.gutter)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (image != null) {
                AsyncImage(image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(Corners.control).background(c.sand))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = Calora.type.bodyStrong, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(sub, style = Calora.type.small, color = c.inkMute, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.kcal(kcalPer100), style = Calora.type.figureSmall, color = c.ink)
                Text("ККАЛ/100 Г", style = Calora.type.label, color = c.inkMute)
            }
            if (onQuick != null) {
                Spacer(Modifier.width(8.dp))
                CaloraIconButton(CaloraIcons.Plus, "Быстро добавить $name", onQuick, background = c.sand, size = 36.dp, iconSize = 18.dp)
            }
        }
        Hairline()
    }
}
