package com.calora.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space

// ── Structure ───────────────────────────────────────────────────

/** Content column capped at a readable measure on tablets/foldables, centred. */
@Composable
fun Measure(modifier: Modifier = Modifier, maxWidth: Dp = 640.dp, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth(), content = content)
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = Calora.colors.rule, thickness: Dp = 1.dp) {
    Box(modifier.fillMaxWidth().height(thickness).background(color))
}

/** The heavier ink rule that opens a section — the editorial "column head". */
@Composable
fun InkRule(modifier: Modifier = Modifier, thickness: Dp = 1.5.dp) {
    Box(modifier.fillMaxWidth().height(thickness).background(Calora.colors.ink))
}

@Composable
fun VRule(modifier: Modifier = Modifier, color: Color = Calora.colors.rule) {
    Box(modifier.width(1.dp).fillMaxHeight().background(color))
}

/** Mono, upper-case kicker. Optional index ("02") set before a short dash. */
@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, index: String? = null, color: Color = Calora.colors.inkMute) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (index != null) {
            Text(index, style = Calora.type.labelStrong, color = Calora.colors.ink)
            Box(Modifier.padding(horizontal = 8.dp).width(14.dp).height(1.dp).background(Calora.colors.ink))
        }
        Text(text.uppercase(), style = Calora.type.label, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Section opener: ink rule, kicker on the left, optional action on the right.
 * Used instead of cards to separate content.
 */
@Composable
fun SectionHead(
    title: String,
    modifier: Modifier = Modifier,
    index: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        InkRule()
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Kicker(title, Modifier.weight(1f), index = index, color = Calora.colors.ink)
            if (action != null && onAction != null) TextAction(action, onClick = onAction)
        }
    }
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun RowScope.Fill() = Spacer(Modifier.weight(1f))

// ── Text helpers ────────────────────────────────────────────────

/** "580 kcal" with the unit set small and mono, baseline-aligned. */
@Composable
fun FigureWithUnit(
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Calora.type.figureSmall,
    color: Color = Calora.colors.ink,
    unitColor: Color = Calora.colors.inkMute,
) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(value, style = style, color = color, modifier = Modifier.alignByBaseline())
        Spacer(Modifier.width(4.dp))
        Text(unit, style = Calora.type.label, color = unitColor, modifier = Modifier.alignByBaseline())
    }
}

// ── Actions ─────────────────────────────────────────────────────

enum class ButtonTone { Ink, Tomato, Outline, Sand }

@Composable
fun CaloraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.Ink,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 52.dp,
) {
    val c = Calora.colors
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val (bg, fg, border) = when (tone) {
        ButtonTone.Ink -> Triple(c.ink, c.paper, null)
        ButtonTone.Tomato -> Triple(c.tomato, c.onAccent, null)
        ButtonTone.Outline -> Triple(Color.Transparent, c.ink, BorderStroke(1.dp, c.ink))
        ButtonTone.Sand -> Triple(c.sand, c.ink, null)
    }
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, tween(90), label = "press")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }
            .height(height)
            .clip(Corners.control)
            .background(bg)
            .then(if (border != null) Modifier.border(border, Corners.control) else Modifier)
            .clickable(src, ripple(color = fg), enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            LineLoader(Modifier.width(48.dp), color = fg)
        } else {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = Calora.type.button, color = fg, maxLines = 1)
        }
    }
}

/** Text link with a trailing arrow — secondary actions in section heads and rows. */
@Composable
fun TextAction(text: String, modifier: Modifier = Modifier, color: Color = Calora.colors.ink, onClick: () -> Unit) {
    Row(
        modifier
            .clip(Corners.control)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text.uppercase(), style = Calora.type.labelStrong, color = color)
        Spacer(Modifier.width(6.dp))
        Icon(CaloraIcons.ArrowRight, null, tint = color, modifier = Modifier.size(14.dp))
    }
}

@Composable
fun CaloraIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Calora.colors.ink,
    background: Color = Color.Transparent,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .size(size)
            .clip(Corners.control)
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(iconSize))
    }
}

/** Small rectangular tag. Selected = ink; idle = sand. */
@Composable
fun Tag(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tone: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = Calora.colors
    val bg by animateColorAsState(if (selected) c.ink else tone?.copy(alpha = 0.16f) ?: c.sand, label = "tag")
    val fg = if (selected) c.paper else tone ?: c.ink
    Box(
        modifier
            .clip(Corners.control)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) { Text(text.uppercase(), style = Calora.type.labelStrong, color = fg, maxLines = 1) }
}

@Composable
fun Avatar(name: String, modifier: Modifier = Modifier, size: Dp = 36.dp, onClick: (() -> Unit)? = null) {
    val initials = name.split(' ', '@').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "C" }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Calora.colors.sand)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics { contentDescription = "Профиль" },
        contentAlignment = Alignment.Center,
    ) { Text(initials, style = Calora.type.labelStrong, color = Calora.colors.ink) }
}

/** Brand wordmark: "calora" set in Manrope with the tomato full stop. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, style: TextStyle = Calora.type.title) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text("calora", style = style.copy(letterSpacing = style.letterSpacing), color = Calora.colors.ink)
        Box(
            Modifier
                .padding(start = 2.dp, bottom = 5.dp)
                .size(6.dp)
                .background(Calora.colors.tomato, CircleShape)
        )
    }
}

// ── Lists ───────────────────────────────────────────────────────

/** Plain list row separated by hairlines — the default container in Calora. */
@Composable
fun ListRow(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(vertical = 14.dp),
    divider: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(padding),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (divider) Hairline()
    }
}

/** A lifted white plate — used sparingly (sheets, camera result, paywall). */
@Composable
fun Plate(modifier: Modifier = Modifier, padding: Dp = Space.l, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(Corners.plate)
            .background(Calora.colors.card)
            .padding(padding),
        content = content,
    )
}

fun Modifier.dashedBottom(color: Color): Modifier = this.drawBehind {
    val y = size.height - 0.5f
    var x = 0f
    while (x < size.width) {
        drawLine(color, Offset(x, y), Offset((x + 4f).coerceAtMost(size.width), y), 1.dp.toPx())
        x += 8f
    }
}

/**
 * A photo shown whole, never cropped: the frame takes the image's own proportions
 * (clamped between 3:4 portrait and 2:1 landscape), decoded at full resolution.
 */
@androidx.compose.runtime.Composable
fun WholePhoto(model: Any?, description: String?, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val painter = coil.compose.rememberAsyncImagePainter(
        coil.request.ImageRequest.Builder(ctx).data(model).crossfade(true).size(coil.size.Size.ORIGINAL).build(),
        filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
    )
    val size = painter.intrinsicSize
    val ratio = if (size != androidx.compose.ui.geometry.Size.Unspecified && size.width > 0 && size.height > 0) (size.width / size.height).coerceIn(0.75f, 2f) else 1f
    androidx.compose.foundation.Image(
        painter, description,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier
            .then(androidx.compose.ui.Modifier.aspectRatio(ratio))
            .clip(com.calora.app.ui.theme.Corners.plate)
            .background(com.calora.app.ui.theme.Calora.colors.sand),
    )
}
