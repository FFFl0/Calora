package com.calora.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners

/**
 * Underlined field: mono label above, value set in Inter, a single rule below
 * that thickens and turns ink on focus, tomato on error. No boxes, no floating labels.
 */
@Composable
fun LineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    suffix: String? = null,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onIme: (() -> Unit)? = null,
    password: Boolean = false,
    singleLine: Boolean = true,
    textStyle: TextStyle = Calora.type.body.copy(fontSize = Calora.type.subtitle.fontSize),
    leading: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Calora.colors
    var focused by remember { mutableStateOf(false) }
    val lineColor by animateColorAsState(
        when { error != null -> c.tomato; focused -> c.ink; else -> c.rule }, label = "line",
    )
    val lineW by animateDpAsState(if (focused || error != null) 1.5.dp else 1.dp, label = "lineW")
    Column(modifier.semantics { if (error != null) this.error(error) }) {
        Text(label.uppercase(), style = Calora.type.label, color = if (error != null) c.tomato else c.inkMute)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                Icon(leading, null, tint = c.inkMute, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    textStyle = textStyle.copy(color = c.ink),
                    cursorBrush = SolidColor(c.tomato),
                    visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction),
                    keyboardActions = KeyboardActions(onAny = { onIme?.invoke() }),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).onFocusChanged { focused = it.isFocused },
                )
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = textStyle, color = c.inkMute.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 6.dp))
                }
            }
            if (suffix != null) Text(suffix, style = Calora.type.label, color = c.inkMute)
        }
        Box(Modifier.fillMaxWidth().height(lineW).background(lineColor))
        AnimatedVisibility(error != null, enter = fadeIn(), exit = fadeOut()) {
            Text(error.orEmpty(), style = Calora.type.small, color = c.tomato, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Search bar: sand strip with an icon; the one boxed input in the system. */
@Composable
fun SearchStrip(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClear: () -> Unit = { onValueChange("") },
    onSubmit: () -> Unit = {},
    focusModifier: Modifier = Modifier,
) {
    val c = Calora.colors
    Row(
        modifier.fillMaxWidth().height(52.dp).background(c.sand, Corners.control).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CaloraIcons.Search, null, tint = c.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            BasicTextField(
                value, onValueChange, singleLine = true,
                textStyle = Calora.type.body.copy(color = c.ink, fontSize = Calora.type.subtitle.fontSize),
                cursorBrush = SolidColor(c.tomato),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = focusModifier.fillMaxWidth(),
            )
            if (value.isEmpty()) Text(placeholder, style = Calora.type.body.copy(fontSize = Calora.type.subtitle.fontSize), color = c.inkMute)
        }
        if (value.isNotEmpty()) CaloraIconButton(CaloraIcons.Close, "Очистить", onClear, iconSize = 18.dp)
    }
}

/**
 * Text tabs on a rule. The active option is ink with a 2dp underline that slides;
 * the others are muted. Replaces Material's pill segmented buttons.
 */
@Composable
fun <T> RuledTabs(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    locked: (T) -> Boolean = { false },
) {
    val c = Calora.colors
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val w = maxWidth / options.size
        val idx = options.indexOf(selected).coerceAtLeast(0)
        val x by animateDpAsState(w * idx, label = "tab")
        Column {
            Row(Modifier.fillMaxWidth()) {
                options.forEach { o ->
                    val active = o == selected
                    Row(
                        Modifier.weight(1f).clickable(role = Role.Tab) { onSelect(o) }.padding(vertical = 12.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label(o).uppercase(), style = if (active) Calora.type.labelStrong else Calora.type.label,
                            color = if (active) c.ink else c.inkMute, textAlign = TextAlign.Center,
                        )
                        if (locked(o)) {
                            Spacer(Modifier.width(4.dp))
                            Icon(CaloraIcons.Lock, "Premium", tint = c.inkMute, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth()) {
                Hairline()
                Box(Modifier.offset(x = x).width(w).height(2.dp).background(c.ink))
            }
        }
    }
}

/** Choice list with a square radio mark — used for goal / activity / sex. */
@Composable
fun ChoiceRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit, trailing: String? = null) {
    val c = Calora.colors
    ListRow(onClick = onClick) {
        Box(
            Modifier.size(18.dp).background(if (selected) c.ink else c.sand, Corners.control),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(CaloraIcons.Check, null, tint = c.paper, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Calora.type.bodyStrong, color = c.ink)
            if (subtitle != null) Text(subtitle, style = Calora.type.small, color = c.inkSoft)
        }
        if (trailing != null) Text(trailing, style = Calora.type.label, color = c.inkMute)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val c = Calora.colors
    ListRow(onClick = if (enabled) ({ onChange(!checked) }) else null) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Calora.type.bodyStrong, color = if (enabled) c.ink else c.inkMute)
            if (subtitle != null) Text(subtitle, style = Calora.type.small, color = c.inkSoft)
        }
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.paper, checkedTrackColor = c.olive, checkedBorderColor = c.olive,
                uncheckedThumbColor = c.inkMute, uncheckedTrackColor = c.sand, uncheckedBorderColor = c.sand,
            ),
        )
    }
}

/** Gram stepper: − [value] + with quick-pick presets below. */
@Composable
fun GramStepper(
    grams: String,
    onGrams: (String) -> Unit,
    modifier: Modifier = Modifier,
    step: Double = 10.0,
    presets: List<Pair<String, Double>> = emptyList(),
    error: String? = null,
) {
    val c = Calora.colors
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CaloraIconButton(CaloraIcons.Minus, "Меньше", onClick = {
                val v = (grams.replace(',', '.').toDoubleOrNull() ?: 0.0) - step
                onGrams(fmtGrams(v.coerceAtLeast(1.0)))
            }, background = c.sand, size = 52.dp)
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                LineField(
                    value = grams, onValueChange = { s -> onGrams(s.filter { it.isDigit() || it == ',' || it == '.' }.take(6)) },
                    label = "Вес порции", suffix = "Г", keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done,
                    error = error, textStyle = Calora.type.figure.copy(fontSize = Calora.type.figure.fontSize * 0.8f),
                )
            }
            CaloraIconButton(CaloraIcons.Plus, "Больше", onClick = {
                val v = (grams.replace(',', '.').toDoubleOrNull() ?: 0.0) + step
                onGrams(fmtGrams(v.coerceAtMost(5000.0)))
            }, background = c.sand, size = 52.dp)
        }
        if (presets.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                val current = grams.replace(',', '.').toDoubleOrNull()
                presets.distinctBy { it.second }.take(8).forEach { (label, g) ->
                    Tag(label, selected = current != null && kotlin.math.abs(current - g) < 0.05, onClick = { onGrams(fmtGrams(g)) })
                }
            }
        }
    }
}

private fun fmtGrams(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v).replace('.', ',')
