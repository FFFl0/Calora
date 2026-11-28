package com.calora.app.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.calora.app.R
import com.calora.app.data.db.CaloraDatabase
import com.calora.app.domain.Fmt
import com.calora.app.domain.title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ExportRepository(private val context: Context, private val db: CaloraDatabase) {

    /** Full diary + weight history as one CSV (UTF-8 with BOM so Excel opens Cyrillic correctly). */
    suspend fun exportCsv(userId: String, target: Uri): Int = withContext(Dispatchers.IO) {
        val entries = db.diary().all(userId)
        val weights = db.weights().all(userId)
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val zone = ZoneId.systemDefault()
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        context.contentResolver.openOutputStream(target)?.bufferedWriter(Charsets.UTF_8)?.use { w ->
            w.write("﻿")
            w.write("type;date;time;meal;name;brand;grams;kcal;protein_g;fat_g;carbs_g;estimated;weight_kg\n")
            for (e in entries) {
                val t = Instant.ofEpochMilli(e.eatenAt).atZone(zone).toLocalTime().format(time)
                w.write(listOf(
                    "food", LocalDate.ofEpochDay(e.date).toString(), t, e.meal.title, q(e.name), q(e.brand),
                    Fmt.decimal(e.grams), Fmt.decimal(e.kcal), Fmt.decimal(e.protein), Fmt.decimal(e.fat), Fmt.decimal(e.carbs),
                    if (e.estimated) "1" else "0", "",
                ).joinToString(";")); w.write("\n")
            }
            for (x in weights) {
                w.write(listOf("weight", LocalDate.ofEpochDay(x.date).toString(), "", "", q(x.note), "", "", "", "", "", "", "", Fmt.decimal(x.weightKg)).joinToString(";"))
                w.write("\n")
            }
        } ?: error("Не удалось открыть файл для записи")
        entries.size + weights.size
    }

    /** A4 report: period summary, daily table and a calorie bar chart. Premium. */
    suspend fun exportPdf(userId: String, from: LocalDate, to: LocalDate, target: Uri, userName: String) = withContext(Dispatchers.IO) {
        val profile = db.profiles().get(userId)
        val totals = db.diary().totals(userId, from.toEpochDay(), to.toEpochDay()).associateBy { it.date }
        val weights = db.weights().all(userId).filter { it.date in from.toEpochDay()..to.toEpochDay() }
        val goal = profile?.kcalTarget ?: 2000

        val manrope = ResourcesCompat.getFont(context, R.font.manrope_semibold) ?: Typeface.DEFAULT_BOLD
        val manropeLight = ResourcesCompat.getFont(context, R.font.manrope_light) ?: Typeface.DEFAULT
        val inter = ResourcesCompat.getFont(context, R.font.inter_regular) ?: Typeface.DEFAULT
        val mono = ResourcesCompat.getFont(context, R.font.plexmono_regular) ?: Typeface.MONOSPACE
        val ink = Color.parseColor("#252720"); val olive = Color.parseColor("#78836A")
        val tomato = Color.parseColor("#D8795B"); val sand = Color.parseColor("#E6E0D3"); val mute = Color.parseColor("#8E8F86")

        val doc = PdfDocument()
        val pageW = 595; val pageH = 842; val m = 48f
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        var c = page.canvas
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        fun text(s: String, x: Float, y: Float, tf: Typeface, size: Float, color: Int = ink, align: Paint.Align = Paint.Align.LEFT) {
            p.typeface = tf; p.textSize = size; p.color = color; p.textAlign = align; p.style = Paint.Style.FILL
            c.drawText(s, x, y, p)
        }
        fun rule(y: Float, color: Int = ink, w: Float = 0.6f) { p.color = color; p.strokeWidth = w; c.drawLine(m, y, pageW - m, y, p) }

        text("CALORA", m, 64f, mono, 9f, mute)
        text("Отчёт о питании", m, 100f, manrope, 26f)
        text("${Fmt.fullDate(from)} — ${Fmt.fullDate(to)} · $userName", m, 122f, inter, 10f, mute)
        rule(140f)

        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        val logged = days.mapNotNull { totals[it.toEpochDay()] }
        val avg = if (logged.isEmpty()) 0.0 else logged.sumOf { it.kcal } / logged.size
        val within = logged.count { it.kcal in goal * 0.9..goal * 1.1 }
        val avgP = if (logged.isEmpty()) 0.0 else logged.sumOf { it.protein } / logged.size
        val wDelta = if (weights.size >= 2) weights.last().weightKg - weights.first().weightKg else null

        val cols = listOf(
            "СРЕДНЕЕ, ККАЛ" to Fmt.kcal(avg), "ДНЕЙ С ЗАПИСЯМИ" to "${logged.size}/${days.size}",
            "В ПРЕДЕЛАХ ЦЕЛИ" to "$within", "ВЕС, КГ" to (wDelta?.let { Fmt.signed(it) } ?: "—"),
        )
        val colW = (pageW - 2 * m) / 4
        cols.forEachIndexed { i, (k, v) ->
            text(k, m + i * colW, 166f, mono, 7.5f, mute)
            text(v, m + i * colW, 200f, manropeLight, 24f)
        }
        text("Средний белок: ${Fmt.grams(avgP)} г при цели ${profile?.proteinG ?: "—"} г · дневная цель ${Fmt.kcal(goal)} ккал", m, 224f, inter, 9f, mute)

        // Bar chart
        val chartTop = 250f; val chartBottom = 400f
        rule(chartBottom, ink, 0.8f)
        val maxV = maxOf(goal.toDouble() * 1.3, logged.maxOfOrNull { it.kcal } ?: 0.0)
        val bw = (pageW - 2 * m) / days.size
        days.forEachIndexed { i, d ->
            val v = totals[d.toEpochDay()]?.kcal ?: 0.0
            val h = ((v / maxV) * (chartBottom - chartTop)).toFloat()
            p.color = if (v > goal * 1.1) tomato else if (v > 0) olive else sand
            c.drawRect(m + i * bw + bw * 0.18f, chartBottom - h, m + (i + 1) * bw - bw * 0.18f, chartBottom, p)
        }
        val gy = chartBottom - ((goal / maxV) * (chartBottom - chartTop)).toFloat()
        p.color = ink; p.strokeWidth = 0.6f; p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 3f), 0f)
        c.drawLine(m, gy, pageW - m, gy, p); p.pathEffect = null
        text("цель ${Fmt.kcal(goal)}", pageW - m, gy - 4, mono, 7f, ink, Paint.Align.RIGHT)

        // Table
        var y = 440f
        fun header() {
            listOf("ДАТА", "ККАЛ", "Б", "Ж", "У", "ЗАПИСЕЙ").forEachIndexed { i, h ->
                text(h, if (i == 0) m else m + 150 + (i - 1) * 70f, y, mono, 7.5f, mute)
            }
            y += 8; rule(y, ink, 0.5f); y += 16
        }
        header()
        for (d in days) {
            if (y > pageH - 60) {
                doc.finishPage(page); pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create()); c = page.canvas; y = 64f; header()
            }
            val t = totals[d.toEpochDay()]
            text("${Fmt.weekdayShort(d)}, ${Fmt.dayMonth(d)}", m, y, inter, 9f)
            val vals = if (t == null) listOf("—", "—", "—", "—", "0") else listOf(
                Fmt.kcal(t.kcal), Fmt.grams(t.protein), Fmt.grams(t.fat), Fmt.grams(t.carbs), "${t.entries}",
            )
            vals.forEachIndexed { i, v ->
                val over = i == 0 && t != null && t.kcal > goal * 1.1
                text(v, m + 150 + i * 70f, y, inter, 9f, if (over) tomato else ink)
            }
            y += 6; rule(y, sand, 0.5f); y += 14
        }
        text("Калорийность по фото — оценка. Данные введены пользователем в Calora.", m, pageH - 32f, inter, 7.5f, mute)
        doc.finishPage(page)
        context.contentResolver.openOutputStream(target)?.use { doc.writeTo(it) } ?: error("Не удалось открыть файл")
        doc.close()
        logged.size
    }
}
