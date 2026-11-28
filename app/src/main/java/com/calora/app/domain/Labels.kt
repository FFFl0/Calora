package com.calora.app.domain

import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.Goal
import com.calora.app.data.db.Meal
import com.calora.app.data.db.Sex
import java.time.LocalTime

val Meal.title: String get() = when (this) {
    Meal.BREAKFAST -> "Завтрак"; Meal.LUNCH -> "Обед"; Meal.DINNER -> "Ужин"; Meal.SNACK -> "Перекусы"
}
val Meal.index: String get() = "0${ordinal + 1}"

/** Meal suggested by the clock, used as the default when adding food. */
fun mealFor(time: LocalTime = LocalTime.now()): Meal = when (time.hour) {
    in 4..10 -> Meal.BREAKFAST
    in 11..15 -> Meal.LUNCH
    in 18..22 -> Meal.DINNER
    else -> Meal.SNACK
}

val Goal.title: String get() = when (this) {
    Goal.LOSE -> "Снижение веса"; Goal.MAINTAIN -> "Поддержание"; Goal.GAIN -> "Набор массы"
}
val Goal.short: String get() = when (this) { Goal.LOSE -> "−20%"; Goal.MAINTAIN -> "±0"; Goal.GAIN -> "+12%" }

val Sex.title: String get() = when (this) { Sex.FEMALE -> "Женский"; Sex.MALE -> "Мужской" }

val ActivityLevel.title: String get() = when (this) {
    ActivityLevel.SEDENTARY -> "Минимальная"
    ActivityLevel.LIGHT -> "Лёгкая"
    ActivityLevel.MODERATE -> "Средняя"
    ActivityLevel.HIGH -> "Высокая"
    ActivityLevel.ATHLETE -> "Очень высокая"
}
val ActivityLevel.hint: String get() = when (this) {
    ActivityLevel.SEDENTARY -> "Сидячая работа, почти нет тренировок"
    ActivityLevel.LIGHT -> "1–3 тренировки в неделю или много ходьбы"
    ActivityLevel.MODERATE -> "3–5 тренировок в неделю"
    ActivityLevel.HIGH -> "6–7 тренировок в неделю"
    ActivityLevel.ATHLETE -> "Физическая работа и ежедневный спорт"
}
