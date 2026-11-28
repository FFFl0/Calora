package com.calora.app.data.repo

import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.Goal
import com.calora.app.data.db.ProfileEntity
import com.calora.app.data.db.Sex
import com.calora.app.domain.NutritionCalculator

data class BodyData(
    val sex: Sex, val age: Int, val heightCm: Double, val weightKg: Double,
    val targetWeightKg: Double, val activity: ActivityLevel, val goal: Goal,
)

object ProfileValidation {
    fun validate(b: BodyData): String? = when {
        b.age !in 14..100 -> "Возраст — от 14 до 100 лет"
        b.heightCm !in 120.0..230.0 -> "Рост — от 120 до 230 см"
        b.weightKg !in 30.0..300.0 -> "Вес — от 30 до 300 кг"
        b.targetWeightKg !in 30.0..300.0 -> "Целевой вес — от 30 до 300 кг"
        b.goal == Goal.LOSE && b.targetWeightKg >= b.weightKg -> "Для снижения целевой вес должен быть меньше текущего"
        b.goal == Goal.GAIN && b.targetWeightKg <= b.weightKg -> "Для набора целевой вес должен быть больше текущего"
        else -> null
    }
}

class ProfileRepository(private val db: CaloraDatabase) {
    private val dao = db.profiles()

    fun observe(userId: String) = dao.observe(userId)
    suspend fun get(userId: String) = dao.get(userId)

    suspend fun saveBody(userId: String, b: BodyData, keepManualTargets: Boolean = true) {
        ProfileValidation.validate(b)?.let { throw IllegalArgumentException(it) }
        val cur = dao.get(userId)
        val t = NutritionCalculator.targets(b.sex, b.age, b.heightCm, b.weightKg, b.activity, b.goal)
        val manual = keepManualTargets && cur != null && !cur.autoTargets
        dao.upsert(
            ProfileEntity(
                userId = userId, sex = b.sex, age = b.age, heightCm = b.heightCm,
                startWeightKg = cur?.startWeightKg ?: b.weightKg, targetWeightKg = b.targetWeightKg,
                activity = b.activity, goal = b.goal,
                kcalTarget = if (manual) cur!!.kcalTarget else t.kcal,
                proteinG = if (manual) cur!!.proteinG else t.protein,
                fatG = if (manual) cur!!.fatG else t.fat,
                carbsG = if (manual) cur!!.carbsG else t.carbs,
                autoTargets = !manual, updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** Manual override of the daily norms. */
    suspend fun setTargets(userId: String, kcal: Int, protein: Int, fat: Int, carbs: Int) {
        require(kcal in 800..6000) { "Калории — от 800 до 6000 ккал" }
        require(protein in 20..400 && fat in 10..300 && carbs in 0..900) { "Проверьте значения БЖУ" }
        val cur = dao.get(userId) ?: error("Профиль не заполнен")
        dao.upsert(cur.copy(kcalTarget = kcal, proteinG = protein, fatG = fat, carbsG = carbs, autoTargets = false, updatedAt = System.currentTimeMillis(), dirty = true))
    }

    suspend fun resetAutoTargets(userId: String, currentWeight: Double) {
        val cur = dao.get(userId) ?: return
        val t = NutritionCalculator.targets(cur.sex, cur.age, cur.heightCm, currentWeight, cur.activity, cur.goal)
        dao.upsert(cur.copy(kcalTarget = t.kcal, proteinG = t.protein, fatG = t.fat, carbsG = t.carbs, autoTargets = true, updatedAt = System.currentTimeMillis(), dirty = true))
    }

    /** Keeps automatic targets in step with the newest weigh-in. */
    suspend fun onWeightLogged(userId: String, latestKg: Double) {
        val cur = dao.get(userId) ?: return
        if (cur.autoTargets) resetAutoTargets(userId, latestKg)
    }
}
