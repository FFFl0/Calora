package com.calora.app.data.catalog

import android.content.Context
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.remote.Network
import com.calora.app.domain.Macros
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

@Serializable
data class CatalogIngredient(val food: String, val grams: Double)

/** Photo attribution — required by the Creative Commons licences of the bundled photos. */
@Serializable
data class PhotoCredit(val author: String, val license: String, val source: String)

/**
 * A ready-made Calora recipe. [food] is the name of the catalogue row that represents
 * the dish; its nutrition per 100 g is derived from [ingredients] ÷ [yieldG].
 */
@Serializable
data class CatalogRecipe(
    val id: String,
    val food: String,
    val title: String,
    val time: String,
    val servings: Int,
    val yieldG: Double,
    val ingredients: List<CatalogIngredient>,
    val steps: List<String>,
    val tips: List<String> = emptyList(),
    val photo: String? = null,
    val credit: PhotoCredit? = null,
) {
    val photoUri: String? get() = photo?.let { "file:///android_asset/$it" }
    val servingG: Double get() = yieldG / servings
}

data class ResolvedIngredient(val name: String, val grams: Double, val per100: Macros, val foodId: String?) {
    val total get() = Macros.of(per100, grams)
}

/** Bundled ready-made recipes (assets/recipes.json). Loaded once, kept in memory. */
class RecipeCatalog(private val context: Context) {
    private val mutex = Mutex()
    private var cache: List<CatalogRecipe>? = null

    suspend fun all(): List<CatalogRecipe> = mutex.withLock {
        cache ?: withContext(Dispatchers.IO) {
            val text = context.assets.open("recipes.json").bufferedReader().use { it.readText() }
            Network.json.decodeFromString(ListSerializer(CatalogRecipe.serializer()), text)
        }.also { cache = it }
    }

    suspend fun forFood(food: FoodEntity): CatalogRecipe? =
        if (food.userId != null) null else all().firstOrNull { it.food == food.name }

    /** Ingredients with nutrition taken from the catalogue rows. */
    fun resolve(recipe: CatalogRecipe, byName: (String) -> FoodEntity?): List<ResolvedIngredient> =
        recipe.ingredients.map { i ->
            val f = byName(i.food)
            ResolvedIngredient(i.food, i.grams, f?.let { Macros(it.kcal100, it.protein100, it.fat100, it.carbs100) } ?: Macros(), f?.id)
        }
}
