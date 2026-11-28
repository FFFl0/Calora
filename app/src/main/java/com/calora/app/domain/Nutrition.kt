package com.calora.app.domain

import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.Goal
import com.calora.app.data.db.Sex
import kotlin.math.roundToInt

data class Macros(val kcal: Double = 0.0, val protein: Double = 0.0, val fat: Double = 0.0, val carbs: Double = 0.0) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, fat + o.fat, carbs + o.carbs)
    operator fun times(k: Double) = Macros(kcal * k, protein * k, fat * k, carbs * k)

    companion object {
        /** Nutrition for [grams] of a food described per 100 g. */
        fun of(per100: Macros, grams: Double) = per100 * (grams / 100.0)
    }
}

data class Targets(val kcal: Int, val protein: Int, val fat: Int, val carbs: Int)

/**
 * Energy targets.
 *  BMR — Mifflin–St Jeor (1990), the most accurate predictive equation for
 *        non-obese and obese adults in validation studies.
 *  TDEE — BMR × physical-activity factor.
 *  Goal — ±15–20 % adjustment, floored so the target never drops below a safe minimum.
 *  Macros — protein by body weight, fat as a share of energy, carbs take the rest.
 */
object NutritionCalculator {
    fun bmr(sex: Sex, age: Int, heightCm: Double, weightKg: Double): Double {
        val base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * age
        return if (sex == Sex.MALE) base + 5 else base - 161
    }

    fun tdee(sex: Sex, age: Int, heightCm: Double, weightKg: Double, activity: ActivityLevel) =
        bmr(sex, age, heightCm, weightKg) * activity.factor

    fun targets(sex: Sex, age: Int, heightCm: Double, weightKg: Double, activity: ActivityLevel, goal: Goal): Targets {
        val tdee = tdee(sex, age, heightCm, weightKg, activity)
        val raw = when (goal) {
            Goal.LOSE -> tdee * 0.80
            Goal.MAINTAIN -> tdee
            Goal.GAIN -> tdee * 1.12
        }
        val floor = if (sex == Sex.MALE) 1500.0 else 1200.0
        val kcal = roundTo(maxOf(raw, floor), 10)
        val proteinPerKg = when (goal) { Goal.LOSE -> 1.8; Goal.MAINTAIN -> 1.5; Goal.GAIN -> 1.8 }
        val protein = (weightKg * proteinPerKg).roundToInt().coerceIn(50, 260)
        val fat = (kcal * 0.28 / 9.0).roundToInt().coerceAtLeast(35)
        val carbs = ((kcal - protein * 4 - fat * 9) / 4.0).roundToInt().coerceAtLeast(50)
        return Targets(kcal, protein, fat, carbs)
    }

    /** Energy from macros (Atwater factors), used to sanity-check manual input. */
    fun atwater(protein: Double, fat: Double, carbs: Double) = protein * 4 + fat * 9 + carbs * 4

    fun bmi(heightCm: Double, weightKg: Double): Double {
        val m = heightCm / 100.0
        return if (m <= 0) 0.0 else weightKg / (m * m)
    }

    private fun roundTo(v: Double, step: Int) = ((v / step).roundToInt() * step)
}
