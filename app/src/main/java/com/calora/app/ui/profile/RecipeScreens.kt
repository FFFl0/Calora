package com.calora.app.ui.profile

import androidx.compose.foundation.background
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
import kotlinx.coroutines.launch
import java.time.LocalDate

class RecipesViewModel(c: AppContainer, userId: String) : ViewModel() {
    val state = combine(c.recipes.observeAll(userId), c.settings.settings(userId)) { r, s -> r to s.premium }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun RecipesScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "recipes-$uid") { RecipesViewModel(it, uid) }
    val st by vm.state.collectAsStateWithLifecycle()
    Page("Рецепты", "Мои рецепты", onBack = { nav.popBackStack() },
        lede = "Соберите блюдо из ингредиентов один раз — и добавляйте его в дневник порциями.",
        bottom = { CaloraButton("Новый рецепт", { nav.navigate(Routes.recipe(null)) }, Modifier.fillMaxWidth(), icon = CaloraIcons.Plus) }) {
        val (list, premium) = st ?: run { SkeletonRows(3); return@Page }
        if (!premium) {
            Text("ИСПОЛЬЗОВАНО ${list.size} ИЗ ${RecipeRepository.FREE_LIMIT}", style = Calora.type.label, color = Calora.colors.inkMute)
            Spacer(Modifier.height(Space.m))
        }
        if (list.isEmpty()) EmptyState("Рецептов нет", "Например: «Плов как у мамы» — ингредиенты, вес готового блюда и число порций.", icon = CaloraIcons.Recipe)
        else {
            Hairline(color = Calora.colors.ink)
            list.forEach { r -> RecipeRow(r) { nav.navigate(Routes.recipe(r.id)) } }
        }
    }
}

@Composable
private fun RecipeRow(r: RecipeEntity, onClick: () -> Unit) {
    ListRow(onClick = onClick) {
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
    var instructions by mutableStateOf("")
    val lines = mutableStateListOf<DraftLine>()
    var error by mutableStateOf<String?>(null); var limit by mutableStateOf(false); var saving by mutableStateOf(false)
    var foodId by mutableStateOf<String?>(null); private set

    init {
        if (id != null) viewModelScope.launch {
            c.recipes.load(id)?.let { (r, ing) ->
                name = r.name; servings = "${r.servings}"; yieldG = Fmt.grams(r.yieldG); instructions = r.instructions; foodId = r.foodId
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

    fun save(onDone: (String) -> Unit) {
        if (lines.any { (Fmt.parse(it.grams) ?: 0.0) <= 0 }) { error = "Укажите вес каждого ингредиента"; return }
        saving = true
        viewModelScope.launch {
            try {
                val premium = c.settings.get(userId).premium
                val r = c.recipes.save(userId, id, name, lines.map { it.food.copy(grams = Fmt.parse(it.grams)!!) }, Fmt.parse(yieldG), servings.toIntOrNull() ?: 0, instructions, premium)
                onDone(r.foodId)
            } catch (e: RecipeLimitReached) { limit = true; error = e.message }
            catch (e: Exception) { error = e.message } finally { saving = false }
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
        LineField(vm.instructions, { vm.instructions = it.take(2000) }, "Как готовить — необязательно", singleLine = false, placeholder = "Шаги, время, температура")
        vm.error?.let {
            Spacer(Modifier.height(Space.l)); ErrorBlock(it)
            if (vm.limit) { Spacer(Modifier.height(8.dp)); CaloraButton("Снять лимит с Premium", { nav.navigate(Routes.PREMIUM) }, Modifier.fillMaxWidth(), tone = ButtonTone.Tomato) }
        }
        if (vm.lines.size == 1) { Spacer(Modifier.height(Space.l)); NoteBlock("Рецепт из одного продукта — возможно, удобнее добавить продукт напрямую.") }
    }
    if (picker) FoodPickerSheet(onDismiss = { picker = false }, search = vm::search) { vm.add(it); picker = false }
}
