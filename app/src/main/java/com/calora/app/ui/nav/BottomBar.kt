package com.calora.app.ui.nav

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY(Routes.TODAY, "Сегодня", CaloraIcons.Today),
    DIARY(Routes.DIARY, "Дневник", CaloraIcons.Diary),
    SCAN(Routes.SCAN, "Камера", CaloraIcons.Scan),
    INSIGHTS(Routes.INSIGHTS, "Анализ", CaloraIcons.Insights),
    PROFILE(Routes.PROFILE, "Профиль", CaloraIcons.Profile),
}

/**
 * Paper-coloured bar under a hairline. The active tab gets a short ink rule
 * on top (like a running head) — no pills, no filled indicator. Scan is the
 * one ink tile, smaller than a FAB and on the same baseline as its neighbours.
 */
@Composable
fun CaloraBottomBar(current: Tab?, onSelect: (Tab) -> Unit) {
    val c = Calora.colors
    Column(Modifier.fillMaxWidth().background(c.paper)) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { tab ->
                val active = tab == current
                val color by animateColorAsState(if (active) c.ink else c.inkMute, label = "tab")
                val rule by animateDpAsState(if (active) 20.dp else 0.dp, label = "rule")
                Column(
                    Modifier.weight(1f).height(64.dp)
                        .semantics { selected = active }
                        .clickable(role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.width(rule).height(2.dp).background(c.ink))
                    Spacer(Modifier.height(if (tab == Tab.SCAN) 7.dp else 10.dp))
                    if (tab == Tab.SCAN) {
                        Box(
                            Modifier.size(width = 44.dp, height = 30.dp).background(if (active) c.tomato else c.ink, Corners.control),
                            contentAlignment = Alignment.Center,
                        ) { Icon(tab.icon, null, tint = c.paper, modifier = Modifier.size(20.dp)) }
                    } else {
                        Icon(tab.icon, null, tint = color, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(tab.label.uppercase(), style = Calora.type.label, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
