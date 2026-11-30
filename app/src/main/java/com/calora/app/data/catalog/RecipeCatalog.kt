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

/**
 * [food] names a catalogue row for bundled recipes. Community recipes carry their
 * own per-100 g values ([kcal100]…), since authors may use products of their own.
 */
@Serializable
data class CatalogIngredient(
    val food: String, val grams: Double,
    val kcal100: Double? = null, val protein100: Double? = null, val fat100: Double? = null, val carbs100: Double? = null,
)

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
    /** Community recipes: the catalogue row representing the dish, and who wrote it. */
    val foodId: String? = null,
    val author: String? = null,
    val likes: Int = 0,
    val updatedAt: Long = 0,
    /** Bundled recipes: breakfast, soup, salad, main, fastfood. */
    val tags: List<String> = emptyList(),
) {
    /** "1 ч 40 мин" → 100; null when unknown. */
    val minutes: Int? get() {
        if (time.isBlank()) return null
        val h = Regex("(\\d+)\\s*ч").find(time)?.groupValues?.get(1)?.toInt() ?: 0
        val m = Regex("(\\d+)\\s*мин").find(time)?.groupValues?.get(1)?.toInt() ?: 0
        return (h * 60 + m).takeIf { it > 0 }
    }
    val community: Boolean get() = foodId != null
    val photoUri: String? get() = photo?.let { if (it.startsWith("http")) it else "file:///android_asset/$it" }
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

    /** Approved community recipes (kept by CommunityRepository). */
    @Volatile var community: List<CatalogRecipe> = emptyList()

    suspend fun forFood(food: FoodEntity): CatalogRecipe? = when {
        food.source == com.calora.app.data.db.FoodSource.COMMUNITY -> community.firstOrNull { it.foodId == food.id }
        food.userId != null -> null
        else -> all().firstOrNull { it.food == food.name }
    }

    /** Ingredients with nutrition taken from the catalogue rows. */
    fun resolve(recipe: CatalogRecipe, byName: (String) -> FoodEntity?): List<ResolvedIngredient> =
        recipe.ingredients.map { i ->
            if (i.kcal100 != null) return@map ResolvedIngredient(i.food, i.grams, Macros(i.kcal100, i.protein100 ?: 0.0, i.fat100 ?: 0.0, i.carbs100 ?: 0.0), null)
            val f = byName(i.food)
            ResolvedIngredient(i.food, i.grams, f?.let { Macros(it.kcal100, it.protein100, it.fat100, it.carbs100) } ?: Macros(), f?.id)
        }
}
