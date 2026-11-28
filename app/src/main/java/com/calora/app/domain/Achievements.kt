package com.calora.app.domain

import com.calora.app.data.db.Goal
import com.calora.app.data.db.WeightEntity
import java.time.LocalDate
import kotlin.math.abs

data class Achievement(
    val id: String,
    val title: String,
    val detail: String,
    val achievedOn: LocalDate?,
    /** 0..1 progress toward the milestone when not yet achieved. */
    val progress: Float,
)

/**
 * Milestones derived purely from the user's own records — nothing is granted
 * that the data does not support.
 */
object Achievements {
    fun compute(
        weights: List<WeightEntity>,
        loggedDates: List<Long>,
        goal: Goal,
        targetWeight: Double,
    ): List<Achievement> {
        val out = mutableListOf<Achievement>()
        val sortedW = weights.sortedBy { it.date }
        val first = sortedW.firstOrNull()

        out += Achievement(
            "first_weight", "Первая точка", "Записан первый вес",
            first?.let { LocalDate.ofEpochDay(it.date) }, if (first != null) 1f else 0f,
        )

        // Weight change milestones in the direction of the goal.
        if (first != null && goal != Goal.MAINTAIN) {
            val dir = if (goal == Goal.LOSE) -1 else 1
            for (step in listOf(1.0, 3.0, 5.0, 10.0)) {
                val reached = sortedW.firstOrNull { (it.weightKg - first.weightKg) * dir >= step }
                val best = sortedW.maxOfOrNull { (it.weightKg - first.weightKg) * dir } ?: 0.0
                out += Achievement(
                    "delta_$step",
                    "${if (dir < 0) "−" else "+"}${Fmt.decimal(step)} кг",
                    if (dir < 0) "Минус ${Fmt.decimal(step)} кг от старта" else "Плюс ${Fmt.decimal(step)} кг от старта",
                    reached?.let { LocalDate.ofEpochDay(it.date) },
                    (best / step).toFloat().coerceIn(0f, 1f),
                )
            }
            val goalReached = sortedW.firstOrNull { (it.weightKg - targetWeight) * dir >= 0 }
            val total = abs(targetWeight - first.weightKg).coerceAtLeast(0.1)
            val last = sortedW.last()
            out += Achievement(
                "goal_weight", "Цель достигнута", "Целевой вес ${Fmt.weight(targetWeight)} кг",
                goalReached?.let { LocalDate.ofEpochDay(it.date) },
                ((last.weightKg - first.weightKg) * dir / total).toFloat().coerceIn(0f, 1f),
            )
        }

        // Logging streaks (consecutive days with at least one diary entry).
        val days = loggedDates.sorted()
        for (len in listOf(3, 7, 30)) {
            var run = 0; var best = 0; var prev: Long? = null; var achievedAt: Long? = null
            for (d in days) {
                run = if (prev != null && d == prev + 1) run + 1 else 1
                if (run > best) best = run
                if (achievedAt == null && run >= len) achievedAt = d
                prev = d
            }
            out += Achievement(
                "streak_$len", "$len ${Fmt.plural(len, "день", "дня", "дней")} подряд",
                "Дневник заполнен $len ${Fmt.plural(len, "день", "дня", "дней")} без пропусков",
                achievedAt?.let { LocalDate.ofEpochDay(it) }, (best.toFloat() / len).coerceIn(0f, 1f),
            )
        }
        out += Achievement(
            "days_50", "50 дней с Calora", "50 дней с записями в дневнике",
            if (days.size >= 50) LocalDate.ofEpochDay(days[49]) else null, (days.size / 50f).coerceIn(0f, 1f),
        )
        return out
    }
}
