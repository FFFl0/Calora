package com.calora.app.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.Goal
import com.calora.app.data.db.Sex
import com.calora.app.data.repo.BodyData
import com.calora.app.data.repo.ProfileValidation
import com.calora.app.domain.Fmt
import com.calora.app.domain.NutritionCalculator
import com.calora.app.domain.hint
import com.calora.app.domain.short
import com.calora.app.domain.title
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.ChoiceRow
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.FigureWithUnit
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.KeyValue
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.LocalDate

class OnboardingViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    var step by mutableIntStateOf(0)
    var sex by mutableStateOf<Sex?>(null)
    var age by mutableStateOf("")
    var height by mutableStateOf("")
    var weight by mutableStateOf("")
    var goal by mutableStateOf<Goal?>(null)
    var target by mutableStateOf("")
    var activity by mutableStateOf<ActivityLevel?>(null)
    var error by mutableStateOf<String?>(null)
    var saving by mutableStateOf(false)

    val steps = 5

    fun body(): BodyData? {
        val a = age.toIntOrNull() ?: return null
        val h = Fmt.parse(height) ?: return null
        val w = Fmt.parse(weight) ?: return null
        val g = goal ?: return null
        val t = if (g == Goal.MAINTAIN) w else Fmt.parse(target) ?: return null
        return BodyData(sex ?: return null, a, h, w, t, activity ?: return null, g)
    }

    fun next() {
        error = when (step) {
            0 -> when {
                sex == null -> "Выберите пол — он нужен для формулы обмена веществ"
                age.toIntOrNull() !in 14..100 -> "Возраст — от 14 до 100 лет"
                else -> null
            }
            1 -> when {
                Fmt.parse(height)?.let { it in 120.0..230.0 } != true -> "Рост — от 120 до 230 см"
                Fmt.parse(weight)?.let { it in 30.0..300.0 } != true -> "Вес — от 30 до 300 кг"
                else -> null
            }
            2 -> {
                val w = Fmt.parse(weight) ?: 0.0
                val t = Fmt.parse(target)
                when {
                    goal == null -> "Выберите цель"
                    goal == Goal.MAINTAIN -> null
                    t == null || t !in 30.0..300.0 -> "Укажите целевой вес"
                    goal == Goal.LOSE && t >= w -> "Целевой вес должен быть меньше текущего (${Fmt.weight(w)} кг)"
                    goal == Goal.GAIN && t <= w -> "Целевой вес должен быть больше текущего (${Fmt.weight(w)} кг)"
                    else -> null
                }
            }
            3 -> if (activity == null) "Выберите уровень активности" else null
            else -> null
        }
        if (error == null && step < steps - 1) step++
    }

    fun back() { error = null; if (step > 0) step-- }

    fun finish() {
        val b = body() ?: return
        ProfileValidation.validate(b)?.let { error = it; return }
        saving = true
        viewModelScope.launch {
            try {
                c.profiles.saveBody(userId, b, keepManualTargets = false)
                c.weights.log(userId, LocalDate.now(), b.weightKg)
            } catch (e: Exception) {
                error = e.message ?: "Не удалось сохранить профиль"
            } finally { saving = false }
        }
    }

    fun signOut() = viewModelScope.launch { c.auth.signOut() }
}

@Composable
fun OnboardingScreen() {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "onb-$uid") { OnboardingViewModel(it, uid) }
    val c = Calora.colors
    BackHandler(enabled = vm.step > 0) { vm.back() }

    Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding().imePadding()) {
        Measure {
            Column(Modifier.padding(horizontal = Space.gutter)) {
                Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Kicker("Профиль", index = "%02d".format(vm.step + 1))
                    Spacer(Modifier.weight(1f))
                    Text("${vm.step + 1} / ${vm.steps}", style = Calora.type.labelStrong, color = c.ink)
                }
                // segmented progress rule
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(vm.steps) { i ->
                        Box(Modifier.weight(1f).height(if (i <= vm.step) 2.dp else 1.dp).background(if (i <= vm.step) c.ink else c.rule))
                    }
                }
            }
        }
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                vm.step,
                transitionSpec = { (slideInHorizontally { it / 8 } + fadeIn()) togetherWith fadeOut() },
                label = "step",
            ) { s ->
                Measure {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter, vertical = Space.xl)) {
                        when (s) {
                            0 -> StepAbout(vm)
                            1 -> StepBody(vm)
                            2 -> StepGoal(vm)
                            3 -> StepActivity(vm)
                            else -> StepResult(vm)
                        }
                        vm.error?.let { Spacer(Modifier.height(Space.l)); ErrorBlock(it) }
                    }
                }
            }
        }
        Hairline()
        Measure {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.gutter, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (vm.step > 0) {
                    CaloraButton("Назад", vm::back, tone = ButtonTone.Outline)
                    Spacer(Modifier.width(10.dp))
                } else {
                    TextAction("Выйти", onClick = { vm.signOut() })
                    Spacer(Modifier.width(10.dp))
                }
                if (vm.step < vm.steps - 1) CaloraButton("Далее", vm::next, Modifier.weight(1f))
                else CaloraButton("Начать дневник", vm::finish, Modifier.weight(1f), tone = ButtonTone.Tomato, loading = vm.saving)
            }
        }
    }
}

@Composable
private fun Headline(title: String, lede: String) {
    Text(title, style = Calora.type.display, color = Calora.colors.ink)
    Spacer(Modifier.height(8.dp))
    Text(lede, style = Calora.type.body, color = Calora.colors.inkSoft)
    Spacer(Modifier.height(Space.xl))
}

@Composable
private fun StepAbout(vm: OnboardingViewModel) {
    Headline("Расскажите о себе", "Эти данные нужны для расчёта базового обмена по формуле Миффлина — Сан Жеора.")
    Kicker("Пол")
    Spacer(Modifier.height(4.dp))
    Hairline()
    Sex.entries.forEach { s -> ChoiceRow(s.title, null, vm.sex == s, { vm.sex = s }) }
    Spacer(Modifier.height(Space.xl))
    LineField(vm.age, { vm.age = it.filter(Char::isDigit).take(3) }, "Возраст", suffix = "ЛЕТ", keyboardType = KeyboardType.Number, imeAction = ImeAction.Done, onIme = vm::next)
}

@Composable
private fun StepBody(vm: OnboardingViewModel) {
    Headline("Рост и вес", "Вес можно будет обновлять в разделе «Вес» — цели пересчитаются автоматически.")
    LineField(vm.height, { vm.height = it.take(5) }, "Рост", suffix = "СМ", keyboardType = KeyboardType.Decimal)
    Spacer(Modifier.height(Space.xl))
    LineField(vm.weight, { vm.weight = it.take(5) }, "Текущий вес", suffix = "КГ", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done, onIme = vm::next)
    val h = Fmt.parse(vm.height); val w = Fmt.parse(vm.weight)
    if (h != null && w != null && h in 120.0..230.0 && w in 30.0..300.0) {
        Spacer(Modifier.height(Space.xl))
        Hairline()
        KeyValue("Индекс массы тела", Fmt.decimal(NutritionCalculator.bmi(h, w)))
    }
}

@Composable
private fun StepGoal(vm: OnboardingViewModel) {
    Headline("Ваша цель", "Мы не предлагаем экстремальный дефицит: максимум −20% от расхода энергии.")
    Hairline()
    Goal.entries.forEach { g -> ChoiceRow(g.title, null, vm.goal == g, { vm.goal = g }, trailing = g.short) }
    if (vm.goal != null && vm.goal != Goal.MAINTAIN) {
        Spacer(Modifier.height(Space.xl))
        LineField(vm.target, { vm.target = it.take(5) }, "Целевой вес", suffix = "КГ", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done, onIme = vm::next)
    }
}

@Composable
private fun StepActivity(vm: OnboardingViewModel) {
    Headline("Активность", "Обычный день, без учёта отдельных тренировок — их можно добавлять в дневник.")
    Hairline()
    ActivityLevel.entries.forEach { a -> ChoiceRow(a.title, a.hint, vm.activity == a, { vm.activity = a }, trailing = "×${Fmt.factor(a.factor)}") }
}

@Composable
private fun StepResult(vm: OnboardingViewModel) {
    val b = vm.body() ?: return
    val c = Calora.colors
    val bmr = NutritionCalculator.bmr(b.sex, b.age, b.heightCm, b.weightKg)
    val tdee = bmr * b.activity.factor
    val t = NutritionCalculator.targets(b.sex, b.age, b.heightCm, b.weightKg, b.activity, b.goal)
    Kicker("Ваша дневная норма")
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(Fmt.kcal(t.kcal), style = Calora.type.hero, color = c.ink)
        Spacer(Modifier.width(8.dp))
        Text("ККАЛ", style = Calora.type.labelStrong, color = c.inkMute, modifier = Modifier.padding(bottom = 14.dp))
    }
    Spacer(Modifier.height(Space.l))
    InkRule()
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        listOf("Белки" to t.protein, "Жиры" to t.fat, "Углеводы" to t.carbs).forEach { (n, v) ->
            Column(Modifier.weight(1f)) {
                Kicker(n)
                FigureWithUnit("$v", "г", style = Calora.type.figure.copy(fontSize = Calora.type.figure.fontSize * 0.7f))
            }
        }
    }
    Hairline()
    Spacer(Modifier.height(Space.xl))
    Kicker("Как мы считали", index = "Σ")
    Spacer(Modifier.height(6.dp))
    KeyValue("Базовый обмен (BMR)", "${Fmt.kcal(bmr)} ккал")
    Hairline()
    KeyValue("× активность ${Fmt.factor(b.activity.factor)}", "${Fmt.kcal(tdee)} ккал")
    Hairline()
    KeyValue("Цель: ${b.goal.title.lowercase()}", "${Fmt.kcal(t.kcal)} ккал")
    Hairline()
    Spacer(Modifier.height(Space.l))
    Text("Нормы можно изменить вручную в профиле в любой момент.", style = Calora.type.small, color = c.inkMute)

    // A short tour of the three ways to log food.
    Spacer(Modifier.height(Space.section))
    Kicker("Как записывать еду", index = "→")
    Spacer(Modifier.height(6.dp))
    listOf(
        Triple(CaloraIcons.Search, "Поиск", "Введите «гречка» или «борщ». Вес можно указать в граммах, штуках или ложках."),
        Triple(CaloraIcons.Barcode, "Штрихкод", "Наведите камеру на упаковку, и продукт найдётся сам."),
        Triple(CaloraIcons.Camera, "Фото тарелки", "Снимите блюдо сверху, и нейросеть оценит состав и вес (Premium)."),
    ).forEach { (icon, title, text) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
            androidx.compose.material3.Icon(icon, null, tint = c.tomato, modifier = Modifier.padding(top = 2.dp).width(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Calora.type.bodyStrong, color = c.ink)
                Text(text, style = Calora.type.small, color = c.inkSoft)
            }
        }
        Hairline()
    }
}
