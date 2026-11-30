package com.calora.app.data.repo

import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.WeightEntity
import java.time.LocalDate
import java.util.UUID

class WeightRepository(private val db: CaloraDatabase) {
    private val dao = db.weights()

    fun observe(userId: String) = dao.observeAll(userId)
    suspend fun all(userId: String) = dao.all(userId)

    /** One measurement per day: logging again on the same date replaces it. */
    suspend fun log(userId: String, date: LocalDate, kg: Double, note: String = ""): WeightEntity {
        require(kg in 25.0..350.0) { "Вес должен быть от 25 до 350 кг" }
        require(!date.isAfter(LocalDate.now())) { "Нельзя записать вес в будущем" }
        val existing = dao.onDate(userId, date.toEpochDay())
        val w = WeightEntity(
            id = existing?.id ?: UUID.randomUUID().toString(), userId = userId, date = date.toEpochDay(),
            weightKg = kg, note = note.trim().take(200), updatedAt = System.currentTimeMillis(),
        )
        dao.upsert(w)
        return w
    }

    suspend fun hasOnDate(userId: String, date: LocalDate) = dao.onDate(userId, date.toEpochDay()) != null

    suspend fun delete(w: WeightEntity) = dao.upsert(w.copy(deleted = true, dirty = true, updatedAt = System.currentTimeMillis()))
    suspend fun restore(w: WeightEntity) = dao.upsert(w.copy(deleted = false, dirty = true, updatedAt = System.currentTimeMillis()))
}
