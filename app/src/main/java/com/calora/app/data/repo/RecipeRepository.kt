package com.calora.app.data.repo

import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.FoodSource
import com.calora.app.data.db.RecipeEntity
import com.calora.app.data.db.RecipeIngredientEntity
import com.calora.app.data.db.RecipeWithIngredients
import java.util.UUID

data class IngredientDraft(val foodId: String?, val name: String, val grams: Double, val kcal100: Double, val p100: Double, val f100: Double, val c100: Double)

class RecipeLimitReached : Exception("В бесплатной версии можно сохранить до ${RecipeRepository.FREE_LIMIT} рецептов")

class RecipeRepository(private val db: CaloraDatabase) {
    private val dao = db.recipes()

    fun observeAll(userId: String) = dao.observeAll(userId)

    suspend fun load(id: String): RecipeWithIngredients? {
        val r = dao.byId(id) ?: return null
        return RecipeWithIngredients(r, dao.ingredients(id))
    }

    /**
     * Saves a recipe and (re)generates the catalogue food that represents it.
     * Nutrition per 100 g = Σ ingredient nutrition ÷ cooked yield × 100,
     * so water loss during cooking is accounted for by the yield the user weighs.
     */
    suspend fun save(
        userId: String, existingId: String?, name: String, ingredients: List<IngredientDraft>,
        yieldG: Double?, servings: Int, instructions: String, premium: Boolean,
        photoUri: String? = null,
    ): RecipeEntity {
        require(name.isNotBlank()) { "Назовите рецепт" }
        require(ingredients.isNotEmpty()) { "Добавьте хотя бы один ингредиент" }
        require(servings in 1..50) { "Порций — от 1 до 50" }
        if (existingId == null && !premium && dao.count(userId) >= FREE_LIMIT) throw RecipeLimitReached()

        val rawWeight = ingredients.sumOf { it.grams }
        val yieldWeight = yieldG?.takeIf { it > 0 } ?: rawWeight
        require(yieldWeight in 10.0..20000.0) { "Проверьте вес готового блюда" }

        val kcal = ingredients.sumOf { it.kcal100 * it.grams / 100 }
        val p = ingredients.sumOf { it.p100 * it.grams / 100 }
        val f = ingredients.sumOf { it.f100 * it.grams / 100 }
        val c = ingredients.sumOf { it.c100 * it.grams / 100 }
        val k = 100.0 / yieldWeight

        val id = existingId ?: UUID.randomUUID().toString()
        val existing = existingId?.let { dao.byId(it) }
        val foodId = existing?.foodId ?: "recipe-$id"
        val now = System.currentTimeMillis()
        db.foods().upsert(
            FoodEntity(
                id = foodId, userId = userId, name = name.trim(), kcal100 = kcal * k, protein100 = p * k,
                fat100 = f * k, carbs100 = c * k, servingG = yieldWeight / servings, category = "Мои рецепты",
                source = FoodSource.RECIPE, imageUrl = photoUri, updatedAt = now, dirty = true,
            ).withKey()
        )
        val recipe = RecipeEntity(id, userId, name.trim(), yieldWeight, servings, instructions.trim(), foodId, now, photoUri = photoUri)
        dao.replace(recipe, ingredients.map {
            RecipeIngredientEntity(UUID.randomUUID().toString(), id, it.foodId, it.name, it.grams, it.kcal100, it.p100, it.f100, it.c100)
        })
        return recipe
    }

    suspend fun delete(id: String) {
        val r = dao.byId(id) ?: return
        val now = System.currentTimeMillis()
        dao.upsert(r.copy(deleted = true, updatedAt = now, dirty = true))
        db.foods().byId(r.foodId)?.let { db.foods().upsert(it.copy(deleted = true, updatedAt = now, dirty = true)) }
    }

    companion object { const val FREE_LIMIT = 3 }
}
