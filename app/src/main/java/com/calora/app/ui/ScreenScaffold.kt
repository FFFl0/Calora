package com.calora.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.calora.app.ui.components.CaloraIconButton
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.Measure
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space

/** Top bar for pushed screens: back glyph, mono kicker, optional trailing action. */
@Composable
fun PageBar(kicker: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CaloraIconButton(CaloraIcons.ChevronLeft, "Назад", onBack)
            Spacer(Modifier.width(4.dp))
            Kicker(kicker, Modifier.weight(1f), color = Calora.colors.ink)
            trailing()
        }
    }
}

/**
 * Standard pushed page: bar, large editorial title + optional lede, scrolling body,
 * and an optional bottom action area that stays above the keyboard.
 */
@Composable
fun Page(
    kicker: String,
    title: String?,
    onBack: () -> Unit,
    lede: String? = null,
    trailing: @Composable () -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Calora.colors.paper).imePadding()) {
        PageBar(kicker, onBack, trailing)
        Box(Modifier.weight(1f)) {
            Measure {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
                    if (title != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(title, style = Calora.type.display, color = Calora.colors.ink)
                        if (lede != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(lede, style = Calora.type.body, color = Calora.colors.inkSoft)
                        }
                        Spacer(Modifier.height(Space.xl))
                    }
                    content()
                    Spacer(Modifier.height(Space.section))
                }
            }
        }
        if (bottom != null) {
            Hairline()
            Measure {
                Column(Modifier.fillMaxWidth().background(Calora.colors.paper).navigationBarsPadding().padding(horizontal = Space.gutter, vertical = 12.dp), content = bottom)
            }
        }
    }
}
