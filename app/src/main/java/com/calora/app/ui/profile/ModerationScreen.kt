package com.calora.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.calora.app.AppContainer
import com.calora.app.data.repo.CommunityRecipe
import com.calora.app.domain.Fmt
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.EmptyState
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.SectionHead
import com.calora.app.ui.components.SkeletonRows
import com.calora.app.ui.components.WholePhoto
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.launch

class ModerationViewModel(private val c: AppContainer, private val userId: String) : ViewModel() {
    val queue = mutableStateListOf<CommunityRecipe>()
    val published = mutableStateListOf<CommunityRecipe>()
    var tab by mutableStateOf(0)
    var loading by mutableStateOf(true); private set
    var error by mutableStateOf<String?>(null); private set
    var busyId by mutableStateOf<String?>(null); private set

    init { load() }

    fun load() = viewModelScope.launch {
        loading = true; error = null
        try {
            val p = c.community.pending(); val a = c.community.approved()
            queue.clear(); queue += p; published.clear(); published += a
        }
        catch (e: Exception) { error = e.message ?: "Не удалось загрузить заявки" }
        finally { loading = false }
    }

    fun unpublish(r: CommunityRecipe, reason: String, onDone: (String) -> Unit) {
        if (reason.isBlank()) { error = "Укажите причину — автор её увидит и сможет исправить рецепт"; return }
        busyId = r.id; error = null
        viewModelScope.launch {
            try { c.community.unpublish(userId, r.id, reason); published.removeAll { it.id == r.id }; onDone("«${r.title}» снят с публикации") }
            catch (e: Exception) { error = e.message ?: "Не удалось снять рецепт" }
            finally { busyId = null }
        }
    }

    fun delete(r: CommunityRecipe, onDone: (String) -> Unit) {
        busyId = r.id; error = null
        viewModelScope.launch {
            try {
                c.community.deleteAsModerator(r)
                published.removeAll { it.id == r.id }; queue.removeAll { it.id == r.id }
                onDone("«${r.title}» удалён")
            } catch (e: Exception) { error = e.message ?: "Не удалось удалить рецепт" }
            finally { busyId = null }
        }
    }

    fun review(id: String, approve: Boolean, reason: String, onDone: (String) -> Unit) {
        if (!approve && reason.isBlank()) { error = "Укажите причину отклонения — автор её увидит"; return }
        busyId = id; error = null
        viewModelScope.launch {
            try {
                c.community.review(userId, id, approve, reason)
                queue.removeAll { it.id == id }
                if (approve) c.community.refreshApproved()
                onDone(if (approve) "Рецепт опубликован" else "Рецепт отклонён")
            } catch (e: Exception) { error = e.message ?: "Не удалось сохранить решение" }
            finally { busyId = null }
        }
    }
}

@Composable
fun ModerationScreen(nav: NavHostController) {
    val uid = LocalUserId.current
    val vm = appViewModel(key = "moderation-$uid") { ModerationViewModel(it, uid) }
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    Page("Модерация", "Рецепты на проверке", onBack = { nav.popBackStack() },
        lede = "Проверьте, что это действительно рецепт: понятное название, реальный состав и вес, шаги приготовления, подходящее фото без рекламы и чужих водяных знаков.") {
        vm.error?.let { ErrorBlock(it, onRetry = { vm.load() }); Spacer(Modifier.height(Space.l)) }
        val say: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
        com.calora.app.ui.components.RuledTabs(listOf(0, 1), vm.tab, { vm.tab = it }, { if (it == 0) "На проверке · ${vm.queue.size}" else "Опубликованные · ${vm.published.size}" })
        Spacer(Modifier.height(Space.xl))
        when {
            vm.loading -> SkeletonRows(3)
            vm.tab == 0 && vm.queue.isEmpty() -> EmptyState("Очередь пуста", "Новых рецептов на проверке нет.", icon = CaloraIcons.Check)
            vm.tab == 0 -> vm.queue.forEachIndexed { i, r ->
                SubmissionCard(r, "%02d".format(i + 1), busy = vm.busyId == r.id, onDelete = { vm.delete(r, say) }) { approve, reason ->
                    vm.review(r.id, approve, reason, say)
                }
                Spacer(Modifier.height(Space.section))
            }
            vm.published.isEmpty() -> EmptyState("Опубликованных нет", "Одобренные рецепты появятся здесь.", icon = CaloraIcons.Recipe)
            else -> vm.published.forEach { r ->
                PublishedRow(r, busy = vm.busyId == r.id,
                    onOpen = { nav.navigate(com.calora.app.ui.nav.Routes.food(r.foodId, java.time.LocalDate.now(), null)) },
                    onUnpublish = { reason -> vm.unpublish(r, reason, say) },
                    onDelete = { vm.delete(r, say) })
            }
        }
    }
}

@Composable
private fun SubmissionCard(r: CommunityRecipe, index: String, busy: Boolean, onDelete: () -> Unit, onDecision: (Boolean, String) -> Unit) {
    val c = Calora.colors
    var reason by remember(r.id) { mutableStateOf("") }
    SectionHead(r.title, index = index)
    Text(
        "Автор: ${r.authorName.ifBlank { "без имени" }} · ${r.servings} ${Fmt.plural(r.servings, "порция", "порции", "порций")} · выход ${Fmt.grams(r.yieldG)} г",
        style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 4.dp, bottom = Space.m),
    )
    r.photoUrl?.let { WholePhoto(it, r.title, Modifier.fillMaxWidth()); Spacer(Modifier.height(Space.m)) }

    val per100 = r.totalKcal * 100 / r.yieldG
    Kicker("≈ ${Fmt.kcal(r.totalKcal / r.servings)} ккал на порцию · ${Fmt.kcal(per100)} ккал на 100 г")
    Spacer(Modifier.height(6.dp))
    r.ingredients.forEach { i ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(i.name, style = Calora.type.body, color = c.ink, modifier = Modifier.weight(1f))
            Text("${Fmt.grams(i.grams)} г", style = Calora.type.body, color = c.inkSoft, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
            Text(Fmt.kcal(i.kcal100 * i.grams / 100), style = Calora.type.body, color = c.inkSoft, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
        }
        Hairline()
    }
    Spacer(Modifier.height(Space.m))
    Kicker("Шаги · ${r.steps.size}")
    r.steps.forEachIndexed { n, s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("${n + 1}.", style = Calora.type.bodyStrong, color = c.tomato, modifier = Modifier.width(28.dp))
            Text(s, style = Calora.type.body, color = c.ink, modifier = Modifier.weight(1f))
        }
    }
    if (per100 > 900) Text("Проверьте вес: больше 900 ккал на 100 г бывает только у масла и жиров.", style = Calora.type.small, color = c.tomato, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(Space.m))
    LineField(reason, { reason = it.take(300) }, "Причина, если отклоняете", singleLine = false, placeholder = "Например: не указан вес готового блюда")
    Spacer(Modifier.height(Space.m))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CaloraButton("Отклонить", { onDecision(false, reason) }, Modifier.weight(1f), tone = ButtonTone.Outline, enabled = !busy)
        CaloraButton("Одобрить", { onDecision(true, "") }, Modifier.weight(1f), tone = ButtonTone.Tomato, loading = busy)
    }
    DeleteAction(r.title, busy, onDelete)
}

/** A published recipe in the moderator's list: open, take down with a reason, or delete. */
@Composable
private fun PublishedRow(r: CommunityRecipe, busy: Boolean, onOpen: () -> Unit, onUnpublish: (String) -> Unit, onDelete: () -> Unit) {
    val c = Calora.colors
    var expanded by remember(r.id) { mutableStateOf(false) }
    var reason by remember(r.id) { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.title, style = Calora.type.bodyStrong, color = c.ink)
            Text("${r.authorName.ifBlank { "без имени" }} · ♥ ${r.likes} · ${Fmt.kcal(r.totalKcal / r.servings)} ккал на порцию", style = Calora.type.small, color = c.inkMute)
        }
        Text(if (expanded) "СКРЫТЬ" else "ДЕЙСТВИЯ", style = Calora.type.label, color = c.inkMute)
    }
    if (expanded) {
        com.calora.app.ui.components.TextAction("Открыть рецепт", onClick = onOpen)
        LineField(reason, { reason = it.take(300) }, "Причина снятия", singleLine = false, placeholder = "Например: на фото чужой водяной знак")
        Spacer(Modifier.height(Space.m))
        CaloraButton("Снять с публикации", { onUnpublish(reason) }, Modifier.fillMaxWidth(), tone = ButtonTone.Outline, loading = busy)
        Text("Рецепт пропадёт из каталога, автор увидит причину и сможет исправить и отправить снова.", style = Calora.type.small, color = c.inkMute, modifier = Modifier.padding(top = 4.dp))
        DeleteAction(r.title, busy, onDelete)
        Spacer(Modifier.height(Space.m))
    }
    Hairline()
}

/** Delete with a confirmation step: it can't be undone. */
@Composable
private fun DeleteAction(title: String, busy: Boolean, onDelete: () -> Unit) {
    val c = Calora.colors
    var confirm by remember(title) { mutableStateOf(false) }
    if (!confirm) com.calora.app.ui.components.TextAction("Удалить рецепт", color = c.tomato, onClick = { confirm = true })
    else Column(Modifier.padding(top = 8.dp)) {
        Text("Удалить «$title» насовсем? Рецепт и фото исчезнут с сервера, у автора останется только его копия на телефоне. Отменить нельзя.",
            style = Calora.type.small, color = c.tomato)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CaloraButton("Отмена", { confirm = false }, Modifier.weight(1f), tone = ButtonTone.Outline)
            CaloraButton("Удалить", { confirm = false; onDelete() }, Modifier.weight(1f), tone = ButtonTone.Tomato, loading = busy)
        }
    }
}
