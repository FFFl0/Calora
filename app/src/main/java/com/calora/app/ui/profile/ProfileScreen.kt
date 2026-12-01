package com.calora.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.calora.app.AppContainer
import com.calora.app.BuildConfig
import com.calora.app.data.db.UnitSystem
import com.calora.app.data.repo.SyncState
import com.calora.app.domain.Fmt
import com.calora.app.domain.title
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.Avatar
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.RuledTabs
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.SwitchRow
import com.calora.app.ui.components.VRule
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.nav.Routes
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import com.calora.app.ui.theme.ThemeMode
import com.calora.app.work.Reminders
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileViewModel(val c: AppContainer, val userId: String) : ViewModel() {
    val state = combine(
        c.auth.observeUser(userId), c.profiles.observe(userId), c.settings.settings(userId), c.weights.observe(userId), c.sync.state,
    ) { u, p, s, w, sync -> ProfileUi(u?.displayName ?: "", u?.email ?: "", u?.cloudLinked == true, p, s, w.lastOrNull()?.weightKg, sync) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setUnits(u: UnitSystem) = viewModelScope.launch { c.settings.setUnits(userId, u) }
    fun setTheme(t: ThemeMode) = viewModelScope.launch { c.settings.setTheme(userId, t) }
    fun sync() = viewModelScope.launch { c.sync.sync(userId) }
    fun signOut(ctx: android.content.Context) = viewModelScope.launch { Reminders.cancelAll(ctx); c.auth.signOut() }

    var deleting by mutableStateOf(false); private set
    fun deleteAccount(ctx: android.content.Context, onError: (String) -> Unit) = viewModelScope.launch {
        deleting = true
        try {
            c.community.deleteMyPhotos(userId)
            Reminders.cancelAll(ctx)
            c.auth.deleteAccount(userId)
        } catch (e: Exception) { onError(e.message ?: "Не удалось удалить аккаунт") }
        finally { deleting = false }
    }
    fun setDevPremium(on: Boolean) = viewModelScope.launch { c.premium.setDeveloperAccess(on) }
    suspend fun exportCsv(uri: Uri) = c.export.exportCsv(userId, uri)
}

data class ProfileUi(
    val name: String, val email: String, val cloud: Boolean,
    val profile: com.calora.app.data.db.ProfileEntity?, val settings: com.calora.app.data.prefs.UserSettings,
    val weight: Double?, val sync: SyncState,
)

@Composable
fun ProfileScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "profile-$uid") { ProfileViewModel(it, uid) }
    val ui by vm.state.collectAsStateWithLifecycle()
    val c = Calora.colors
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var legalDoc by remember { mutableStateOf<com.calora.app.ui.components.LegalDoc?>(null) }
    legalDoc?.let { d -> com.calora.app.ui.components.LegalSheet(d) { legalDoc = null } }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            exporting = true
            runCatching { vm.exportCsv(uri) }
                .onSuccess { snackbar.showSnackbar("Экспортировано строк: $it") }
                .onFailure { snackbar.showSnackbar("Не удалось экспортировать данные") }
            exporting = false
        }
    }
    val s = ui ?: return
    val p = s.profile

    Measure {
        Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Kicker("Профиль", color = c.ink)
                Spacer(Modifier.weight(1f))
                if (s.settings.premium) Kicker("Premium", color = c.tomato)
            }
            InkRule()
            Row(Modifier.fillMaxWidth().padding(vertical = Space.xl), verticalAlignment = Alignment.CenterVertically) {
                Avatar(s.name, size = 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = Calora.type.display, color = c.ink)
                    Text(s.email, style = Calora.type.small, color = c.inkMute)
                }
            }
            // Body summary in a ruled strip
            Hairline(color = c.ink)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 12.dp)) {
                val units = s.settings.units
                Cell("Возраст", p?.age?.toString() ?: "—", Modifier.weight(1f))
                VRule()
                Cell("Рост", p?.heightCm?.let { Units.height(it, units) } ?: "—", Modifier.weight(1f).padding(start = 10.dp))
                VRule()
                Cell("Вес", s.weight?.let { Units.weight(it, units) } ?: "—", Modifier.weight(1f).padding(start = 10.dp))
                VRule()
                Cell("Цель", p?.targetWeightKg?.let { Units.weight(it, units) } ?: "—", Modifier.weight(1f).padding(start = 10.dp))
            }
            Hairline()

            Spacer(Modifier.height(Space.section))
            SectionHead("Цели и нормы", index = "01")
            NavRow(CaloraIcons.Profile, "Данные и цель", p?.let { "${it.goal.title} · ${it.activity.title.lowercase()} активность" }) { nav.navigate(Routes.BODY) }
            NavRow(CaloraIcons.Flame, "Дневная норма", p?.let { "${Fmt.kcal(it.kcalTarget)} ккал · Б ${it.proteinG} / Ж ${it.fatG} / У ${it.carbsG} г" + if (!it.autoTargets) " · вручную" else "" }) { nav.navigate(Routes.TARGETS) }
            NavRow(CaloraIcons.Weight, "Вес и прогресс", "История, график, достижения") { nav.navigate(Routes.WEIGHT) }
            NavRow(CaloraIcons.Flame, "Health Connect", "Шаги, активные калории и вес из Google Fit, Samsung Health, часов") { nav.navigate(Routes.HEALTH) }

            Spacer(Modifier.height(Space.section))
            SectionHead("Мои блюда", index = "02")
            NavRow(CaloraIcons.Recipe, "Рецепты", if (s.settings.premium) "Без ограничений" else "До 3 рецептов в бесплатной версии") { nav.navigate(Routes.RECIPES) }
            NavRow(CaloraIcons.Manual, "Мои продукты", "Добавленные вручную и по штрихкоду") { nav.navigate(Routes.MY_FOODS) }

            Spacer(Modifier.height(Space.section))
            SectionHead("Настройки", index = "03")
            Spacer(Modifier.height(Space.s))
            Kicker("Единицы веса и роста")
            RuledTabs(UnitSystem.entries, s.settings.units, vm::setUnits, { if (it == UnitSystem.METRIC) "кг · см" else "lb · ft" })
            Text("Продукты всегда считаются в граммах — так указаны значения на этикетках.", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(Space.l))
            Kicker("Оформление")
            RuledTabs(ThemeMode.entries, s.settings.theme, vm::setTheme, { when (it) { ThemeMode.SYSTEM -> "Как в системе"; ThemeMode.LIGHT -> "Светлое"; ThemeMode.DARK -> "Тёмное" } })
            Spacer(Modifier.height(Space.m))
            NavRow(CaloraIcons.Bell, "Напоминания и уведомления", if (s.settings.notificationsEnabled) "Включены" else "Выключены") { nav.navigate(Routes.REMINDERS) }
            NavRow(CaloraIcons.Sparkle, "Анализ фото", if (s.settings.aiApiKey.isBlank()) "${s.settings.aiProvider.title} · ключ не задан" else "${s.settings.aiProvider.title} · ключ сохранён") { nav.navigate(Routes.AI_KEY) }

            Spacer(Modifier.height(Space.section))
            SectionHead("Данные", index = "04")
            SyncRow(s) { vm.sync() }
            NavRow(CaloraIcons.Export, "Экспорт данных (CSV)", if (exporting) "Готовим файл…" else "Дневник и вес одним файлом") {
                csv.launch("calora-export-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.csv")
            }

            Spacer(Modifier.height(Space.section))
            SectionHead("Подписка", index = "05")
            NavRow(CaloraIcons.Premium, if (s.settings.premium) "Calora Premium активна" else "Calora Premium", if (s.settings.premium) "Спасибо, что поддерживаете проект" else "Анализ фото, отчёты, рецепты без лимита") { nav.navigate(Routes.PREMIUM) }
            if (BuildConfig.DEBUG) {
                SwitchRow("Тестовый Premium (debug)", "Только в отладочной сборке, 7 дней", s.settings.premium && s.settings.premiumUntil > 0, vm::setDevPremium)
            }

            Spacer(Modifier.height(Space.section))
            SectionHead("Документы", index = "06")
            NavRow(CaloraIcons.Manual, "Политика конфиденциальности", "Какие данные мы храним и зачем") { legalDoc = com.calora.app.ui.components.LegalDoc.PRIVACY }
            NavRow(CaloraIcons.Manual, "Согласие на обработку данных", "Включая сведения о здоровье") { legalDoc = com.calora.app.ui.components.LegalDoc.CONSENT }

            Spacer(Modifier.height(Space.section))
            CaloraButton("Выйти из аккаунта", { vm.signOut(context) }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, icon = CaloraIcons.Logout)
            Spacer(Modifier.height(Space.m))
            if (!confirmDelete) com.calora.app.ui.components.TextAction("Удалить аккаунт и все данные", color = c.tomato, onClick = { confirmDelete = true })
            else Column(Modifier.fillMaxWidth().background(c.sand, com.calora.app.ui.theme.Corners.control).padding(14.dp)) {
                Text("Удалить аккаунт навсегда?", style = Calora.type.bodyStrong, color = c.ink)
                Text(
                    "Будут удалены дневник, вес, вода, рецепты, наборы и опубликованные рецепты — на этом телефоне" +
                        (if (s.cloud) " и на сервере" else "") + ". Восстановить нельзя. Подписку отмените отдельно в Google Play или RuStore.",
                    style = Calora.type.small, color = c.inkSoft, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CaloraButton("Отмена", { confirmDelete = false }, Modifier.weight(1f), tone = ButtonTone.Outline)
                    CaloraButton("Удалить", {
                        vm.deleteAccount(context) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                    }, Modifier.weight(1f), tone = ButtonTone.Tomato, loading = vm.deleting)
                }
            }
            Spacer(Modifier.height(Space.m))
            Text("Calora ${BuildConfig.VERSION_NAME} · база продуктов: справочник Calora и Open Food Facts (ODbL)", style = Calora.type.small, color = c.inkMute)
            Spacer(Modifier.height(Space.section))
        }
    }
}

@Composable
private fun Cell(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Kicker(label)
        Text(value, style = Calora.type.figureSmall, color = Calora.colors.ink, maxLines = 1)
    }
}

@Composable
fun NavRow(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    val c = Calora.colors
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Calora.type.bodyStrong, color = c.ink)
                if (sub != null) Text(sub, style = Calora.type.small, color = c.inkMute)
            }
            Icon(CaloraIcons.ChevronRight, null, tint = c.inkMute, modifier = Modifier.size(18.dp))
        }
        Hairline()
    }
}

@Composable
private fun SyncRow(s: ProfileUi, onSync: () -> Unit) {
    val (title, sub) = when {
        s.sync is SyncState.Unavailable && !s.cloud -> "Синхронизация" to "Только на устройстве: облако не подключено"
        s.sync is SyncState.Running -> "Синхронизация" to "Идёт обмен данными…"
        s.sync is SyncState.Failed -> "Синхронизация" to (s.sync as SyncState.Failed).message
        else -> {
            val t = (s.sync as? SyncState.Done)?.at ?: s.settings.lastSyncAt
            "Синхронизировать" to if (t > 0) "Последняя: ${SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("ru")).format(Date(t))}" else "Ещё не выполнялась"
        }
    }
    NavRow(CaloraIcons.Sync, title, sub, onSync)
}

/** Body-measure units. Food quantities always stay metric. */
object Units {
    private const val LB = 2.2046226218
    fun weight(kg: Double, u: UnitSystem) = if (u == UnitSystem.METRIC) "${Fmt.weight(kg)} кг" else "${Fmt.weight(kg * LB)} lb"
    fun height(cm: Double, u: UnitSystem): String {
        if (u == UnitSystem.METRIC) return "${Fmt.grams(cm)} см"
        val inches = cm / 2.54
        return "${(inches / 12).toInt()}′${Math.round(inches % 12)}″"
    }
    fun toKg(v: Double, u: UnitSystem) = if (u == UnitSystem.METRIC) v else v / LB
    fun fromKg(kg: Double, u: UnitSystem) = if (u == UnitSystem.METRIC) kg else kg * LB
    fun weightSuffix(u: UnitSystem) = if (u == UnitSystem.METRIC) "КГ" else "LB"
}

