package com.calora.app.ui.profile

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.calora.app.AppContainer
import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.Goal
import com.calora.app.data.db.Sex
import com.calora.app.data.db.UnitSystem
import com.calora.app.data.prefs.Reminder
import com.calora.app.data.prefs.ReminderKey
import com.calora.app.data.repo.BodyData
import com.calora.app.domain.Fmt
import com.calora.app.domain.NutritionCalculator
import com.calora.app.domain.hint
import com.calora.app.domain.short
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.ChoiceRow
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.KeyValue
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.NoteBlock
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.SwitchRow
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import com.calora.app.work.Reminders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// ── Body data & goal ───────────────────────────────────────────────

class BodyViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    var sex by mutableStateOf(Sex.FEMALE); var age by mutableStateOf(""); var height by mutableStateOf("")
    var weight by mutableStateOf(""); var target by mutableStateOf("")
    var activity by mutableStateOf(ActivityLevel.LIGHT); var goal by mutableStateOf(Goal.MAINTAIN)
    var units by mutableStateOf(UnitSystem.METRIC)
    var error by mutableStateOf<String?>(null); var loaded by mutableStateOf(false); var saving by mutableStateOf(false)
    var manualTargets by mutableStateOf(false)

    init {
        viewModelScope.launch {
            units = c.settings.get(userId).units
            c.profiles.get(userId)?.let { p ->
                sex = p.sex; age = p.age.toString(); height = Fmt.grams(p.heightCm); activity = p.activity; goal = p.goal
                val w = c.weights.all(userId).lastOrNull()?.weightKg ?: p.startWeightKg
                weight = Fmt.weight(Units.fromKg(w, units)); target = Fmt.weight(Units.fromKg(p.targetWeightKg, units))
                manualTargets = !p.autoTargets
            }
            loaded = true
        }
    }

    fun body(): BodyData? {
        val w = Fmt.parse(weight)?.let { Units.toKg(it, units) } ?: return null
        return BodyData(sex, age.toIntOrNull() ?: return null, Fmt.parse(height) ?: return null, w,
            if (goal == Goal.MAINTAIN) w else Fmt.parse(target)?.let { Units.toKg(it, units) } ?: return null, activity, goal)
    }

    fun save(recalc: Boolean, onDone: () -> Unit) {
        val b = body() ?: run { error = "Заполните все поля"; return }
        saving = true
        viewModelScope.launch {
            try {
                c.profiles.saveBody(userId, b, keepManualTargets = !recalc)
                val latest = c.weights.all(userId).lastOrNull()
                if (latest == null || abs(latest.weightKg - b.weightKg) > 0.05) c.weights.log(userId, java.time.LocalDate.now(), b.weightKg)
                onDone()
            } catch (e: Exception) { error = e.message } finally { saving = false }
        }
    }
}

@Composable
fun BodyScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "body-$uid") { BodyViewModel(it, uid) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val ws = Units.weightSuffix(vm.units)
    Page("Данные и цель", "Ваши данные", onBack = { nav.popBackStack() },
        lede = "От них зависит дневная норма. Если вы задали нормы вручную, они сохранятся — или пересчитайте их.",
        bottom = {
            CaloraButton("Сохранить и пересчитать нормы", { vm.save(true) { nav.popBackStack(); scope.launch { snackbar.showSnackbar("Нормы пересчитаны") } } }, Modifier.fillMaxWidth(), loading = vm.saving)
            if (vm.manualTargets) {
                Spacer(Modifier.height(8.dp))
                CaloraButton("Сохранить, нормы не трогать", { vm.save(false) { nav.popBackStack() } }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
            }
        }) {
        if (!vm.loaded) return@Page
        Kicker("Пол")
        Hairline()
        Sex.entries.forEach { s -> ChoiceRow(s.title, null, vm.sex == s, { vm.sex = s }) }
        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LineField(vm.age, { vm.age = it.filter(Char::isDigit).take(3) }, "Возраст", suffix = "ЛЕТ", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            LineField(vm.height, { vm.height = it.take(5) }, "Рост", suffix = "СМ", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LineField(vm.weight, { vm.weight = it.take(5) }, "Текущий вес", suffix = ws, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            if (vm.goal != Goal.MAINTAIN) LineField(vm.target, { vm.target = it.take(5) }, "Целевой вес", suffix = ws, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(Space.section))
        SectionHead("Цель", index = "01")
        Goal.entries.forEach { g -> ChoiceRow(g.title, null, vm.goal == g, { vm.goal = g }, trailing = g.short) }
        Spacer(Modifier.height(Space.section))
        SectionHead("Активность", index = "02")
        ActivityLevel.entries.forEach { a -> ChoiceRow(a.title, a.hint, vm.activity == a, { vm.activity = a }, trailing = "×${Fmt.factor(a.factor)}") }
        vm.body()?.let { b ->
            val t = NutritionCalculator.targets(b.sex, b.age, b.heightCm, b.weightKg, b.activity, b.goal)
            Spacer(Modifier.height(Space.xl))
            NoteBlock("Расчётная норма: ${Fmt.kcal(t.kcal)} ккал · Б ${t.protein} / Ж ${t.fat} / У ${t.carbs} г")
        }
        vm.error?.let { Spacer(Modifier.height(Space.l)); ErrorBlock(it) }
    }
}

// ── Manual targets ────────────────────────────────────────────────

class TargetsViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    var kcal by mutableStateOf(""); var protein by mutableStateOf(""); var fat by mutableStateOf(""); var carbs by mutableStateOf("")
    var auto by mutableStateOf(true); var error by mutableStateOf<String?>(null); var loaded by mutableStateOf(false)

    init {
        viewModelScope.launch {
            c.profiles.get(userId)?.let { kcal = "${it.kcalTarget}"; protein = "${it.proteinG}"; fat = "${it.fatG}"; carbs = "${it.carbsG}"; auto = it.autoTargets }
            loaded = true
        }
    }

    val macroKcal get() = (protein.toIntOrNull() ?: 0) * 4 + (fat.toIntOrNull() ?: 0) * 9 + (carbs.toIntOrNull() ?: 0) * 4

    /** Keeps kcal consistent: carbs absorb the difference when kcal changes. */
    fun balanceCarbs() {
        val k = kcal.toIntOrNull() ?: return
        val rest = k - (protein.toIntOrNull() ?: 0) * 4 - (fat.toIntOrNull() ?: 0) * 9
        carbs = (rest / 4.0).roundToInt().coerceAtLeast(0).toString()
    }

    fun save(onDone: () -> Unit) {
        val k = kcal.toIntOrNull(); val p = protein.toIntOrNull(); val f = fat.toIntOrNull(); val cb = carbs.toIntOrNull()
        if (k == null || p == null || f == null || cb == null) { error = "Заполните все поля"; return }
        viewModelScope.launch {
            runCatching { c.profiles.setTargets(userId, k, p, f, cb) }.onSuccess { onDone() }.onFailure { error = it.message }
        }
    }

    fun reset(onDone: () -> Unit) = viewModelScope.launch {
        val w = c.weights.all(userId).lastOrNull()?.weightKg ?: c.profiles.get(userId)?.startWeightKg ?: return@launch
        c.profiles.resetAutoTargets(userId, w); onDone()
    }
}

@Composable
fun TargetsScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "targets-$uid") { TargetsViewModel(it, uid) }
    val c = Calora.colors
    Page("Дневная норма", "Нормы на день", onBack = { nav.popBackStack() },
        lede = if (vm.auto) "Сейчас нормы рассчитываются автоматически и обновляются с каждым взвешиванием." else "Нормы заданы вручную и не меняются при изменении веса.",
        bottom = {
            CaloraButton("Сохранить свои нормы", { vm.save { nav.popBackStack() } }, Modifier.fillMaxWidth())
            if (!vm.auto) { Spacer(Modifier.height(8.dp)); CaloraButton("Вернуть автоматический расчёт", { vm.reset { nav.popBackStack() } }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline) }
        }) {
        if (!vm.loaded) return@Page
        LineField(vm.kcal, { vm.kcal = it.filter(Char::isDigit).take(4) }, "Калории", suffix = "ККАЛ", keyboardType = KeyboardType.Number,
            textStyle = Calora.type.figure)
        TextAction("Подогнать углеводы под калории", onClick = vm::balanceCarbs)
        Spacer(Modifier.height(Space.l))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LineField(vm.protein, { vm.protein = it.filter(Char::isDigit).take(3) }, "Белки", suffix = "Г", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            LineField(vm.fat, { vm.fat = it.filter(Char::isDigit).take(3) }, "Жиры", suffix = "Г", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            LineField(vm.carbs, { vm.carbs = it.filter(Char::isDigit).take(3) }, "Углев.", suffix = "Г", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(Space.xl))
        Hairline()
        KeyValue("Энергия из БЖУ", "${Fmt.kcal(vm.macroKcal)} ккал")
        Hairline()
        val k = vm.kcal.toIntOrNull() ?: 0
        if (k > 0 && abs(vm.macroKcal - k) > k * 0.05) {
            Spacer(Modifier.height(Space.m))
            NoteBlock("БЖУ дают ${Fmt.kcal(vm.macroKcal)} ккал, а цель — ${Fmt.kcal(k)}. Разница больше 5% — проверьте значения.")
        }
        if (k > 0) {
            Spacer(Modifier.height(Space.m))
            Text("Белки ${Fmt.percent((vm.protein.toIntOrNull() ?: 0) * 4.0 / k)} · жиры ${Fmt.percent((vm.fat.toIntOrNull() ?: 0) * 9.0 / k)} · углеводы ${Fmt.percent((vm.carbs.toIntOrNull() ?: 0) * 4.0 / k)} энергии", style = Calora.type.small, color = c.inkMute)
        }
        vm.error?.let { Spacer(Modifier.height(Space.l)); ErrorBlock(it) }
    }
}

// ── Reminders ─────────────────────────────────────────────────────

class RemindersViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    val settings = c.settings.settings(userId)
    fun setEnabled(ctx: android.content.Context, on: Boolean) = viewModelScope.launch {
        c.settings.setNotifications(userId, on); Reminders.schedule(ctx, settings.first())
    }
    fun set(ctx: android.content.Context, key: ReminderKey, r: Reminder) = viewModelScope.launch {
        c.settings.setReminder(userId, key, r); Reminders.schedule(ctx, settings.first())
    }
}

@Composable
fun RemindersScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "rem-$uid") { RemindersViewModel(it, uid) }
    val s by vm.settings.collectAsStateWithLifecycle(com.calora.app.data.prefs.UserSettings())
    val ctx = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.setEnabled(ctx, true) else denied = true }

    Page("Напоминания", "Напоминания", onBack = { nav.popBackStack() }, lede = "Мягкие уведомления в выбранное время. О приёме пищи, который уже записан, мы не напоминаем.") {
        SwitchRow("Уведомления", "Разрешить Calora присылать напоминания", s.notificationsEnabled, { on ->
            if (on && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                perm.launch(Manifest.permission.POST_NOTIFICATIONS)
            else vm.setEnabled(ctx, on)
        })
        if (denied) { Spacer(Modifier.height(Space.m)); ErrorBlock("Уведомления запрещены в настройках Android. Разрешите их для Calora в настройках приложения.") }
        Spacer(Modifier.height(Space.xl))
        SectionHead("Расписание", index = "01")
        listOf(
            Triple(ReminderKey.BREAKFAST, "Завтрак", s.breakfast), Triple(ReminderKey.LUNCH, "Обед", s.lunch),
            Triple(ReminderKey.DINNER, "Ужин", s.dinner), Triple(ReminderKey.WEIGH_IN, "Взвешивание", s.weighIn),
            Triple(ReminderKey.SUMMARY, "Итоги дня", s.summary),
        ).forEach { (key, title, r) -> ReminderRow(title, r, s.notificationsEnabled) { vm.set(ctx, key, it) } }
    }
}

@Composable
private fun ReminderRow(title: String, r: Reminder, enabled: Boolean, onChange: (Reminder) -> Unit) {
    val c = Calora.colors
    val ctx = LocalContext.current
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Calora.type.bodyStrong, color = if (enabled) c.ink else c.inkMute)
                Text("%02d:%02d".format(r.minuteOfDay / 60, r.minuteOfDay % 60), style = Calora.type.figureSmall, color = if (enabled && r.enabled) c.ink else c.inkMute,
                    modifier = Modifier.clickable(enabled = enabled) {
                        TimePickerDialog(ctx, { _, h, m -> onChange(r.copy(minuteOfDay = h * 60 + m)) }, r.minuteOfDay / 60, r.minuteOfDay % 60, true).show()
                    }.padding(vertical = 4.dp))
            }
            Switch(r.enabled, { onChange(r.copy(enabled = it)) }, enabled = enabled, colors = SwitchDefaults.colors(
                checkedThumbColor = c.paper, checkedTrackColor = c.olive, checkedBorderColor = c.olive,
                uncheckedThumbColor = c.inkMute, uncheckedTrackColor = c.sand, uncheckedBorderColor = c.sand,
            ))
        }
        Hairline()
    }
}

// ── Photo analysis: provider, API key, model ─────────────────────

class AiKeyViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    var provider by mutableStateOf(com.calora.app.data.ai.AiProvider.ANTHROPIC); private set
    var key by mutableStateOf("")
    var model by mutableStateOf("")
    var saved by mutableStateOf(false); private set
    var premium by mutableStateOf(false); private set

    init { viewModelScope.launch { val s = c.settings.get(userId); premium = s.premium; load(s.aiProvider) } }

    private suspend fun load(p: com.calora.app.data.ai.AiProvider) {
        provider = p; key = ""
        saved = c.settings.aiKey(userId, p).isNotBlank()
        model = c.settings.aiModel(userId, p)
    }

    fun select(p: com.calora.app.data.ai.AiProvider) = viewModelScope.launch { load(p) }

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        if (key.isNotBlank()) c.settings.setAiKey(userId, provider, key)
        c.settings.setAiModel(userId, provider, model.ifBlank { provider.defaultModel })
        c.settings.setAiProvider(userId, provider)
        onDone()
    }

    fun clear() = viewModelScope.launch { c.settings.setAiKey(userId, provider, ""); saved = false }
}

@Composable
fun AiKeyScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "ai-$uid") { AiKeyViewModel(it, uid) }
    var err by remember { mutableStateOf<String?>(null) }
    val col = Calora.colors
    Page("Анализ фото", "Нейросеть и API-ключ", onBack = { nav.popBackStack() },
        lede = "Фото блюда отправляется выбранной нейросети, она возвращает состав с оценкой массы. Нужен Premium и ваш API-ключ одного из сервисов.",
        bottom = {
            CaloraButton("Сохранить", {
                if (vm.key.isBlank() && !vm.saved) err = "Введите ключ" else vm.save { nav.popBackStack() }
            }, Modifier.fillMaxWidth())
        }) {
        if (!vm.premium) { NoteBlock("Анализ по фото доступен в Premium. Ключ можно сохранить заранее."); Spacer(Modifier.height(Space.l)) }
        Kicker("Сервис")
        Spacer(Modifier.height(6.dp))
        com.calora.app.data.ai.AiProvider.entries.forEach { p ->
            val sel = p == vm.provider
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().clickable { err = null; vm.select(p) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(18.dp).border(2.dp, if (sel) col.tomato else col.inkMute, androidx.compose.foundation.shape.CircleShape).padding(4.dp)
                        .background(if (sel) col.tomato else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text(p.title, style = Calora.type.bodyStrong, color = col.ink)
                    Text(p.subtitle + " · ключ на " + p.keySite, style = Calora.type.small, color = col.inkMute)
                }
            }
            Hairline()
        }
        Spacer(Modifier.height(Space.l))
        LineField(vm.key, { vm.key = it.trim(); err = null }, "API-ключ ${vm.provider.title}", placeholder = if (vm.saved) "•••• сохранён" else vm.provider.keyHint, password = true, error = err)
        Spacer(Modifier.height(Space.m))
        LineField(vm.model, { vm.model = it.trim() }, "Модель", placeholder = vm.provider.defaultModel)
        Text("Должна понимать изображения. По умолчанию: ${vm.provider.defaultModel}", style = Calora.type.small, color = col.inkMute)
        Spacer(Modifier.height(Space.l))
        if (vm.saved) TextAction("Удалить сохранённый ключ", onClick = vm::clear)
        Spacer(Modifier.height(Space.l))
        Text(
            "Ключ хранится только на этом устройстве и не синхронизируется. Фото отправляется выбранному сервису лишь в момент анализа. Результат — оценка: вы всегда проверяете и правите его перед записью.",
            style = Calora.type.small, color = col.inkMute,
        )
    }
}

// ── Health Connect ────────────────────────────────────────────────

@Composable
fun HealthScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val health = (context.applicationContext as com.calora.app.CaloraApp).container.health
    val col = Calora.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var status by remember { mutableStateOf(health.status()) }
    var granted by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(health.isEnabled(uid)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val lastSync by health.lastSync.collectAsStateWithLifecycle()

    fun runSync() = scope.launch {
        busy = true
        message = runCatching { health.sync(uid) }.getOrElse { "Не удалось прочитать данные: ${it.message ?: "ошибка"}" }
        busy = false
    }
    val request = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
    ) { got ->
        granted = got.containsAll(health.permissions)
        if (granted) { health.setEnabled(uid, true); enabled = true; runSync() }
        else message = "Без разрешений Calora не сможет читать шаги, активность и вес"
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { status = health.status(); granted = health.hasPermissions() }

    Page("Health Connect", "Шаги, активность и вес", onBack = { nav.popBackStack() },
        lede = "Подключите Health Connect, и Calora будет сама брать шаги и активные калории из Google Fit, Samsung Health или часов, а вес — с умных весов.") {
        when (status) {
            com.calora.app.data.health.HealthStatus.UNSUPPORTED -> NoteBlock("Health Connect работает на Android 9 и новее.")
            com.calora.app.data.health.HealthStatus.NOT_INSTALLED, com.calora.app.data.health.HealthStatus.UPDATE_REQUIRED -> {
                NoteBlock(if (status == com.calora.app.data.health.HealthStatus.NOT_INSTALLED) "Установите приложение Health Connect из Google Play." else "Обновите Health Connect в Google Play.")
                Spacer(Modifier.height(Space.l))
                CaloraButton("Открыть Google Play", {
                    val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"))
                    runCatching { context.startActivity(i) }
                }, Modifier.fillMaxWidth())
            }
            com.calora.app.data.health.HealthStatus.AVAILABLE -> {
                Text(
                    if (granted && enabled) "ПОДКЛЮЧЕНО" else "НЕ ПОДКЛЮЧЕНО",
                    style = Calora.type.labelStrong, color = if (granted && enabled) col.olive else col.inkMute,
                )
                if (lastSync > 0) Text("Последнее обновление: ${java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("ru")).format(java.util.Date(lastSync))}", style = Calora.type.small, color = col.inkMute)
                Spacer(Modifier.height(Space.l))
                listOf(
                    "Шаги за день — на экране «Сегодня».",
                    "Активные калории заменяют ручной ввод активности и прибавляются к норме.",
                    "Вес с весов добавляется в историю, если за этот день в Calora ещё нет измерения.",
                    "Calora только читает данные и ничего не записывает.",
                ).forEach { Text("— $it", style = Calora.type.body, color = col.ink, modifier = Modifier.padding(vertical = 4.dp)) }
                Spacer(Modifier.height(Space.l))
                message?.let { NoteBlock(it); Spacer(Modifier.height(Space.m)) }
                if (!granted || !enabled) CaloraButton("Подключить", {
                    if (granted) { health.setEnabled(uid, true); enabled = true; runSync() } else request.launch(health.permissions)
                }, Modifier.fillMaxWidth(), tone = ButtonTone.Tomato, loading = busy)
                else {
                    CaloraButton("Обновить сейчас", { runSync() }, Modifier.fillMaxWidth(), loading = busy)
                    Spacer(Modifier.height(8.dp))
                    TextAction("Отключить", onClick = { health.setEnabled(uid, false); enabled = false; message = "Отключено. Разрешения можно отозвать в настройках Health Connect." })
                }
            }
        }
    }
}
