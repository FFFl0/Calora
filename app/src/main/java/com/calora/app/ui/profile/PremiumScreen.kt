package com.calora.app.ui.profile

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.calora.app.CaloraApp
import com.calora.app.billing.BillingUiState
import com.calora.app.billing.PremiumPlan
import com.calora.app.ui.LocalSnackbar
import com.calora.app.ui.LocalUserId
import com.calora.app.ui.Page
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LoadingBlock
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun PremiumScreen(nav: NavHostController) {
    val context = LocalContext.current
    val c = (context.applicationContext as CaloraApp).container
    val uid = LocalUserId.current
    val billing by c.premium.state.collectAsStateWithLifecycle()
    val message by c.premium.message.collectAsStateWithLifecycle()
    val active by remember(uid) { c.settings.settings(uid).map { it.premium } }.collectAsStateWithLifecycle(false)
    var selected by remember { mutableStateOf<PremiumPlan?>(null) }
    val snackbar = LocalSnackbar.current
    val col = Calora.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) { c.premium.refresh() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); c.premium.consumeMessage() } }

    Page(
        kicker = "Calora Premium", title = null, onBack = { nav.popBackStack() },
        bottom = if (active) null else ({
            val plan = selected ?: (billing as? BillingUiState.Ready)?.plans?.firstOrNull()
            CaloraButton(
                plan?.let { "Оформить · ${it.price} ${it.period}" } ?: "Оформить подписку",
                { if (plan != null) c.premium.purchase(context as Activity, plan) },
                Modifier.fillMaxWidth(), tone = ButtonTone.Tomato, enabled = plan != null,
            )
            Text("Подписку можно отменить в Google Play в любой момент.", style = Calora.type.small, color = col.inkMute, modifier = Modifier.padding(top = 8.dp))
        }),
    ) {
        Kicker("Подписка", index = "◆", color = col.tomato)
        Spacer(Modifier.height(10.dp))
        Text(
            buildAnnotatedString {
                append("Больше, чем\n")
                withStyle(SpanStyle(color = col.tomato)) { append("счётчик") }
                append(" калорий.")
            },
            style = Calora.type.display.copy(fontSize = Calora.type.display.fontSize * 1.25f, lineHeight = Calora.type.display.lineHeight * 1.2f), color = col.ink,
        )
        Spacer(Modifier.height(Space.m))
        Text("Подсчёт калорий, дневник, база продуктов и БЖУ остаются бесплатными. Premium добавляет глубину.", style = Calora.type.body, color = col.inkSoft)
        Spacer(Modifier.height(Space.xl))

        // Comparison table — free vs premium
        InkRule()
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Text("", modifier = Modifier.weight(1f))
            Text("FREE", style = Calora.type.labelStrong, color = col.inkMute, modifier = Modifier.width(56.dp))
            Text("PREMIUM", style = Calora.type.labelStrong, color = col.tomato, modifier = Modifier.width(72.dp))
        }
        Hairline(color = col.ink)
        listOf(
            Triple("Дневник, калории, БЖУ", true, true),
            Triple("База продуктов и штрихкоды", true, true),
            Triple("История веса", true, true),
            Triple("Аналитика за неделю", true, true),
            Triple("Анализ блюда по фото (состав и граммы)", false, true),
            Triple("Аналитика за месяц и 3 месяца", false, true),
            Triple("Персональные наблюдения", false, true),
            Triple("Отчёты в PDF", false, true),
            Triple("Рецепты без ограничений (free — до 3)", false, true),
        ).forEach { (name, free, prem) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = Calora.type.body, color = col.ink, modifier = Modifier.weight(1f))
                Mark(free, Modifier.width(56.dp))
                Mark(prem, Modifier.width(72.dp))
            }
            Hairline()
        }
        Spacer(Modifier.height(Space.xl))

        if (active) {
            Row(Modifier.fillMaxWidth().background(col.oliveTint, Corners.control).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(CaloraIcons.Check, null, tint = col.olive, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text("Premium активен. Управлять подпиской можно в магазине, где она оформлена: Google Play или RuStore.", style = Calora.type.body, color = col.ink)
            }
            return@Page
        }
        when (val b = billing) {
            BillingUiState.Loading -> LoadingBlock("Загружаем тарифы")
            is BillingUiState.Unavailable -> ErrorBlock(b.reason)
            is BillingUiState.Ready -> {
                val stores = b.plans.map { it.store }.distinct()
                val shown = b.plans.filter { it.store == (selected?.store ?: stores.first()) }
                if (stores.size > 1) {
                    Kicker("Способ оплаты")
                    Spacer(Modifier.height(8.dp))
                    com.calora.app.ui.components.RuledTabs(stores, selected?.store ?: stores.first(), { st -> selected = b.plans.first { it.store == st } }, { it.title })
                    Text("RuStore — оплата российскими картами, СБП и SberPay", style = Calora.type.small, color = col.inkMute)
                    Spacer(Modifier.height(Space.m))
                }
                Kicker("Тариф")
                Spacer(Modifier.height(8.dp))
                shown.forEach { plan ->
                    val sel = (selected ?: shown.first()) == plan
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .border(if (sel) 1.5.dp else 1.dp, if (sel) col.ink else col.rule, Corners.control)
                            .clickable { selected = plan }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(plan.title, style = Calora.type.subtitle, color = col.ink)
                            if (plan.productId == com.calora.app.billing.PremiumRepository.YEARLY) Text("ВЫГОДНЕЕ ПОМЕСЯЧНОЙ", style = Calora.type.label, color = col.olive)
                        }
                        Text(plan.price, style = Calora.type.figureSmall, color = col.ink)
                        Text(" ${plan.period}", style = Calora.type.small, color = col.inkMute)
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.m))
        TextAction("Восстановить покупки", onClick = { scope.launch { c.premium.refresh(); snackbar.showSnackbar("Покупки проверены") } })
    }
}


@Composable
private fun Mark(on: Boolean, modifier: Modifier) {
    val c = Calora.colors
    Row(modifier) {
        if (on) Icon(CaloraIcons.Check, "Есть", tint = c.ink, modifier = Modifier.size(18.dp))
        else Text("—", style = Calora.type.body, color = c.inkMute)
    }
}
