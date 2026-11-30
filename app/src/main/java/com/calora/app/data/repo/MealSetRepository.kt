package com.calora.app.data.repo

import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.MealSetEntity
import com.calora.app.data.db.MealSetItem
import com.calora.app.data.db.Meal
import com.calora.app.data.remote.Network
import com.calora.app.domain.Macros
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import java.util.UUID

/** A meal set with its items decoded. */
data class MealSet(val entity: MealSetEntity, val items: List<MealSetItem>) {
    val total: Macros get() = items.fold(Macros()) { a, i -> a + Macros.of(Macros(i.kcal100, i.protein100, i.fat100, i.carbs100), i.grams) }
}

/** "My usual breakfast": a saved combination of foods added to the diary in one tap. */
class MealSetRepository(private val db: CaloraDatabase, private val diary: DiaryRepository) {
    private val dao = db.mealSets()
    private val ser = ListSerializer(MealSetItem.serializer())

    fun observe(userId: String) = dao.observe(userId)

    fun decode(e: MealSetEntity) = MealSet(e, runCatching { Network.json.decodeFromString(ser, e.items) }.getOrDefault(emptyList()))

    suspend fun saveFrom(userId: String, name: String, entries: List<DiaryEntryEntity>) {
        require(name.isNotBlank()) { "Назовите набор" }
        require(entries.isNotEmpty()) { "В приёме пищи нет записей" }
        val items = entries.map { MealSetItem(it.foodId, it.name, it.brand, it.grams, it.kcal100, it.protein100, it.fat100, it.carbs100) }
        dao.upsert(MealSetEntity(UUID.randomUUID().toString(), userId, name.trim().take(60), Network.json.encodeToString(ser, items), System.currentTimeMillis()))
    }

    /** Adds every item of the set to [meal] on [date]; returns how many entries were added. */
    suspend fun apply(userId: String, set: MealSet, date: LocalDate, meal: Meal): Int {
        set.items.forEach { i ->
            diary.addRaw(userId, date, meal, i.name, i.grams, i.kcal100, i.protein100, i.fat100, i.carbs100, i.foodId, null, false, i.brand)
        }
        dao.upsert(set.entity.copy(usedAt = System.currentTimeMillis()))
        return set.items.size
    }

    suspend fun delete(id: String) = dao.delete(id)
}
