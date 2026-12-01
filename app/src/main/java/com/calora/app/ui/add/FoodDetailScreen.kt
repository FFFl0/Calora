package com.calora.app.ui.add

import androidx.compose.runtime.remember
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.calora.app.data.catalog.CatalogRecipe
import com.calora.app.data.catalog.ResolvedIngredient
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.repo.IngredientDraft
import com.calora.app.data.repo.RecipeLimitReached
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
    /** Ready-made recipe behind this dish, with its composition (null for plain products). */
    var recipe by mutableStateOf<CatalogRecipe?>(null); private set
    var composition by mutableStateOf<List<ResolvedIngredient>>(emptyList()); private set
    var copying by mutableStateOf(false); private set
    var units by mutableStateOf<List<com.calora.app.data.repo.FoodRepository.HouseUnit>>(emptyList()); private set
    /** Daily targets, for "share of the day" hints. */
    var targets by mutableStateOf<com.calora.app.data.db.ProfileEntity?>(null); private set
    /** Catalogue categories that are dishes rather than ingredients. */
    fun unitsByName(name: String) = c.foods.unitsByName(name)

    // Moderator tools on a published community recipe.
    var moderator by mutableStateOf(false); private set
    var modBusy by mutableStateOf(false); private set
    fun moderate(unpublishReason: String?, onDone: (String?, String) -> Unit) {
        val r = recipe?.takeIf { it.community } ?: return
        val id = r.id.removePrefix("community-")
        if (unpublishReason != null && unpublishReason.isBlank()) { onDone(null, "Укажите причину — автор её увидит"); return }
        modBusy = true
        viewModelScope.launch {
            try {
                if (unpublishReason != null) { c.community.unpublish(userId, id, unpublishReason); onDone("Рецепт снят с публикации", "") }
                else {
                    val row = c.community.approved().firstOrNull { it.id == id } ?: error("Рецепт уже снят или удалён")
                    c.community.deleteAsModerator(row); onDone("Рецепт удалён", "")
                }
            } catch (e: Exception) { onDone(null, e.message ?: "Не получилось") }
            finally { modBusy = false }
        }
    }

    // Likes for community recipes (needs a cloud account).
    var liked by mutableStateOf(false); private set
    var likes by mutableStateOf(0); private set
    fun toggleLike(onError: (String) -> Unit) {
        val r = recipe?.takeIf { it.community } ?: return
        val next = !liked
        liked = next; likes = (likes + if (next) 1 else -1).coerceAtLeast(0)
        viewModelScope.launch {
            runCatching { c.community.setLiked(r.id, next) }.onFailure {
                liked = !next; likes = (likes + if (next) -1 else 1).coerceAtLeast(0)
                onError(it.message ?: "Не удалось поставить лайк")
            }
        }
    }

    val isDish: Boolean get() = recipe != null || food?.source == FoodSource.RECIPE || food?.source == FoodSource.COMMUNITY ||
        food?.category in setOf("Блюда", "Супы", "Салаты", "Фастфуд")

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
            food?.let { f ->
                units = c.foods.unitsFor(f)
                if (f.source == com.calora.app.data.db.FoodSource.COMMUNITY) c.community.loadCache()
                c.catalog.forFood(f)?.let { r ->
                    val seed = c.foods.seedByName()
                    recipe = r; composition = c.catalog.resolve(r) { seed[it] }
                }
            }
            targets = c.profiles.get(userId)
            recipe?.takeIf { it.community }?.let { r ->
                likes = r.likes
                launch { liked = r.id in c.community.myLikes(userId) }
                launch { moderator = c.community.isModerator(userId) }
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

    /** Copies the ready-made recipe into the user's own recipes so it can be edited. */
    fun copyRecipe(onDone: (String?, String?) -> Unit) {
        val r = recipe ?: return
        copying = true
        viewModelScope.launch {
            try {
                val saved = c.recipes.save(
                    userId, null, r.title,
                    composition.map { IngredientDraft(it.foodId, it.name, it.grams, it.per100.kcal, it.per100.protein, it.per100.fat, it.per100.carbs) },
                    r.yieldG, r.servings, (r.steps.mapIndexed { i, s -> "${i + 1}. $s" } + r.tips.map { "Совет: $it" }).joinToString("\n"),
                    c.settings.get(userId).premium, photoUri = r.photoUri,
                )
                onDone(saved.id, null)
            } catch (e: RecipeLimitReached) { onDone(null, e.message) }
            catch (e: Exception) { onDone(null, e.message ?: "Не удалось сохранить") }
            finally { copying = false }
        }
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
        kicker = if (isEntry) "Запись · ${vm.meal.title}" else if (vm.isDish) "Блюдо" else "Продукт",
        title = null, onBack = { nav.popBackStack() },
        trailing = {
            if (vm.recipe?.community == true) {
                CaloraIconButton(if (vm.liked) CaloraIcons.HeartFilled else CaloraIcons.Heart, if (vm.liked) "Убрать лайк" else "Нравится", {
                    vm.toggleLike { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                }, tint = if (vm.liked) c.tomato else c.ink)
                if (vm.likes > 0) Text("${vm.likes}", style = Calora.type.labelStrong, color = c.inkMute)
            }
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
            // Compact weight control that stays on screen while the page scrolls.
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CaloraIconButton(CaloraIcons.Minus, "Меньше", {
                    vm.grams = Fmt.grams(((vm.gramsValue ?: 0.0) - 10).coerceAtLeast(1.0)); vm.error = null
                }, background = c.sand, size = 40.dp, iconSize = 16.dp)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${vm.gramsValue?.let { Fmt.grams(it) } ?: "—"} г", style = Calora.type.figureSmall, color = c.ink)
                    Text("ВЕС ПОРЦИИ", style = Calora.type.label, color = c.inkMute)
                }
                CaloraIconButton(CaloraIcons.Plus, "Больше", {
                    vm.grams = Fmt.grams(((vm.gramsValue ?: 0.0) + 10).coerceAtMost(5000.0)); vm.error = null
                }, background = c.sand, size = 40.dp, iconSize = 16.dp)
            }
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
            // Shown whole in the image's own proportions, never cropped.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                com.calora.app.ui.components.WholePhoto(f.imageUrl, vm.name, Modifier.widthIn(max = 520.dp).fillMaxWidth())
            }
            vm.recipe?.credit?.let { cr ->
                Text("ФОТО: ${cr.author.uppercase()} · ${cr.license} · WIKIMEDIA COMMONS", style = Calora.type.label, color = c.inkMute, modifier = Modifier.padding(top = 6.dp))
            }
            vm.recipe?.takeIf { it.community }?.let { r ->
                Text("РЕЦЕПТ ОТ ${(r.author ?: "пользователя Calora").uppercase()} · ПРОВЕРЕН МОДЕРАТОРОМ", style = Calora.type.label, color = c.inkMute, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(Space.l))
        }
        vm.entry?.photoUri?.let {
            com.calora.app.ui.components.WholePhoto(it, "Фото блюда", Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.l))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val src = when (f?.source) {
                FoodSource.SEED -> if (vm.recipe != null) "Рецепт Calora" else "Справочник Calora"; FoodSource.OFF -> "Open Food Facts"
                FoodSource.CUSTOM -> "Мой продукт"; FoodSource.RECIPE -> "Мой рецепт"; FoodSource.COMMUNITY -> "Рецепт сообщества"; null -> if (vm.entry?.estimated == true) "Оценка по фото" else "Запись"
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
        vm.targets?.takeIf { it.kcalTarget > 0 }?.let { p ->
            val share = t.kcal / p.kcalTarget
            Text(
                "≈ ${Fmt.percent(share)} дневной нормы · белок ${Fmt.percent(if (p.proteinG > 0) t.protein / p.proteinG else 0.0)} нормы",
                style = Calora.type.small, color = if (share > 0.5) c.tomato else c.inkSoft, modifier = Modifier.padding(bottom = 6.dp),
            )
            Box(Modifier.fillMaxWidth().height(4.dp).background(c.sand)) {
                Box(Modifier.fillMaxWidth(share.coerceIn(0.0, 1.0).toFloat()).height(4.dp).background(if (share > 0.5) c.tomato else c.olive))
            }
            Spacer(Modifier.height(8.dp))
        }
        InkRule()
        MacroTriplet(t)
        Hairline()
        Spacer(Modifier.height(Space.xl))

        GramStepper(
            vm.grams, { vm.grams = it; vm.error = null },
            presets = buildList {
                // Household measures first: people count eggs and spoons, not grams.
                vm.units.forEach { u ->
                    add("1 ${u.label} · ${Fmt.grams(u.grams)} г" to u.grams)
                    if (u.grams * 2 <= 600) add("2 ${u.label} · ${Fmt.grams(u.grams * 2)} г" to u.grams * 2)
                }
                val serving = f?.servingG ?: vm.entry?.grams
                if (serving != null && serving != 100.0) {
                    if (vm.recipe != null) add("½ порции · ${Fmt.grams(serving / 2)} г" to serving / 2)
                    add("1 порция · ${Fmt.grams(serving)} г" to serving)
                }
                add("100 г" to 100.0)
                if (vm.units.isEmpty()) { add("50 г" to 50.0); add("150 г" to 150.0); add("200 г" to 200.0) }
            },
            error = vm.error,
        )
        Spacer(Modifier.height(Space.xl))
        Kicker("Приём пищи")
        RuledTabs(Meal.entries, vm.meal, { vm.meal = it }, { it.title })
        Spacer(Modifier.height(Space.section))

        vm.recipe?.let { r -> RecipeComposition(r, vm.composition, vm.gramsValue ?: r.servingG, unitsOf = { n -> vm.unitsByName(n) }) }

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
        if (vm.recipe != null) {
            Spacer(Modifier.height(Space.l))
            com.calora.app.ui.components.TextAction(if (vm.copying) "Сохраняем…" else "Сохранить в мои рецепты и изменить", onClick = {
                vm.copyRecipe { id, err ->
                    if (id != null) nav.navigate(Routes.recipe(id))
                    else scope.launch {
                        if (snackbar.showSnackbar(err ?: "Ошибка", actionLabel = "Premium") == SnackbarResult.ActionPerformed) nav.navigate(Routes.PREMIUM)
                    }
                }
            })
        }
        if (vm.moderator && vm.recipe?.community == true) {
            var reason by remember { mutableStateOf("") }
            var confirmDelete by remember { mutableStateOf(false) }
            val done: (String?, String) -> Unit = { ok, err ->
                scope.launch { snackbar.showSnackbar(ok ?: err) }
                if (ok != null) nav.popBackStack()
            }
            Spacer(Modifier.height(Space.section))
            com.calora.app.ui.components.SectionHead("Модератор", index = "M")
            Spacer(Modifier.height(Space.m))
            com.calora.app.ui.components.LineField(reason, { reason = it.take(300) }, "Причина снятия", singleLine = false, placeholder = "Автор увидит её в своём рецепте")
            Spacer(Modifier.height(Space.m))
            CaloraButton("Снять с публикации", { vm.moderate(reason, done) }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, loading = vm.modBusy)
            if (!confirmDelete) com.calora.app.ui.components.TextAction("Удалить рецепт", color = c.tomato, onClick = { confirmDelete = true })
            else {
                Text("Удалить насовсем вместе с фото? Отменить нельзя.", style = Calora.type.small, color = c.tomato, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CaloraButton("Отмена", { confirmDelete = false }, Modifier.weight(1f), tone = ButtonTone.Outline)
                    CaloraButton("Удалить", { confirmDelete = false; vm.moderate(null, done) }, Modifier.weight(1f), tone = ButtonTone.Tomato, loading = vm.modBusy)
                }
            }
        }
        if (f != null && f.source == FoodSource.CUSTOM && f.userId == uid) {
            Spacer(Modifier.height(Space.l))
            com.calora.app.ui.components.TextAction("Редактировать продукт", onClick = { nav.navigate(Routes.manual(date, vm.meal, foodId = f.id)) })
        }
        vm.error?.takeIf { vm.gramsValue != null }?.let { Spacer(Modifier.height(Space.l)); ErrorBlock(it) }
    }
}

/**
 * Composition of a ready-made dish. By default it lists the whole batch (what you buy and cook);
 * a toggle rescales it to the portion chosen above: share = batch grams × portion ÷ cooked yield.
 */
@Composable
private fun RecipeComposition(
    r: CatalogRecipe, parts: List<ResolvedIngredient>, portionG: Double,
    unitsOf: (String) -> List<com.calora.app.data.repo.FoodRepository.HouseUnit>,
) {
    val c = Calora.colors
    var perPortion by rememberSaveable(r.id) { mutableStateOf(false) }
    // Scaling: cook for any number of servings; every weight is multiplied by servings ÷ recipe servings.
    var servings by rememberSaveable(r.id) { mutableStateOf(r.servings) }
    var shopping by remember { mutableStateOf(false) }
    val k = if (perPortion) portionG / r.yieldG else servings.toDouble() / r.servings
    val servingsText = "$servings ${Fmt.plural(servings, "порция", "порции", "порций")}"
    com.calora.app.ui.components.SectionHead("Состав", index = "01")
    Text(
        "По рецепту: ${r.servings} ${Fmt.plural(r.servings, "порция", "порции", "порций")} по ${Fmt.grams(r.servingG)} г, всего ${Fmt.grams(r.yieldG)} г" + (r.time.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
        style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 8.dp),
    )
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Готовлю на", style = Calora.type.body, color = c.ink, modifier = Modifier.weight(1f))
        CaloraIconButton(CaloraIcons.Minus, "Меньше порций", { perPortion = false; servings = (servings - 1).coerceAtLeast(1) }, background = c.sand, size = 40.dp, iconSize = 16.dp)
        Text(servingsText, style = Calora.type.bodyStrong, color = if (perPortion) c.inkMute else c.ink, modifier = Modifier.width(104.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        CaloraIconButton(CaloraIcons.Plus, "Больше порций", { perPortion = false; servings = (servings + 1).coerceAtMost(50) }, background = c.sand, size = 40.dp, iconSize = 16.dp)
    }
    Row(Modifier.padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tag("На $servingsText", selected = !perPortion, onClick = { perPortion = false })
        Tag("На мою порцию ${Fmt.grams(portionG)} г", selected = perPortion, onClick = { perPortion = true })
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text("ПРОДУКТ", style = Calora.type.label, color = c.inkMute, modifier = Modifier.weight(1f))
        Text("ВЕС", style = Calora.type.label, color = c.inkMute, modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        Text("ККАЛ", style = Calora.type.label, color = c.inkMute, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
    parts.forEach { p ->
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = Calora.type.body, color = c.ink)
                unitHint(p.grams * k, unitsOf(p.name))?.let { Text(it, style = Calora.type.small, color = c.inkMute) }
            }
            Text("${Fmt.grams(p.grams * k)} г", style = Calora.type.bodyStrong, color = c.ink, modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Text(Fmt.kcal(p.total.kcal * k), style = Calora.type.small, color = c.inkMute, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        Hairline()
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text("Итого", style = Calora.type.bodyStrong, color = c.ink, modifier = Modifier.weight(1f))
        Text("${Fmt.grams(parts.sumOf { it.grams } * k)} г", style = Calora.type.bodyStrong, color = c.ink, modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        Text(Fmt.kcal(parts.sumOf { it.total.kcal } * k), style = Calora.type.bodyStrong, color = c.ink, modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
    Text(
        if (perPortion) "Сколько продуктов приходится на вашу порцию. Вес сырых продуктов отличается от веса готового блюда: вода частично выкипает или впитывается."
        else "Продукты на $servingsText. После приготовления получится около ${Fmt.grams(r.yieldG * k)} г. КБЖУ на 100 г от числа порций не зависят.",
        style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(Space.m))
    CaloraButton("Список покупок на $servingsText", { perPortion = false; shopping = true }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, icon = CaloraIcons.Check)
    if (shopping) ShoppingSheet(r.title, servingsText, parts.filter { it.name != "Вода" }.map { it.name to it.grams * servings / r.servings }, unitsOf) { shopping = false }
    Spacer(Modifier.height(Space.section))
    com.calora.app.ui.components.SectionHead("Как готовить", index = "02")
    r.steps.forEachIndexed { i, s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Text("%02d".format(i + 1), style = Calora.type.labelStrong, color = c.tomato, modifier = Modifier.width(32.dp).padding(top = 3.dp))
            Text(s, style = Calora.type.body, color = c.ink, modifier = Modifier.weight(1f))
        }
        if (i < r.steps.lastIndex) com.calora.app.ui.components.Hairline()
    }
    if (r.tips.isNotEmpty()) {
        Spacer(Modifier.height(Space.section))
        com.calora.app.ui.components.SectionHead("Советы", index = "03")
        r.tips.forEach { t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("—", style = Calora.type.bodyStrong, color = c.olive, modifier = Modifier.width(32.dp))
                Text(t, style = Calora.type.body, color = c.inkSoft, modifier = Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(Space.section))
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


/** "≈ 3 шт" for weights that read better as pieces or spoons; null when grams are clearer. */
private fun unitHint(grams: Double, units: List<com.calora.app.data.repo.FoodRepository.HouseUnit>): String? {
    val u = units.firstOrNull() ?: return null
    if (u.label == "тарелка" || u.label == "порция сухих") return null
    val n = grams / u.grams
    if (n < 0.5 || n > 30) return null
    val rounded = if (n < 3) (n * 2).roundToInt() / 2.0 else n.roundToInt().toDouble()
    return "≈ ${Fmt.decimal(rounded)} ${u.label}"
}

/** Ingredients to buy, with tick boxes and sharing to any messenger or notes app. */
@Composable
private fun ShoppingSheet(
    title: String, servingsText: String, items: List<Pair<String, Double>>,
    unitsOf: (String) -> List<com.calora.app.data.repo.FoodRepository.HouseUnit>, onDismiss: () -> Unit,
) {
    val c = Calora.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val checked = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    fun line(name: String, g: Double): String {
        val grams = if (g >= 50) (g / 5).roundToInt() * 5.0 else g
        return "$name — ${Fmt.grams(grams)} г" + (unitHint(g, unitsOf(name))?.let { " ($it)" } ?: "")
    }
    com.calora.app.ui.components.CaloraSheet(onDismiss) {
        Kicker("Список покупок")
        Text("$title · $servingsText", style = Calora.type.title, color = c.ink, modifier = Modifier.padding(top = 4.dp, bottom = Space.m))
        items.forEach { (name, g) ->
            val done = checked[name] == true
            Row(Modifier.fillMaxWidth().clickable { checked[name] = !done }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).border(1.5.dp, if (done) c.olive else c.inkMute, Corners.control).background(if (done) c.olive else androidx.compose.ui.graphics.Color.Transparent, Corners.control), contentAlignment = Alignment.Center) {
                    if (done) androidx.compose.material3.Icon(CaloraIcons.Check, null, tint = c.paper, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(line(name, g), style = Calora.type.body, color = if (done) c.inkMute else c.ink,
                    textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
            }
            Hairline()
        }
        Text("Соль, специи и вода в список не входят.", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(Space.l))
        CaloraButton("Поделиться списком", {
            val text = "Покупки: $title ($servingsText)\n" + items.filter { checked[it.first] != true }.joinToString("\n") { "• " + line(it.first, it.second) }
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
            context.startActivity(android.content.Intent.createChooser(send, "Список покупок"))
        }, Modifier.fillMaxWidth(), tone = ButtonTone.Tomato)
    }
}
