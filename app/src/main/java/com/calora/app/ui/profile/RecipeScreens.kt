package com.calora.app.ui.profile

import androidx.compose.foundation.background
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.calora.app.data.catalog.CatalogRecipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.calora.app.AppContainer
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.RecipeEntity
import com.calora.app.data.repo.IngredientDraft
import com.calora.app.data.repo.RecipeLimitReached
import com.calora.app.data.repo.RecipeRepository
import com.calora.app.domain.Fmt
import com.calora.app.domain.Macros
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.add.MacroTriplet
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.ListRow
import com.calora.app.ui.components.NoteBlock
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.SkeletonRows
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.scan.FoodPickerSheet
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate

data class CatalogCard(val recipe: CatalogRecipe, val foodId: String?, val kcalPerServing: Double, val proteinPerServing: Double = 0.0)

/** Catalogue filters; one active at a time. */
enum class RecipeFilter(val label: String, val test: (CatalogCard) -> Boolean) {
    ALL("Все", { true }),
    BREAKFAST("Завтраки", { "breakfast" in it.recipe.tags }),
    SOUP("Супы", { "soup" in it.recipe.tags }),
    SALAD("Салаты", { "salad" in it.recipe.tags }),
    MAIN("Горячее", { "main" in it.recipe.tags }),
    FASTFOOD("Фастфуд", { "fastfood" in it.recipe.tags }),
    LIGHT("До 300 ккал", { it.kcalPerServing in 1.0..300.0 }),
    PROTEIN("Много белка", { it.proteinPerServing >= 20 }),
    QUICK("До 30 минут", { (it.recipe.minutes ?: Int.MAX_VALUE) <= 30 }),
}

enum class CommunitySort(val label: String) { POPULAR("Популярные"), NEW("Новые"), SAVED("Сохранённые") }

class RecipesViewModel(c: AppContainer, userId: String) : ViewModel() {
    val state = combine(c.recipes.observeAll(userId), c.settings.settings(userId)) { r, s -> r to s.premium }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    var catalog by mutableStateOf<List<CatalogCard>>(emptyList()); private set
    var community by mutableStateOf<List<CatalogCard>>(emptyList()); private set
    var moderator by mutableStateOf(false); private set
    val communityAvailable = c.community.available
    var filter by mutableStateOf(RecipeFilter.ALL)
    var sort by mutableStateOf(CommunitySort.POPULAR)
    /** Favourite food ids: the star on a dish saves it. */
    val favorites = c.foods.observeFavorites(userId).map { l -> l.map { it.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun communityShown(saved: Set<String>): List<CatalogCard> {
        val base = community.filter(filter.test)
        return when (sort) {
            CommunitySort.POPULAR -> base.sortedWith(compareByDescending<CatalogCard> { it.recipe.likes }.thenByDescending { it.recipe.updatedAt })
            CommunitySort.NEW -> base.sortedByDescending { it.recipe.updatedAt }
            CommunitySort.SAVED -> base.filter { it.foodId in saved }
        }
    }

    init {
        viewModelScope.launch {
            c.foods.ensureSeeded()
            val seed = c.foods.seedByName()
            catalog = c.catalog.all().map { r ->
                val dish = seed[r.food]
                CatalogCard(r, dish?.id, (dish?.kcal100 ?: 0.0) * r.servingG / 100, (dish?.protein100 ?: 0.0) * r.servingG / 100)
            }
        }
        if (c.community.available) viewModelScope.launch {
            c.community.loadCache(); showCommunity(c)
            c.community.refreshApproved(); showCommunity(c)
            moderator = c.community.isModerator(userId)
        }
    }

    private fun showCommunity(c: AppContainer) {
        community = c.catalog.community.map { r ->
            val parts = c.catalog.resolve(r) { null }
            CatalogCard(r, r.foodId, parts.sumOf { it.total.kcal } / r.servings, parts.sumOf { it.total.protein } / r.servings)
        }
    }
}

@Composable
fun RecipesScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "recipes-$uid") { RecipesViewModel(it, uid) }
    val st by vm.state.collectAsStateWithLifecycle()
    val saved by vm.favorites.collectAsStateWithLifecycle()
    Page("Рецепты", "Мои рецепты", onBack = { nav.popBackStack() },
        lede = "Соберите блюдо из ингредиентов один раз — и добавляйте его в дневник порциями.",
        bottom = { CaloraButton("Новый рецепт", { nav.navigate(Routes.recipe(null)) }, Modifier.fillMaxWidth(), icon = CaloraIcons.Plus) }) {
        val (list, premium) = st ?: run { SkeletonRows(3); return@Page }
        SectionHead("Мои рецепты · ${list.size}", index = "01")
        if (!premium) {
            Text("ИСПОЛЬЗОВАНО ${list.size} ИЗ ${RecipeRepository.FREE_LIMIT}", style = Calora.type.label, color = Calora.colors.inkMute, modifier = Modifier.padding(top = 4.dp))
        }
        if (list.isEmpty()) EmptyState("Своих рецептов нет", "Например, откройте ниже «Классический борщ», нажмите «Сохранить в мои рецепты и изменить» и поменяйте состав под свою кастрюлю. Или нажмите «Новый рецепт» и соберите блюдо из продуктов.", icon = CaloraIcons.Recipe)
        else list.forEach { r -> RecipeRow(r) { nav.navigate(Routes.recipe(r.id)) } }

        Spacer(Modifier.height(Space.section))
        val shown = vm.catalog.filter(vm.filter.test)
        SectionHead("Готовые рецепты Calora · ${shown.size}", index = "02")
        Text("Состав, шаги и КБЖУ, рассчитанные по ингредиентам.", style = Calora.type.small, color = Calora.colors.inkMute, modifier = Modifier.padding(top = 4.dp, bottom = Space.m))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(bottom = Space.l),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecipeFilter.entries.forEach { f -> com.calora.app.ui.components.Tag(f.label, selected = vm.filter == f, onClick = { vm.filter = f }) }
        }
        if (shown.isEmpty()) Text("Под этот фильтр рецептов нет.", style = Calora.type.body, color = Calora.colors.inkSoft, modifier = Modifier.padding(bottom = Space.l))
        CatalogGrid(shown, nav)

        if (vm.communityAvailable) {
            Spacer(Modifier.height(Space.section))
            SectionHead("Рецепты сообщества · ${vm.community.size}", index = "03")
            Text(
                "Рецепты пользователей Calora, прошедшие модерацию. Чтобы поделиться своим, откройте его в «Мои рецепты» и нажмите «Опубликовать».",
                style = Calora.type.small, color = Calora.colors.inkMute, modifier = Modifier.padding(top = 4.dp, bottom = Space.m),
            )
            if (vm.community.isEmpty()) Text("Пока пусто — станьте первым автором.", style = Calora.type.body, color = Calora.colors.inkSoft)
            else {
                com.calora.app.ui.components.RuledTabs(CommunitySort.entries, vm.sort, { vm.sort = it }, { it.label })
                Spacer(Modifier.height(Space.m))
                val list = vm.communityShown(saved)
                if (list.isEmpty()) Text(
                    if (vm.sort == CommunitySort.SAVED) "Сохраняйте рецепты звёздочкой на странице блюда — они появятся здесь." else "Под этот фильтр рецептов нет.",
                    style = Calora.type.body, color = Calora.colors.inkSoft,
                )
                else CatalogGrid(list, nav)
            }
            if (vm.moderator) {
                Spacer(Modifier.height(Space.l))
                CaloraButton("Модерация рецептов", { nav.navigate(Routes.MODERATION) }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
            }
        }
    }
}

@Composable
private fun CatalogGrid(cards: List<CatalogCard>, nav: NavHostController) {
    cards.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = Space.l), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { card ->
                CatalogTile(card, Modifier.weight(1f)) { card.foodId?.let { nav.navigate(Routes.food(it, LocalDate.now(), null)) } }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Photo-led tile: the image carries the grid, type sits underneath on the page. */
@Composable
private fun CatalogTile(card: CatalogCard, modifier: Modifier, onClick: () -> Unit) {
    val c = Calora.colors
    Column(modifier.clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(Corners.plate).background(c.sand), contentAlignment = Alignment.Center) {
            if (card.recipe.photoUri != null) AsyncImage(card.recipe.photoUri, card.recipe.title, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            else androidx.compose.material3.Icon(CaloraIcons.Recipe, null, tint = c.inkMute)
        }
        Spacer(Modifier.height(8.dp))
        Text(card.recipe.title, style = Calora.type.bodyStrong, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val meta = if (card.recipe.community) "♥ ${card.recipe.likes} · ${(card.recipe.author ?: "").uppercase()}" else card.recipe.time.uppercase()
        Text("${Fmt.kcal(card.kcalPerServing)} ККАЛ · $meta", style = Calora.type.label, color = c.inkMute, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecipeRow(r: RecipeEntity, onClick: () -> Unit) {
    ListRow(onClick = onClick) {
        Box(Modifier.size(56.dp).clip(Corners.control).background(Calora.colors.sand), contentAlignment = Alignment.Center) {
            if (r.photoUri != null) AsyncImage(r.photoUri, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            else androidx.compose.material3.Icon(CaloraIcons.Recipe, null, tint = Calora.colors.inkMute, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, style = Calora.type.bodyStrong, color = Calora.colors.ink)
            Text("${r.servings} ${Fmt.plural(r.servings, "порция", "порции", "порций")} · выход ${Fmt.grams(r.yieldG)} г", style = Calora.type.small, color = Calora.colors.inkMute)
        }
        androidx.compose.material3.Icon(CaloraIcons.ChevronRight, null, tint = Calora.colors.inkMute)
    }
}

data class DraftLine(val key: Long = System.nanoTime(), val food: IngredientDraft, val grams: String)

class RecipeEditorViewModel(private val c: AppContainer, private val userId: String, private val id: String?) : ViewModel() {
    var name by mutableStateOf(""); var servings by mutableStateOf("2"); var yieldG by mutableStateOf("")
    /** Cooking steps, one field each; stored as numbered lines in RecipeEntity.instructions. */
    val steps = mutableStateListOf("")
    val instructions: String get() = steps.map { it.trim() }.filter { it.isNotEmpty() }
        .mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n")

    fun addStep() { if (steps.size < 40) steps += "" }
    fun setStep(i: Int, t: String) { if (i in steps.indices) steps[i] = t.replace("\n", " ").take(500) }
    fun removeStep(i: Int) { if (steps.size > 1) steps.removeAt(i) else steps[0] = "" }
    fun moveStep(i: Int, by: Int) { val j = i + by; if (i in steps.indices && j in steps.indices) { val t = steps[i]; steps[i] = steps[j]; steps[j] = t } }
    val lines = mutableStateListOf<DraftLine>()
    var error by mutableStateOf<String?>(null); var limit by mutableStateOf(false); var saving by mutableStateOf(false)
    var foodId by mutableStateOf<String?>(null); private set
    var photoUri by mutableStateOf<String?>(null)

    init {
        if (id != null) viewModelScope.launch {
            c.recipes.load(id)?.let { (r, ing) ->
                name = r.name; servings = "${r.servings}"; yieldG = Fmt.grams(r.yieldG); foodId = r.foodId; photoUri = r.photoUri
                val parsed = r.instructions.lines().map { it.trim().replace(Regex("^\\d+[.)]\\s*"), "") }.filter { it.isNotBlank() }
                steps.clear(); steps.addAll(parsed.ifEmpty { listOf("") })
                lines += ing.map { DraftLine(food = IngredientDraft(it.foodId, it.name, it.grams, it.kcal100, it.protein100, it.fat100, it.carbs100), grams = Fmt.grams(it.grams)) }
            }
        }
    }

    val rawWeight get() = lines.sumOf { Fmt.parse(it.grams) ?: 0.0 }
    val total: Macros get() = lines.fold(Macros()) { a, l -> a + Macros.of(Macros(l.food.kcal100, l.food.p100, l.food.f100, l.food.c100), Fmt.parse(l.grams) ?: 0.0) }
    val yieldValue get() = Fmt.parse(yieldG)?.takeIf { it > 0 } ?: rawWeight
    val per100 get() = if (yieldValue > 0) total * (100.0 / yieldValue) else Macros()
    val perServing get() = total * (1.0 / (servings.toIntOrNull()?.coerceAtLeast(1) ?: 1))

    fun add(f: FoodEntity) { lines += DraftLine(food = IngredientDraft(f.id, f.name, f.servingG, f.kcal100, f.protein100, f.fat100, f.carbs100), grams = Fmt.grams(f.servingG)) }
    fun setGrams(key: Long, g: String) { val i = lines.indexOfFirst { it.key == key }; if (i >= 0) lines[i] = lines[i].copy(grams = g.filter { it.isDigit() || it == ',' || it == '.' }.take(5)) }
    fun remove(key: Long) { lines.removeAll { it.key == key } }

    private suspend fun persist() = c.recipes.save(
        userId, id, name, lines.map { it.food.copy(grams = Fmt.parse(it.grams)!!) }, Fmt.parse(yieldG),
        servings.toIntOrNull() ?: 0, instructions, c.settings.get(userId).premium, photoUri,
    )

    fun save(onDone: (String) -> Unit) {
        if (lines.any { (Fmt.parse(it.grams) ?: 0.0) <= 0 }) { error = "Укажите вес каждого ингредиента"; return }
        saving = true
        viewModelScope.launch {
            try { onDone(persist().foodId) }
            catch (e: RecipeLimitReached) { limit = true; error = e.message }
            catch (e: Exception) { error = e.message } finally { saving = false }
        }
    }

    // ── Publishing to the community catalogue ──
    val communityAvailable = c.community.available
    var submission by mutableStateOf<com.calora.app.data.repo.CommunityRecipe?>(null); private set
    var publishing by mutableStateOf(false); private set
    var publishError by mutableStateOf<String?>(null); private set
    var publishChecked by mutableStateOf(false); private set

    fun loadSubmission() {
        if (id == null || !communityAvailable) return
        viewModelScope.launch {
            submission = runCatching { c.community.mySubmissions(userId)[id] }.getOrNull()
            publishChecked = true
        }
    }

    fun publish(onDone: () -> Unit) {
        val rid = id ?: return
        publishing = true; publishError = null
        viewModelScope.launch {
            try {
                // Publish exactly what is on screen: save first, so unsaved edits aren't lost.
                if (lines.any { (Fmt.parse(it.grams) ?: 0.0) <= 0 }) throw IllegalArgumentException("Укажите вес каждого ингредиента")
                persist()
                submission = c.community.submit(userId, rid); onDone()
            }
            catch (e: Exception) { publishError = e.message ?: "Не удалось отправить рецепт" }
            finally { publishing = false }
        }
    }

    fun withdraw() {
        val rid = id ?: return
        publishing = true; publishError = null
        viewModelScope.launch {
            try { c.community.withdraw(rid); submission = null; c.community.refreshApproved() }
            catch (e: Exception) { publishError = e.message }
            finally { publishing = false }
        }
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch { id?.let { c.recipes.delete(it) }; onDone() }
    suspend fun search(q: String) = c.foods.searchLocal(q, userId).filter { it.id != foodId }
}

@Composable
fun RecipeEditorScreen(nav: NavHostController, id: String?) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "recipe-$id") { RecipeEditorViewModel(it, uid, id) }
    var picker by remember { mutableStateOf(false) }
    val c = Calora.colors
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    Page(
        kicker = if (id == null) "Новый рецепт" else "Рецепт", title = null, onBack = { nav.popBackStack() },
        trailing = { if (id != null) CaloraIconButton(CaloraIcons.Trash, "Удалить рецепт", { vm.delete { nav.popBackStack(); scope.launch { snackbar.showSnackbar("Рецепт удалён") } } }) },
        bottom = {
            CaloraButton("Сохранить рецепт", { vm.save { nav.popBackStack(); scope.launch { snackbar.showSnackbar("Рецепт сохранён — ищите его в поиске") } } }, Modifier.fillMaxWidth(), loading = vm.saving)
            vm.foodId?.let { fid ->
                Spacer(Modifier.height(8.dp))
                CaloraButton("Добавить порцию в дневник", { nav.navigate(Routes.food(fid, LocalDate.now(), null)) }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
            }
        },
    ) {
        RecipePhoto(vm.photoUri) { vm.photoUri = it }
        Spacer(Modifier.height(Space.xl))
        LineField(vm.name, { vm.name = it.take(80) }, "Название", placeholder = "Овощное рагу с индейкой")
        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LineField(vm.servings, { vm.servings = it.filter(Char::isDigit).take(2) }, "Порций", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            LineField(vm.yieldG, { vm.yieldG = it.take(6) }, "Вес готового блюда", suffix = "Г", placeholder = Fmt.grams(vm.rawWeight), keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1.4f))
        }
        Text("Взвесьте готовое блюдо: при варке и запекании вес меняется. Если поле пустое, считаем по сумме ингредиентов.", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(Space.section))

        SectionHead("Ингредиенты · ${vm.lines.size}", index = "01", action = "Добавить", onAction = { picker = true })
        if (vm.lines.isEmpty()) Text("Добавьте продукты из базы — их пищевая ценность подставится автоматически.", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(vertical = 12.dp))
        vm.lines.forEach { l ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(l.food.name, style = Calora.type.bodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Fmt.kcal(l.food.kcal100 * (Fmt.parse(l.grams) ?: 0.0) / 100)} ккал", style = Calora.type.small, color = c.inkMute)
                }
                BasicTextField(
                    l.grams, { vm.setGrams(l.key, it) }, singleLine = true,
                    textStyle = Calora.type.figureSmall.copy(color = c.ink, textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), cursorBrush = SolidColor(c.tomato),
                    modifier = Modifier.width(72.dp).background(c.sand, Corners.control).padding(vertical = 8.dp),
                )
                Text(" г", style = Calora.type.small, color = c.inkMute)
                CaloraIconButton(CaloraIcons.Close, "Убрать ${l.food.name}", { vm.remove(l.key) }, size = 36.dp, iconSize = 16.dp, tint = c.inkMute)
            }
            Hairline()
        }
        TextAction("Добавить ингредиент", onClick = { picker = true })

        if (vm.lines.isNotEmpty()) {
            Spacer(Modifier.height(Space.section))
            SectionHead("Пищевая ценность", index = "02")
            Spacer(Modifier.height(Space.m))
            Kicker("Одна порция · ${Fmt.grams(vm.yieldValue / (vm.servings.toIntOrNull()?.coerceAtLeast(1) ?: 1))} г")
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Fmt.kcal(vm.perServing.kcal), style = Calora.type.figure, color = c.ink)
                Text(" ккал", style = Calora.type.body, color = c.inkMute, modifier = Modifier.padding(bottom = 6.dp))
            }
            InkRule()
            MacroTriplet(vm.perServing)
            Hairline()
            Text("На 100 г: ${Fmt.kcal(vm.per100.kcal)} ккал · Б ${Fmt.decimal(vm.per100.protein)} · Ж ${Fmt.decimal(vm.per100.fat)} · У ${Fmt.decimal(vm.per100.carbs)}", style = Calora.type.small, color = c.inkSoft, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(Space.section))
        SectionHead("Как готовить · ${vm.steps.count { it.isNotBlank() }}", index = "—", action = "Добавить шаг", onAction = vm::addStep)
        Text("Каждый шаг — отдельным пунктом: что сделать, сколько минут, при какой температуре. Для своих рецептов шаги необязательны, для публикации — нужны.",
            style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        vm.steps.forEachIndexed { i, step ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Text("%02d".format(i + 1), style = Calora.type.labelStrong, color = c.tomato, modifier = Modifier.width(30.dp).padding(top = 14.dp))
                LineField(step, { vm.setStep(i, it) }, "Шаг ${i + 1}", singleLine = false,
                    placeholder = if (i == 0) "Например: отварите рис 15 минут" else "Следующее действие", modifier = Modifier.weight(1f))
                Column {
                    if (i > 0) CaloraIconButton(CaloraIcons.ChevronUp, "Шаг выше", { vm.moveStep(i, -1) }, size = 32.dp, iconSize = 14.dp, tint = c.inkMute)
                    CaloraIconButton(CaloraIcons.Close, "Удалить шаг ${i + 1}", { vm.removeStep(i) }, size = 32.dp, iconSize = 14.dp, tint = c.inkMute)
                }
            }
        }
        TextAction("Добавить шаг", onClick = vm::addStep)
        vm.error?.let {
            Spacer(Modifier.height(Space.l)); ErrorBlock(it)
            if (vm.limit) { Spacer(Modifier.height(8.dp)); CaloraButton("Снять лимит с Premium", { nav.navigate(Routes.PREMIUM) }, Modifier.fillMaxWidth(), tone = ButtonTone.Tomato) }
        }
        if (vm.lines.size == 1) { Spacer(Modifier.height(Space.l)); NoteBlock("Рецепт из одного продукта — возможно, удобнее добавить продукт напрямую.") }
        if (id != null && vm.communityAvailable) {
            androidx.compose.runtime.LaunchedEffect(id) { vm.loadSubmission() }
            Spacer(Modifier.height(Space.section))
            PublishBlock(vm, onPublished = { scope.launch { snackbar.showSnackbar("Рецепт отправлен на модерацию") } })
        }
    }
    if (picker) FoodPickerSheet(onDismiss = { picker = false }, search = vm::search) { vm.add(it); picker = false }
}

/** Status of the recipe in the community catalogue and the action that fits it. */
@Composable
private fun PublishBlock(vm: RecipeEditorViewModel, onPublished: () -> Unit) {
    val c = Calora.colors
    val sub = vm.submission
    SectionHead("Публикация", index = "03")
    Spacer(Modifier.height(Space.m))
    val (status, note) = when (sub?.status) {
        null -> "НЕ ОПУБЛИКОВАН" to "Поделитесь рецептом с другими пользователями Calora. Перед публикацией его проверит модератор: название, состав, вес и шаги приготовления. Кнопка сама сохранит изменения."
        com.calora.app.data.repo.CommunityRecipe.STATUS_PENDING -> "НА МОДЕРАЦИИ" to "Рецепт ждёт проверки. Если вы его измените, нажмите «Отправить на проверку снова» — изменения сохранятся и уйдут на проверку."
        com.calora.app.data.repo.CommunityRecipe.STATUS_APPROVED -> "ОПУБЛИКОВАН" to "Рецепт виден всем в разделе «Рецепты сообщества». Если отправить изменения, до проверки он будет скрыт."
        else -> "ОТКЛОНЁН" to ("Причина: " + sub.rejectReason.ifBlank { "не указана" } + ". Исправьте рецепт, сохраните и отправьте снова.")
    }
    Text(status, style = Calora.type.labelStrong, color = when (sub?.status) {
        com.calora.app.data.repo.CommunityRecipe.STATUS_APPROVED -> c.olive
        com.calora.app.data.repo.CommunityRecipe.STATUS_REJECTED -> c.tomato
        else -> c.inkMute
    })
    Text(note, style = Calora.type.small, color = c.inkSoft, modifier = Modifier.padding(top = 4.dp, bottom = Space.m))
    vm.publishError?.let { ErrorBlock(it); Spacer(Modifier.height(8.dp)) }
    if (!vm.publishChecked) { SkeletonRows(1); return }
    CaloraButton(
        if (sub == null) "Опубликовать в каталоге" else "Отправить на проверку снова",
        { vm.publish(onPublished) }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, loading = vm.publishing,
    )
    if (sub != null) TextAction(if (sub.status == com.calora.app.data.repo.CommunityRecipe.STATUS_APPROVED) "Снять с публикации" else "Отозвать заявку", onClick = vm::withdraw)
}

private fun recipePhotoFile(context: Context): File =
    File(context.filesDir, "recipes").apply { mkdirs() }.let { File(it, "${UUID.randomUUID()}.jpg") }

/** Photo slot for a user recipe: camera (via the system camera app) or gallery; stored in app files. */
@Composable
private fun RecipePhoto(uri: String?, onChange: (String?) -> Unit) {
    val context = LocalContext.current
    val c = Calora.colors
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    var pending by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pending
        if (ok && f != null && f.length() > 0) onChange(Uri.fromFile(f).toString()) else f?.delete()
        pending = null
    }
    fun launchCamera() {
        val f = recipePhotoFile(context); pending = f
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", f))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else scope.launch { snackbar.showSnackbar("Без доступа к камере можно выбрать фото из галереи") }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked: Uri? ->
        if (picked != null) scope.launch {
            val f = withContext(Dispatchers.IO) {
                runCatching {
                    recipePhotoFile(context).also { out -> context.contentResolver.openInputStream(picked)!!.use { i -> out.outputStream().use { i.copyTo(it) } } }
                }.getOrNull()
            }
            if (f == null) snackbar.showSnackbar("Не удалось открыть изображение") else onChange(Uri.fromFile(f).toString())
        }
    }
    val takePhoto = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
        else permission.launch(Manifest.permission.CAMERA)
    }
    val pick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    if (uri != null) {
        com.calora.app.ui.components.WholePhoto(uri, "Фото рецепта", Modifier.fillMaxWidth())
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextAction("Переснять", onClick = takePhoto)
            TextAction("Из галереи", onClick = pick)
            TextAction("Убрать", onClick = { onChange(null) })
        }
    } else {
        Row(
            Modifier.fillMaxWidth().height(120.dp).border(1.dp, c.rule, Corners.plate),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(Triple(CaloraIcons.Camera, "Сфотографировать", takePhoto), Triple(CaloraIcons.Image, "Из галереи", pick)).forEachIndexed { i, (icon, label, action) ->
                if (i > 0) com.calora.app.ui.components.VRule()
                Column(Modifier.weight(1f).fillMaxHeight().clickable(onClick = action), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    androidx.compose.material3.Icon(icon, null, tint = c.ink, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(label.uppercase(), style = Calora.type.label, color = c.ink)
                }
            }
        }
    }
}
