package com.calora.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.calora.app.domain.Fmt
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners
import kotlin.math.roundToInt

/**
 * The Today hero: a horizontal ruler from 0 to the day's budget (goal + activity).
 * Eaten energy fills the ruler in ink; the remainder stays open. Ticks every 250 kcal,
 * labelled every 500. Over budget, the overflow continues past the end mark in tomato.
 */
@Composable
fun CalorieScale(eaten: Double, budget: Double, modifier: Modifier = Modifier) {
    val c = Calora.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = Calora.type.label.copy(color = c.inkMute)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(eaten, budget) { anim.animateTo(eaten.toFloat(), tween(700, easing = FastOutSlowInEasing)) }
    val safeBudget = budget.coerceAtLeast(1.0).toFloat()
    val maxV = maxOf(safeBudget, anim.value)
    Canvas(
        modifier.fillMaxWidth().height(58.dp).semantics {
            contentDescription = "Съедено ${eaten.roundToInt()} из ${budget.roundToInt()} килокалорий"
        }
    ) {
        val w = size.width
        val endX = w * (safeBudget / maxV)
        val barY = 14.dp.toPx(); val barH = 10.dp.toPx()
        // track
        drawRect(c.sand, Offset(0f, barY), Size(endX, barH))
        // fill
        val fillX = (w * (anim.value.coerceAtMost(safeBudget) / maxV))
        drawRect(c.ink, Offset(0f, barY), Size(fillX, barH))
        if (anim.value > safeBudget) {
            drawRect(c.tomato, Offset(endX + 2.dp.toPx(), barY), Size(w - endX - 2.dp.toPx(), barH))
        }
        // ticks
        val step = if (safeBudget > 3000) 500 else 250
        var v = 0
        while (v <= maxV) {
            val x = w * (v / maxV)
            val major = v % (step * 2) == 0
            drawLine(c.ink.copy(alpha = if (major) 0.9f else 0.35f), Offset(x, barY + barH + 3.dp.toPx()), Offset(x, barY + barH + (if (major) 10 else 6).dp.toPx()), 1.dp.toPx())
            if ((major && x < endX - 52.dp.toPx() && x > 30.dp.toPx()) || v == 0) {
                val t = measurer.measure(if (v == 0) "0" else Fmt.kcal(v), labelStyle)
                drawText(t, topLeft = Offset((x - if (v == 0) 0f else t.size.width / 2f).coerceIn(0f, w - t.size.width), barY + barH + 13.dp.toPx()))
            }
            v += step
        }
        // goal end-mark
        drawLine(c.ink, Offset(endX, 4.dp.toPx()), Offset(endX, barY + barH + 10.dp.toPx()), 1.5.dp.toPx())
        val gl = measurer.measure(Fmt.kcal(safeBudget.toDouble()), labelStyle.copy(color = c.ink))
        drawText(gl, topLeft = Offset((endX - gl.size.width).coerceAtLeast(0f), barY + barH + 13.dp.toPx()))
        // current-position caret
        if (anim.value > 0) {
            val cx = (w * (anim.value / maxV)).coerceIn(0f, w)
            val p = Path().apply { moveTo(cx - 4.dp.toPx(), 0f); lineTo(cx + 4.dp.toPx(), 0f); lineTo(cx, 7.dp.toPx()); close() }
            drawPath(p, if (anim.value > safeBudget) c.tomato else c.ink)
        }
    }
}

/** One macro: name, "45 / 120 г", and a thin bar. Overflow beyond the target shows in tomato with a text tag. */
@Composable
fun MacroBar(name: String, value: Double, target: Int, modifier: Modifier = Modifier) {
    val c = Calora.colors
    val ratio = if (target <= 0) 0f else (value / target).toFloat()
    val p by animateFloatAsState(ratio.coerceIn(0f, 1f), tween(600), label = "macro")
    val over = ratio > 1.05f
    Column(modifier.semantics { contentDescription = "$name ${value.roundToInt()} из $target грамм" }) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(name, style = Calora.type.bodyStrong, color = c.ink, modifier = Modifier.weight(1f))
            Text(Fmt.grams(value), style = Calora.type.figureSmall, color = if (over) c.tomato else c.ink)
            Text(" / $target г", style = Calora.type.small, color = c.inkMute)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).background(c.sand)) {
            Box(Modifier.fillMaxWidth(p).height(4.dp).background(if (over) c.tomato else c.olive))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (over) "СВЕРХ НОРМЫ +${Fmt.grams(value - target)} Г" else "ОСТАЛОСЬ ${Fmt.grams((target - value).coerceAtLeast(0.0))} Г",
            style = Calora.type.label, color = if (over) c.tomato else c.inkMute,
        )
    }
}

data class BarDatum(val label: String, val value: Double, val caption: String = label)

/**
 * Daily bars with a dashed goal line. Bars over goal×1.1 are tomato and carry an
 * up-mark; tap a bar to inspect its exact value (the touch equivalent of hover).
 */
@Composable
fun GoalBars(
    data: List<BarDatum>,
    goal: Double,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 180.dp,
    showEveryLabel: Int = 1,
) {
    val c = Calora.colors
    val measurer = rememberTextMeasurer()
    val label = Calora.type.label.copy(color = c.inkMute)
    var selected by remember(data) { mutableStateOf<Int?>(null) }
    val maxV = maxOf(goal * 1.25, data.maxOfOrNull { it.value } ?: 0.0).coerceAtLeast(1.0)
    val anim = remember(data) { Animatable(0f) }
    LaunchedEffect(data) { anim.animateTo(1f, tween(600)) }

    Column(modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
            Canvas(
                Modifier.fillMaxWidth().height(height).pointerInput(data) {
                    detectTapGestures { o ->
                        val i = (o.x / (size.width / data.size.coerceAtLeast(1))).toInt().coerceIn(0, data.lastIndex)
                        selected = if (selected == i) null else i
                    }
                }.semantics { contentDescription = "Столбчатая диаграмма калорий по дням, цель ${goal.roundToInt()}" }
            ) {
                val bottom = size.height - 18.dp.toPx()
                val top = 10.dp.toPx()
                val bw = size.width / data.size.coerceAtLeast(1)
                val gap = (bw * 0.28f).coerceIn(2.dp.toPx(), 14.dp.toPx())
                // recessive grid
                for (k in 1..3) {
                    val y = bottom - (bottom - top) * k / 4f
                    drawLine(c.rule, Offset(0f, y), Offset(size.width, y), 1f)
                }
                data.forEachIndexed { i, d ->
                    val h = ((d.value / maxV) * (bottom - top) * anim.value).toFloat()
                    val over = d.value > goal * 1.1
                    val col = when {
                        selected != null && selected != i -> (if (over) c.tomato else c.ink).copy(alpha = 0.25f)
                        over -> c.tomato
                        else -> c.ink
                    }
                    if (d.value > 0) {
                        val left = i * bw + gap / 2
                        drawRoundRect(col, Offset(left, bottom - h), Size(bw - gap, h), CornerRadius(2.dp.toPx()))
                        drawRect(col, Offset(left, bottom - minOf(h, 2.dp.toPx())), Size(bw - gap, minOf(h, 2.dp.toPx())))
                    } else {
                        drawLine(c.rule, Offset(i * bw + gap / 2, bottom - 1), Offset((i + 1) * bw - gap / 2, bottom - 1), 2.dp.toPx())
                    }
                    if (i % showEveryLabel == 0 || i == data.lastIndex) {
                        val t = measurer.measure(d.label, label)
                        drawText(t, topLeft = Offset(i * bw + bw / 2 - t.size.width / 2, bottom + 4.dp.toPx()))
                    }
                }
                // baseline + goal line
                drawLine(c.ink, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())
                val gy = bottom - ((goal / maxV) * (bottom - top)).toFloat()
                drawLine(c.ink, Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                val gt = measurer.measure("ЦЕЛЬ ${Fmt.kcal(goal)}", label.copy(color = c.ink))
                drawRect(c.paper, Offset(size.width - gt.size.width - 6.dp.toPx(), gy - gt.size.height - 2.dp.toPx()), Size(gt.size.width + 6.dp.toPx(), gt.size.height.toFloat()))
                drawText(gt, topLeft = Offset(size.width - gt.size.width, gy - gt.size.height - 2.dp.toPx()))
            }
            val sel = selected
            if (sel != null && sel in data.indices) {
                val d = data[sel]
                val bwDp = maxWidth / data.size
                val density = LocalDensity.current
                val xPx = with(density) { (bwDp * sel + bwDp / 2).toPx() }
                Tooltip(
                    title = d.caption,
                    value = if (d.value > 0) "${Fmt.kcal(d.value)} ккал" else "нет записей",
                    note = if (d.value > 0) Fmt.signed(d.value - goal, 0) + " к цели" else null,
                    modifier = Modifier.offset { IntOffset((xPx - 70.dp.toPx()).coerceIn(0f, (widthPx - 140.dp.toPx()).coerceAtLeast(0f)).roundToInt(), 0) },
                )
            }
        }
    }
}

@Composable
private fun Tooltip(title: String, value: String, note: String?, modifier: Modifier = Modifier) {
    val c = Calora.colors
    Column(modifier.width(140.dp).background(c.ink, Corners.control).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(title.uppercase(), style = Calora.type.label, color = c.paper.copy(alpha = 0.7f))
        Text(value, style = Calora.type.bodyStrong, color = c.paper)
        if (note != null) Text(note, style = Calora.type.small, color = c.paper.copy(alpha = 0.8f))
    }
}

data class LinePoint(val x: Float, val y: Double, val label: String)

/**
 * Thin 2px line with ≥8dp markers at each measurement, optional dashed target,
 * drag/tap anywhere for a crosshair readout. x is normalised 0..1 by the caller
 * so gaps in measurement dates stay honest.
 */
@Composable
fun TrendLine(
    points: List<LinePoint>,
    modifier: Modifier = Modifier,
    target: Double? = null,
    targetLabel: String = "ЦЕЛЬ",
    unit: String = "кг",
    height: androidx.compose.ui.unit.Dp = 200.dp,
    format: (Double) -> String = { Fmt.weight(it) },
    lineColor: Color = Calora.colors.ink,
    startLabel: String? = null,
    endLabel: String? = null,
) {
    val c = Calora.colors
    val measurer = rememberTextMeasurer()
    val label = Calora.type.label.copy(color = c.inkMute)
    var probe by remember(points) { mutableStateOf<Int?>(null) }
    val vals = points.map { it.y } + listOfNotNull(target)
    val lo = (vals.minOrNull() ?: 0.0); val hi = (vals.maxOrNull() ?: 1.0)
    val pad = ((hi - lo) * 0.15).coerceAtLeast(0.5)
    val minY = lo - pad; val maxY = hi + pad
    val anim = remember(points) { Animatable(0f) }
    LaunchedEffect(points) { anim.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }

    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val leftPadPx = with(LocalDensity.current) { 8.dp.toPx() }
        val rightPadPx = with(LocalDensity.current) { 8.dp.toPx() }
        fun nearest(x: Float): Int {
            val inner = widthPx - leftPadPx - rightPadPx
            return points.indices.minByOrNull { kotlin.math.abs(leftPadPx + points[it].x * inner - x) } ?: 0
        }
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .pointerInput(points) {
                    detectTapGestures { o -> if (points.isNotEmpty()) probe = nearest(o.x) }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures { ch, _ -> if (points.isNotEmpty()) probe = nearest(ch.position.x) }
                }
                .semantics { contentDescription = "График: ${points.size} точек" }
        ) {
            val top = 12.dp.toPx(); val bottom = size.height - 20.dp.toPx()
            val inner = size.width - leftPadPx - rightPadPx
            fun px(p: LinePoint) = Offset(leftPadPx + p.x * inner, bottom - ((p.y - minY) / (maxY - minY)).toFloat() * (bottom - top))
            for (k in 0..3) {
                val y = top + (bottom - top) * k / 3f
                drawLine(c.rule, Offset(0f, y), Offset(size.width, y), 1f)
                val v = maxY - (maxY - minY) * k / 3
                val t = measurer.measure(format(v), label)
                drawText(t, topLeft = Offset(0f, y - t.size.height - 1.dp.toPx()))
            }
            if (target != null) {
                val gy = bottom - ((target - minY) / (maxY - minY)).toFloat() * (bottom - top)
                drawLine(c.olive, Offset(0f, gy), Offset(size.width, gy), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                val t = measurer.measure("$targetLabel ${format(target)}", label.copy(color = c.olive))
                drawText(t, topLeft = Offset(size.width - t.size.width, gy + 3.dp.toPx()))
            }
            if (points.size >= 2) {
                val path = Path()
                val count = (points.size * anim.value).coerceAtLeast(1f)
                points.forEachIndexed { i, p ->
                    if (i > count) return@forEachIndexed
                    val o = px(p)
                    if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                }
                drawPath(path, lineColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            val markerEvery = if (points.size > 40) points.size / 20 else 1
            points.forEachIndexed { i, p ->
                if (i % markerEvery != 0 && i != points.lastIndex) return@forEachIndexed
                val o = px(p)
                drawCircle(c.paper, 5.dp.toPx(), o)
                drawCircle(lineColor, 4.dp.toPx(), o)
            }
            if (startLabel != null) drawText(measurer.measure(startLabel, label), topLeft = Offset(0f, bottom + 4.dp.toPx()))
            if (endLabel != null) {
                val t = measurer.measure(endLabel, label)
                drawText(t, topLeft = Offset(size.width - t.size.width, bottom + 4.dp.toPx()))
            }
            probe?.let { i ->
                val o = px(points[i])
                drawLine(c.ink.copy(alpha = 0.5f), Offset(o.x, top), Offset(o.x, bottom), 1.dp.toPx())
                drawCircle(c.paper, 7.dp.toPx(), o); drawCircle(c.tomato, 5.dp.toPx(), o)
            }
        }
        probe?.takeIf { it in points.indices }?.let { i ->
            val inner = widthPx - leftPadPx - rightPadPx
            val x = leftPadPx + points[i].x * inner
            Tooltip(
                title = points[i].label, value = "${format(points[i].y)} $unit", note = null,
                modifier = Modifier.offset { IntOffset((x - 70.dp.toPx()).coerceIn(0f, (widthPx - 140.dp.toPx()).coerceAtLeast(0f)).roundToInt(), 0) },
            )
        }
    }
}

enum class DayStatus { NONE, UNDER, WITHIN, OVER }

/**
 * Adherence calendar: one cell per day. Status uses colour + glyph so it reads
 * without colour: within = olive square, over = tomato with "+", under = sand outline
 * with "−", no records = hairline.
 */
@Composable
fun AdherenceGrid(days: List<Pair<String, DayStatus>>, modifier: Modifier = Modifier, columns: Int = 7) {
    val c = Calora.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        days.chunked(columns).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { (lbl, s) ->
                    val (bg, fg, glyph) = when (s) {
                        DayStatus.WITHIN -> Triple(c.olive, c.paper, "")
                        DayStatus.OVER -> Triple(c.tomato, c.paper, "+")
                        DayStatus.UNDER -> Triple(c.sand, c.ink, "−")
                        DayStatus.NONE -> Triple(Color.Transparent, c.inkMute, "")
                    }
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).background(bg, Corners.control)
                            .then(if (s == DayStatus.NONE) Modifier.background(c.rule.copy(alpha = 0.35f), Corners.control) else Modifier)
                            .semantics { contentDescription = "$lbl: ${s.name}" },
                        contentAlignment = Alignment.Center,
                    ) { Text(glyph.ifEmpty { lbl }, style = Calora.type.label, color = fg, textAlign = TextAlign.Center) }
                }
                repeat(columns - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendSwatch(c.olive, "В цели ±10%")
            LegendSwatch(c.tomato, "Сверх (+)")
            LegendSwatch(c.sand, "Меньше (−)")
        }
    }
}

@Composable
fun LegendSwatch(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, Corners.control))
        Spacer(Modifier.width(6.dp))
        Text(text.uppercase(), style = Calora.type.label, color = Calora.colors.inkSoft)
    }
}

/** Composition strip: energy split P/F/C as three labelled segments with 2dp gaps. */
@Composable
fun EnergySplit(protein: Double, fat: Double, carbs: Double, modifier: Modifier = Modifier) {
    val c = Calora.colors
    val pk = protein * 4; val fk = fat * 9; val ck = carbs * 4
    val total = (pk + fk + ck).coerceAtLeast(1.0)
    val parts = listOf(Triple("Белки", pk, c.ink), Triple("Жиры", fk, c.olive), Triple("Углеводы", ck, c.tomato))
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEach { (_, v, col) ->
                if (v > 0) Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.01f)).height(10.dp).background(col))
            }
            if (pk + fk + ck <= 0) Box(Modifier.weight(1f).height(10.dp).background(c.sand))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            parts.forEach { (name, v, col) ->
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(col))
                        Spacer(Modifier.width(6.dp))
                        Text(name.uppercase(), style = Calora.type.label, color = c.inkSoft)
                    }
                    Text(Fmt.percent(v / total), style = Calora.type.figureSmall, color = c.ink)
                }
            }
        }
    }
}
