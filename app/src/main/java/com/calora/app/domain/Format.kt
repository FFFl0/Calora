package com.calora.app.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

val RU: Locale = Locale.forLanguageTag("ru-RU")

object Fmt {
    private val symbols = DecimalFormatSymbols(RU).apply { groupingSeparator = ' '; decimalSeparator = ',' }
    private val int = DecimalFormat("#,##0", symbols)
    private val one = DecimalFormat("#,##0.0", symbols)
    private val oneOpt = DecimalFormat("#,##0.#", symbols)

    /** 1420 → "1 420" (narrow no-break space, as in Russian typography). */
    fun kcal(v: Double): String = int.format(v.roundToInt())
    fun kcal(v: Int): String = int.format(v)
    fun grams(v: Double): String = if (v >= 10) int.format(v.roundToInt()) else oneOpt.format(v)
    fun weight(v: Double): String = one.format(v)
    fun decimal(v: Double): String = oneOpt.format(v)
    fun signed(raw: Double, digits: Int = 1): String {
        val v = if (digits == 0) raw.roundToInt().toDouble() else Math.round(raw * 10) / 10.0
        val s = if (digits == 0) int.format(abs(v).roundToInt()) else one.format(abs(v))
        return when { v > 0.0001 -> "+$s"; v < -0.0001 -> "−$s"; else -> s }
    }
    fun factor(v: Double): String = DecimalFormat("0.0#", symbols).format(v)
    fun percent(v: Double): String = "${(v * 100).roundToInt()}%"

    /** Accepts both "72,5" and "72.5". */
    fun parse(s: String): Double? = s.trim().replace(',', '.').replace(" ", "").replace(" ", "").toDoubleOrNull()

    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", RU)
    private val dayMonthShort = DateTimeFormatter.ofPattern("d MMM", RU)
    private val full = DateTimeFormatter.ofPattern("d MMMM yyyy", RU)

    fun dayMonth(d: LocalDate): String = d.format(dayMonth)
    fun dayMonthShort(d: LocalDate): String = d.format(dayMonthShort).replace(".", "")
    fun fullDate(d: LocalDate): String = d.format(full)
    fun weekday(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.FULL, RU).replaceFirstChar { it.titlecase(RU) }
    fun weekdayShort(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, RU).replaceFirstChar { it.titlecase(RU) }
    fun month(d: LocalDate): String = d.month.getDisplayName(TextStyle.FULL_STANDALONE, RU).replaceFirstChar { it.titlecase(RU) }

    fun relativeDay(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        today.plusDays(1) -> "Завтра"
        else -> weekday(d)
    }

    fun plural(n: Int, one: String, few: String, many: String): String {
        val m10 = n % 10; val m100 = n % 100
        return when {
            m10 == 1 && m100 != 11 -> one
            m10 in 2..4 && m100 !in 12..14 -> few
            else -> many
        }
    }
}
