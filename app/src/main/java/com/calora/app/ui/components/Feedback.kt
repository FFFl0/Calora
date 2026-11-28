package com.calora.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import com.calora.app.ui.theme.Space

/** Indeterminate loader: a short ink segment sweeping along a hairline. */
@Composable
fun LineLoader(modifier: Modifier = Modifier, color: Color = Calora.colors.ink) {
    val t = rememberInfiniteTransition(label = "loader")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Canvas(modifier.height(2.dp)) {
        drawLine(color.copy(alpha = 0.2f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height)
        val seg = size.width * 0.3f
        val x = -seg + (size.width + seg) * p
        drawLine(color, Offset(x.coerceAtLeast(0f), size.height / 2), Offset((x + seg).coerceAtMost(size.width), size.height / 2), size.height)
    }
}

/** Full-area loading state with a caption, so waits are never silent. */
@Composable
fun LoadingBlock(caption: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LineLoader(Modifier.width(120.dp))
        Spacer(Modifier.height(14.dp))
        Text(caption.uppercase(), style = Calora.type.label, color = Calora.colors.inkMute)
    }
}

/** Placeholder rows for list loading (sand bars). */
@Composable
fun SkeletonRows(rows: Int = 4) {
    val t = rememberInfiniteTransition(label = "sk")
    val a by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Column {
        repeat(rows) { i ->
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                Box(Modifier.weight(1f).height(14.dp).background(Calora.colors.sand.copy(alpha = a), Corners.control))
                Spacer(Modifier.width(40.dp + 12.dp * (i % 3)))
                Box(Modifier.width(48.dp).height(14.dp).background(Calora.colors.sand.copy(alpha = a), Corners.control))
            }
            Hairline()
        }
    }
}

/**
 * Empty state: a small line drawing (plate + rule), headline, one sentence and
 * a single next action. Never a giant illustration.
 */
@Composable
fun EmptyState(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = CaloraIcons.Diary,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val c = Calora.colors
    Column(modifier.fillMaxWidth().padding(vertical = Space.xxl), horizontalAlignment = Alignment.Start) {
        Box(Modifier.size(56.dp).background(c.sand, Corners.control), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.ink, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(Space.l))
        Text(title, style = Calora.type.title, color = c.ink)
        Spacer(Modifier.height(6.dp))
        Text(text, style = Calora.type.body, color = c.inkSoft)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(Space.l))
            CaloraButton(action, onAction, tone = ButtonTone.Outline, height = 44.dp)
        }
    }
}

/** Inline error with a retry action, used in place of the content that failed. */
@Composable
fun ErrorBlock(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val c = Calora.colors
    Row(
        modifier.fillMaxWidth().background(c.tomatoTint, Corners.control).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CaloraIcons.Info, null, tint = c.tomato, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(message, style = Calora.type.small, color = c.ink, modifier = Modifier.weight(1f))
        if (onRetry != null) TextAction("Повторить", onClick = onRetry)
    }
}

/** Quiet info note (olive) — used for honesty notes like "это оценка". */
@Composable
fun NoteBlock(message: String, modifier: Modifier = Modifier, icon: ImageVector = CaloraIcons.Info) {
    val c = Calora.colors
    Row(
        modifier.fillMaxWidth().background(c.oliveTint, Corners.control).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = c.olive, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(message, style = Calora.type.small, color = c.ink, modifier = Modifier.weight(1f))
    }
}

@Composable
fun CaloraSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data -> CaloraSnackbar(data) }
}

@Composable
private fun CaloraSnackbar(data: SnackbarData) {
    val c = Calora.colors
    Row(
        Modifier.padding(horizontal = Space.gutter, vertical = 8.dp).fillMaxWidth()
            .background(c.ink, Corners.control).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(data.visuals.message, style = Calora.type.small, color = c.paper, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        val label = data.visuals.actionLabel
        if (label != null) TextAction(label, color = c.tomato) { data.performAction() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaloraSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val c = Calora.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = Corners.sheet,
        containerColor = c.paper,
        contentColor = c.ink,
        scrimColor = c.ink.copy(alpha = 0.32f),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(32.dp).height(3.dp).background(c.rule))
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.gutter).navigationBarsPadding().padding(bottom = Space.l), content = content)
    }
}

/** Little progress ring for achievements only (small, never a hero element). */
@Composable
fun TinyRing(progress: Float, size: Dp = 28.dp, done: Boolean = progress >= 1f) {
    val c = Calora.colors
    Canvas(Modifier.size(size)) {
        val sw = 2.dp.toPx()
        drawArc(c.sand, 0f, 360f, false, topLeft = Offset(sw / 2, sw / 2), size = Size(this.size.width - sw, this.size.height - sw), style = Stroke(sw))
        drawArc(
            if (done) c.olive else c.ink, -90f, 360f * progress.coerceIn(0f, 1f), false,
            topLeft = Offset(sw / 2, sw / 2), size = Size(this.size.width - sw, this.size.height - sw), style = Stroke(sw, cap = StrokeCap.Butt),
        )
    }
}

@Composable
fun KeyValue(key: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Calora.colors.ink) {
    Row(modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(key, style = Calora.type.body, color = Calora.colors.inkSoft, modifier = Modifier.weight(1f))
        Text(value, style = Calora.type.bodyStrong, color = valueColor, textAlign = TextAlign.End)
    }
}
