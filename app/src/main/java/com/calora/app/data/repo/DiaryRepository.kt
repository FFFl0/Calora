package com.calora.app.data.repo

import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.DayLogEntity
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.Meal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

class DiaryRepository(private val db: CaloraDatabase) {
    private val diary = db.diary()
    private val logs = db.dayLogs()

    fun observeDay(userId: String, date: LocalDate) = diary.observeDay(userId, date.toEpochDay())
    fun observeEntry(id: String) = diary.observe(id)
    suspend fun entryOnce(id: String) = diary.byId(id)
    fun observeTotals(userId: String, from: LocalDate, to: LocalDate) = diary.observeTotals(userId, from.toEpochDay(), to.toEpochDay())
    suspend fun totals(userId: String, from: LocalDate, to: LocalDate) = diary.totals(userId, from.toEpochDay(), to.toEpochDay())
    fun observeRecent(userId: String) = diary.observeRecent(userId)
    fun observeDayLog(userId: String, date: LocalDate) = logs.observe(userId, date.toEpochDay())
    fun observeDayLogs(userId: String, from: LocalDate, to: LocalDate) = logs.observeRange(userId, from.toEpochDay(), to.toEpochDay())
    suspend fun dayOnce(userId: String, date: LocalDate) = diary.day(userId, date.toEpochDay())
    suspend fun loggedDates(userId: String) = diary.loggedDates(userId)
    suspend fun all(userId: String) = diary.all(userId)

    /** Timestamp for an entry on [date]: now if today, otherwise a typical time for the meal. */
    private fun eatenAt(date: LocalDate, meal: Meal): Long {
        val zone = ZoneId.systemDefault()
        if (date == LocalDate.now()) return System.currentTimeMillis()
        val hour = when (meal) { Meal.BREAKFAST -> 8; Meal.LUNCH -> 13; Meal.DINNER -> 19; Meal.SNACK -> 16 }
        return LocalDateTime.of(date.year, date.month, date.dayOfMonth, hour, 0).atZone(zone).toInstant().toEpochMilli()
    }

    suspend fun add(
        userId: String, date: LocalDate, meal: Meal, food: FoodEntity, grams: Double,
        photoUri: String? = null, estimated: Boolean = false,
    ): DiaryEntryEntity {
        require(grams > 0 && grams <= 5000) { "Вес должен быть от 1 до 5000 г" }
        val now = System.currentTimeMillis()
        val e = DiaryEntryEntity(
            id = UUID.randomUUID().toString(), userId = userId, date = date.toEpochDay(), meal = meal,
            foodId = food.id, name = food.name, brand = food.brand, grams = grams,
            kcal100 = food.kcal100, protein100 = food.protein100, fat100 = food.fat100, carbs100 = food.carbs100,
            photoUri = photoUri, estimated = estimated, eatenAt = eatenAt(date, meal), updatedAt = now,
        )
        diary.upsert(e)
        return e
    }

    /** Free-form entry (e.g. a photo-estimated ingredient that is not in the catalogue). */
    suspend fun addRaw(
        userId: String, date: LocalDate, meal: Meal, name: String, grams: Double,
        kcal100: Double, p100: Double, f100: Double, c100: Double, foodId: String?, photoUri: String?, estimated: Boolean,
        brand: String = "",
    ) {
        val now = System.currentTimeMillis()
        diary.upsert(
            DiaryEntryEntity(
                id = UUID.randomUUID().toString(), userId = userId, date = date.toEpochDay(), meal = meal,
                foodId = foodId, name = name, brand = brand, grams = grams, kcal100 = kcal100, protein100 = p100, fat100 = f100,
                carbs100 = c100, photoUri = photoUri, estimated = estimated, eatenAt = eatenAt(date, meal), updatedAt = now,
            )
        )
    }

    suspend fun update(entry: DiaryEntryEntity, grams: Double, meal: Meal) {
        require(grams > 0 && grams <= 5000) { "Вес должен быть от 1 до 5000 г" }
        diary.upsert(entry.copy(grams = grams, meal = meal, updatedAt = System.currentTimeMillis(), dirty = true))
    }

    suspend fun delete(entry: DiaryEntryEntity) =
        diary.upsert(entry.copy(deleted = true, updatedAt = System.currentTimeMillis(), dirty = true))

    suspend fun restore(entry: DiaryEntryEntity) =
        diary.upsert(entry.copy(deleted = false, updatedAt = System.currentTimeMillis(), dirty = true))

    /** Copies every entry of [from] into [to] (same meals). Returns the number copied. */
    suspend fun copyDay(userId: String, from: LocalDate, to: LocalDate): Int {
        val src = diary.day(userId, from.toEpochDay())
        val now = System.currentTimeMillis()
        diary.upsertAll(src.map {
            it.copy(id = UUID.randomUUID().toString(), date = to.toEpochDay(), eatenAt = eatenAt(to, it.meal), updatedAt = now, dirty = true, photoUri = null)
        })
        return src.size
    }

    suspend fun setActivity(userId: String, date: LocalDate, kcal: Int) {
        require(kcal in 0..6000) { "Активность — от 0 до 6000 ккал" }
        val cur = logs.get(userId, date.toEpochDay())
        logs.upsert((cur ?: DayLogEntity(userId, date.toEpochDay(), updatedAt = 0)).copy(activityKcal = kcal, updatedAt = System.currentTimeMillis(), dirty = true))
    }

    /** Values read from Health Connect; [activeKcal] replaces the day's activity only when known. */
    suspend fun setHealth(userId: String, date: LocalDate, steps: Int, activeKcal: Int?) {
        val cur = logs.get(userId, date.toEpochDay())
        val base = cur ?: DayLogEntity(userId, date.toEpochDay(), updatedAt = 0)
        val next = base.copy(steps = steps, activityKcal = activeKcal ?: base.activityKcal)
        if (next != base) logs.upsert(next.copy(updatedAt = System.currentTimeMillis(), dirty = true))
    }

    /** Adds (or with a negative value removes) water, in millilitres, clamped to 0..10 l. */
    suspend fun addWater(userId: String, date: LocalDate, deltaMl: Int) {
        val cur = logs.get(userId, date.toEpochDay())
        val base = cur ?: DayLogEntity(userId, date.toEpochDay(), updatedAt = 0)
        logs.upsert(base.copy(waterMl = (base.waterMl + deltaMl).coerceIn(0, 10_000), updatedAt = System.currentTimeMillis(), dirty = true))
    }

    suspend fun setNote(userId: String, date: LocalDate, note: String) {
        val cur = logs.get(userId, date.toEpochDay())
        logs.upsert((cur ?: DayLogEntity(userId, date.toEpochDay(), updatedAt = 0)).copy(note = note.take(500), updatedAt = System.currentTimeMillis(), dirty = true))
    }
}

