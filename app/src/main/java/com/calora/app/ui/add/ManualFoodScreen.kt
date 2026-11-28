package com.calora.app.ui.add

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.calora.app.AppContainer
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.Meal
import com.calora.app.domain.Fmt
import com.calora.app.domain.NutritionCalculator
import com.calora.app.domain.mealFor
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.NoteBlock
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

class ManualFoodViewModel(private val c: AppContainer, private val userId: String, private val date: LocalDate, meal: Meal?, initialBarcode: String?, private val foodId: String?) : ViewModel() {
    var name by mutableStateOf(""); var brand by mutableStateOf("")
    var kcal by mutableStateOf(""); var protein by mutableStateOf(""); var fat by mutableStateOf(""); var carbs by mutableStateOf("")
    var serving by mutableStateOf("100"); var barcode by mutableStateOf(initialBarcode.orEmpty())
    var grams by mutableStateOf(""); var meal by mutableStateOf(meal ?: mealFor())
    var errors by mutableStateOf<Map<String, String>>(emptyMap())
    var error by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)
    val editing = foodId != null

    init {
        if (foodId != null) viewModelScope.launch {
            c.foods.byId(foodId)?.let { f ->
                name = f.name; brand = f.brand; kcal = Fmt.decimal(f.kcal100); protein = Fmt.decimal(f.protein100)
                fat = Fmt.decimal(f.fat100); carbs = Fmt.decimal(f.carbs100); serving = Fmt.grams(f.servingG); barcode = f.barcode.orEmpty()
            }
        }
    }

    /** Label energy vs. Atwater energy from macros — flags typos like 25 instead of 2,5. */
    val atwaterWarning: String? get() {
        val k = Fmt.parse(kcal) ?: return null
        val p = Fmt.parse(protein) ?: return null; val f = Fmt.parse(fat) ?: return null; val cb = Fmt.parse(carbs) ?: return null
        val calc = NutritionCalculator.atwater(p, f, cb)
        return if (k > 20 && abs(calc - k) / k > 0.25) "По БЖУ получается ≈${Fmt.kcal(calc)} ккал, а указано ${Fmt.kcal(k)}. Проверьте значения с этикетки." else null
    }

    private fun validate(addNow: Boolean): Boolean {
        val e = mutableMapOf<String, String>()
        if (name.isBlank()) e["name"] = "Назовите продукт"
        fun num(key: String, v: String, max: Double) { val d = Fmt.parse(v); if (d == null || d < 0 || d > max) e[key] = "0–${Fmt.kcal(max)}" }
        num("kcal", kcal, 900.0); num("protein", protein, 100.0); num("fat", fat, 100.0); num("carbs", carbs, 100.0)
        val sum = listOf(protein, fat, carbs).sumOf { Fmt.parse(it) ?: 0.0 }
        if (sum > 100.5) e["carbs"] = "Б+Ж+У не может быть больше 100 г на 100 г"
        val s = Fmt.parse(serving); if (s == null || s !in 1.0..2000.0) e["serving"] = "1–2000 г"
        if (barcode.isNotBlank() && !barcode.all(Char::isDigit)) e["barcode"] = "Только цифры"
        if (addNow) { val g = Fmt.parse(grams); if (g == null || g !in 1.0..5000.0) e["grams"] = "1–5000 г" }
        errors = e
        return e.isEmpty()
    }

    fun save(addNow: Boolean, onDone: (FoodEntity) -> Unit) {
        if (!validate(addNow)) return
        saving = true
        viewModelScope.launch {
            try {
                val f = c.foods.createCustom(
                    userId, name, brand, Fmt.parse(kcal)!!, Fmt.parse(protein)!!, Fmt.parse(fat)!!, Fmt.parse(carbs)!!,
                    Fmt.parse(serving)!!, barcode, foodId,
                )
                if (addNow) c.diary.add(userId, date, meal, f, Fmt.parse(grams)!!)
                onDone(f)
            } catch (ex: Exception) { error = ex.message ?: "Не удалось сохранить" } finally { saving = false }
        }
    }
}

@Composable
fun ManualFoodScreen(nav: NavHostController, date: LocalDate, meal: Meal?, barcode: String?, foodId: String?) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "manual-$foodId-$barcode") { ManualFoodViewModel(it, uid, date, meal, barcode, foodId) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    Page(
        kicker = if (vm.editing) "Редактирование" else "Вручную",
        title = if (vm.editing) "Мой продукт" else "Новый продукт",
        lede = if (vm.editing) null else "Перепишите значения с этикетки — на 100 г продукта. Продукт сохранится в «Мои» и будет находиться поиском.",
        onBack = { nav.popBackStack() },
        bottom = {
            if (!vm.editing) {
                CaloraButton("Сохранить и добавить в «${vm.meal.title}»", {
                    vm.save(true) { f -> nav.popBackStack(); scope.launch { snackbar.showSnackbar("${f.name} добавлен") } }
                }, Modifier.fillMaxWidth(), tone = ButtonTone.Tomato, loading = vm.saving)
                Spacer(Modifier.height(8.dp))
            }
            CaloraButton(if (vm.editing) "Сохранить изменения" else "Только сохранить", {
                vm.save(false) { f -> nav.popBackStack(); scope.launch { snackbar.showSnackbar("«${f.name}» сохранён в «Мои продукты»") } }
            }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, loading = vm.saving && vm.editing)
        },
    ) {
        val e = vm.errors
        LineField(vm.name, { vm.name = it.take(80) }, "Название", placeholder = "Йогурт клубничный", error = e["name"])
        Spacer(Modifier.height(Space.xl))
        LineField(vm.brand, { vm.brand = it.take(60) }, "Бренд — необязательно", placeholder = "Простоквашино")
        Spacer(Modifier.height(Space.section))
        Kicker("На 100 г", index = "01", color = Calora.colors.ink)
        Spacer(Modifier.height(Space.l))
        LineField(vm.kcal, { vm.kcal = it.take(6) }, "Энергия", suffix = "ККАЛ", keyboardType = KeyboardType.Decimal, error = e["kcal"])
        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LineField(vm.protein, { vm.protein = it.take(5) }, "Белки", suffix = "Г", keyboardType = KeyboardType.Decimal, error = e["protein"], modifier = Modifier.weight(1f))
            LineField(vm.fat, { vm.fat = it.take(5) }, "Жиры", suffix = "Г", keyboardType = KeyboardType.Decimal, error = e["fat"], modifier = Modifier.weight(1f))
            LineField(vm.carbs, { vm.carbs = it.take(5) }, "Углев.", suffix = "Г", keyboardType = KeyboardType.Decimal, error = e["carbs"], modifier = Modifier.weight(1f))
        }
        vm.atwaterWarning?.let { Spacer(Modifier.height(Space.l)); NoteBlock(it) }
        Spacer(Modifier.height(Space.section))
        Kicker("Порция и штрихкод", index = "02", color = Calora.colors.ink)
        Spacer(Modifier.height(Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LineField(vm.serving, { vm.serving = it.take(5) }, "Обычная порция", suffix = "Г", keyboardType = KeyboardType.Decimal, error = e["serving"], modifier = Modifier.weight(1f))
            LineField(vm.barcode, { vm.barcode = it.filter(Char::isDigit).take(14) }, "Штрихкод", keyboardType = KeyboardType.Number, error = e["barcode"], modifier = Modifier.weight(1.3f))
        }
        if (!vm.editing) {
            Spacer(Modifier.height(Space.section))
            Kicker("Съедено сейчас", index = "03", color = Calora.colors.ink)
            Spacer(Modifier.height(Space.l))
            RuledTabs(Meal.entries, vm.meal, { vm.meal = it }, { it.title })
            Spacer(Modifier.height(Space.l))
            LineField(vm.grams, { vm.grams = it.take(6) }, "Вес", suffix = "Г", keyboardType = KeyboardType.Decimal, error = e["grams"], placeholder = vm.serving)
        }
        vm.error?.let { Spacer(Modifier.height(Space.l)); ErrorBlock(it) }
    }
}

class MyFoodsViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    val foods = c.foods.observeCustom(userId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun delete(f: FoodEntity) = viewModelScope.launch { c.foods.deleteCustom(f) }
    fun restore(f: FoodEntity) = viewModelScope.launch { c.foods.createCustom(userId, f.name, f.brand, f.kcal100, f.protein100, f.fat100, f.carbs100, f.servingG, f.barcode, f.id) }
}

@Composable
fun MyFoodsScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "myfoods-$uid") { MyFoodsViewModel(it, uid) }
    val foods by vm.foods.collectAsState()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    Page("Мои продукты", "Мои продукты", onBack = { nav.popBackStack() }, lede = "Продукты, которые вы добавили вручную или по штрихкоду.",
        bottom = { CaloraButton("Новый продукт", { nav.navigate(Routes.manual(LocalDate.now(), null)) }, Modifier.fillMaxWidth(), icon = CaloraIcons.Plus) }) {
        val list = foods
        when {
            list == null -> com.calora.app.ui.components.SkeletonRows(3)
            list.isEmpty() -> EmptyState("Список пуст", "Добавьте продукт по этикетке — он появится в поиске.", icon = CaloraIcons.Manual)
            else -> list.forEach { f ->
                Box(Modifier.padding(horizontal = 0.dp)) {
                    Column {
                        com.calora.app.ui.components.ListRow(onClick = { nav.navigate(Routes.manual(LocalDate.now(), null, foodId = f.id)) }) {
                            Column(Modifier.weight(1f)) {
                                Text(f.name, style = Calora.type.bodyStrong, color = Calora.colors.ink)
                                Text("${Fmt.kcal(f.kcal100)} ккал · Б ${Fmt.decimal(f.protein100)} · Ж ${Fmt.decimal(f.fat100)} · У ${Fmt.decimal(f.carbs100)}", style = Calora.type.small, color = Calora.colors.inkMute)
                            }
                            com.calora.app.ui.components.CaloraIconButton(CaloraIcons.Trash, "Удалить ${f.name}", {
                                vm.delete(f)
                                scope.launch { if (snackbar.showSnackbar("«${f.name}» удалён", actionLabel = "Вернуть") == SnackbarResult.ActionPerformed) vm.restore(f) }
                            })
                        }
                    }
                }
            }
        }
    }
}

