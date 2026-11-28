package com.calora.app.ui.add

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.calora.app.AppContainer
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.FoodSource
import com.calora.app.data.db.Meal
import com.calora.app.domain.Fmt
import com.calora.app.domain.Macros
import com.calora.app.domain.mealFor
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.GramStepper
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LoadingBlock
import com.calora.app.ui.components.NoteBlock
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.components.Tag
import com.calora.app.ui.components.VRule
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

class FoodDetailViewModel(
    private val c: AppContainer, private val userId: String,
    foodId: String?, entryId: String?, private val date: LocalDate, meal: Meal?, initialGrams: Double?,
) : ViewModel() {
    var loading by mutableStateOf(true); private set
    var notFound by mutableStateOf(false); private set
    var food by mutableStateOf<FoodEntity?>(null); private set
    var entry by mutableStateOf<DiaryEntryEntity?>(null); private set
    var grams by mutableStateOf(initialGrams?.let { Fmt.grams(it) } ?: "")
    var meal by mutableStateOf(meal ?: mealFor())
    var error by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false); private set
    val favorite = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            if (entryId != null) {
                val e = c.diary.entryOnce(entryId)
                if (e == null || e.deleted) { notFound = true } else {
                    entry = e; grams = Fmt.grams(e.grams); this@FoodDetailViewModel.meal = e.meal
                    food = e.foodId?.let { c.foods.byId(it) }
                }
            } else if (foodId != null) {
                val f = c.foods.byId(foodId)
                if (f == null) notFound = true else { food = f; if (grams.isEmpty()) grams = Fmt.grams(f.servingG) }
            }
            loading = false
            val fid = entry?.foodId ?: food?.id
            if (fid != null) c.foods.observeIsFavorite(userId, fid).collect { favorite.value = it }
        }
    }

    val name get() = entry?.name ?: food?.name.orEmpty()
    val brand get() = entry?.brand ?: food?.brand.orEmpty()
    val per100: Macros get() = entry?.let { Macros(it.kcal100, it.protein100, it.fat100, it.carbs100) }
        ?: food?.let { Macros(it.kcal100, it.protein100, it.fat100, it.carbs100) } ?: Macros()
    val gramsValue: Double? get() = Fmt.parse(grams)
    val total: Macros get() = Macros.of(per100, gramsValue ?: 0.0)

    fun toggleFavorite() = viewModelScope.launch {
        val fid = entry?.foodId ?: food?.id ?: return@launch
        c.foods.setFavorite(userId, fid, !favorite.value)
    }

    fun save(onDone: () -> Unit) {
        val g = gramsValue
        if (g == null || g <= 0 || g > 5000) { error = "Укажите вес от 1 до 5000 г"; return }
        saving = true
        viewModelScope.launch {
            try {
                val e = entry
                if (e != null) c.diary.update(e, g, meal)
                else c.diary.add(userId, date, meal, food ?: return@launch, g)
                onDone()
            } catch (ex: Exception) { error = ex.message } finally { saving = false }
        }
    }

    fun delete(onDone: (DiaryEntryEntity) -> Unit) = viewModelScope.launch {
        val e = entry ?: return@launch
        c.diary.delete(e); onDone(e)
    }

    fun restore(e: DiaryEntryEntity) = c.appScope.launch { c.diary.restore(e) }
}

@Composable
fun FoodDetailScreen(nav: NavHostController, foodId: String?, entryId: String?, date: LocalDate, meal: Meal?, initialGrams: Double?) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "fd-$foodId-$entryId") { FoodDetailViewModel(it, uid, foodId, entryId, date, meal, initialGrams) }
    val fav by vm.favorite.collectAsState()
    val c = Calora.colors
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val isEntry = entryId != null

    LaunchedEffect(vm.notFound) { if (vm.notFound) { snackbar.showSnackbar("Запись не найдена"); nav.popBackStack() } }

    Page(
        kicker = if (isEntry) "Запись · ${vm.meal.title}" else "Продукт",
        title = null, onBack = { nav.popBackStack() },
        trailing = {
            if (vm.food != null || vm.entry?.foodId != null)
                CaloraIconButton(if (fav) CaloraIcons.StarFilled else CaloraIcons.Star, if (fav) "Убрать из избранного" else "В избранное", { vm.toggleFavorite() }, tint = if (fav) c.tomato else c.ink)
            if (isEntry) CaloraIconButton(CaloraIcons.Trash, "Удалить запись", {
                vm.delete { e ->
                    nav.popBackStack()
                    scope.launch {
                        if (snackbar.showSnackbar("Запись удалена", actionLabel = "Вернуть") == SnackbarResult.ActionPerformed) vm.restore(e)
                    }
                }
            })
        },
        bottom = if (vm.loading) null else ({
            val t = vm.total
            CaloraButton(
                (if (isEntry) "Сохранить" else "Добавить в «${vm.meal.title}»") + " · ${Fmt.kcal(t.kcal)} ккал",
                { vm.save { nav.popBackStack() } }, Modifier.fillMaxWidth(), loading = vm.saving,
                tone = if (isEntry) ButtonTone.Ink else ButtonTone.Tomato,
            )
        }),
    ) {
        if (vm.loading) { LoadingBlock("Загружаем продукт"); return@Page }
        val f = vm.food
        if (f?.imageUrl != null) {
            AsyncImage(f.imageUrl, vm.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(2.2f).clip(Corners.plate).background(c.sand))
            Spacer(Modifier.height(Space.l))
        }
        vm.entry?.photoUri?.let {
            AsyncImage(it, "Фото блюда", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1.8f).clip(Corners.plate).background(c.sand))
            Spacer(Modifier.height(Space.l))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val src = when (f?.source) {
                FoodSource.SEED -> "Справочник Calora"; FoodSource.OFF -> "Open Food Facts"
                FoodSource.CUSTOM -> "Мой продукт"; FoodSource.RECIPE -> "Мой рецепт"; null -> if (vm.entry?.estimated == true) "Оценка по фото" else "Запись"
            }
            Tag(src)
            if (f?.barcode != null) Tag(f.barcode)
        }
        Spacer(Modifier.height(Space.m))
        Text(vm.name, style = Calora.type.display, color = c.ink)
        if (vm.brand.isNotBlank()) Text(vm.brand, style = Calora.type.body, color = c.inkSoft)
        Spacer(Modifier.height(Space.xl))

        // Live totals for the chosen weight
        val t = vm.total
        Kicker("В порции ${vm.gramsValue?.let { Fmt.grams(it) } ?: "—"} г", index = "Σ")
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Fmt.kcal(t.kcal), style = Calora.type.hero.copy(fontSize = Calora.type.hero.fontSize * 0.8f), color = c.ink)
            Spacer(Modifier.width(8.dp))
            Text("ККАЛ", style = Calora.type.labelStrong, color = c.inkMute, modifier = Modifier.padding(bottom = 12.dp))
        }
        InkRule()
        MacroTriplet(t)
        Hairline()
        Spacer(Modifier.height(Space.xl))

        GramStepper(
            vm.grams, { vm.grams = it; vm.error = null },
            presets = buildList {
                val serving = f?.servingG ?: vm.entry?.grams
                if (serving != null && serving != 100.0) add("Порция ${Fmt.grams(serving)} г" to serving)
                add("50 г" to 50.0); add("100 г" to 100.0); add("150 г" to 150.0); add("200 г" to 200.0)
            },
            error = vm.error,
        )
        Spacer(Modifier.height(Space.xl))
        Kicker("Приём пищи")
        RuledTabs(Meal.entries, vm.meal, { vm.meal = it }, { it.title })
        Spacer(Modifier.height(Space.section))

        // Reference: per 100 g
        Kicker("Пищевая ценность на 100 г")
        Spacer(Modifier.height(6.dp))
        Hairline(color = c.ink)
        val p = vm.per100
        listOf("Энергия" to "${Fmt.kcal(p.kcal)} ккал", "Белки" to "${Fmt.decimal(p.protein)} г", "Жиры" to "${Fmt.decimal(p.fat)} г", "Углеводы" to "${Fmt.decimal(p.carbs)} г").forEach { (k, v) ->
            com.calora.app.ui.components.KeyValue(k, v); Hairline()
        }
        if (vm.entry?.estimated == true) {
            Spacer(Modifier.height(Space.l))
            NoteBlock("Значения получены оценкой по фотографии. Если знаете точный вес — поправьте его выше.")
        }
        if (f != null && f.source == FoodSource.CUSTOM && f.userId == uid) {
            Spacer(Modifier.height(Space.l))
            com.calora.app.ui.components.TextAction("Редактировать продукт", onClick = { nav.navigate(Routes.manual(date, vm.meal, foodId = f.id)) })
        }
        vm.error?.takeIf { vm.gramsValue != null }?.let { Spacer(Modifier.height(Space.l)); ErrorBlock(it) }
    }
}

@Composable
fun MacroTriplet(t: Macros) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 12.dp)) {
        listOf("Белки" to t.protein, "Жиры" to t.fat, "Углеводы" to t.carbs).forEachIndexed { i, (n, v) ->
            if (i > 0) VRule()
            Column(Modifier.weight(1f).padding(start = if (i > 0) 12.dp else 0.dp)) {
                Kicker(n)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Fmt.grams(v), style = Calora.type.figureSmall.copy(fontSize = Calora.type.figureSmall.fontSize * 1.3f), color = Calora.colors.ink)
                    Text(" г", style = Calora.type.small, color = Calora.colors.inkMute)
                }
            }
        }
    }
}

