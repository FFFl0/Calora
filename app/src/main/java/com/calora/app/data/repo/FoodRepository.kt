package com.calora.app.data.repo

import android.content.Context
import com.calora.app.data.catalog.RecipeCatalog
import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.FavoriteEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.FoodSource
import com.calora.app.data.remote.Network
import com.calora.app.data.remote.OffProduct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.util.UUID

data class FoodSearchResult(
    val local: List<FoodEntity>,
    val online: List<FoodEntity>,
    val onlineError: String?,
)

fun searchKeyOf(name: String, nameEn: String, brand: String) =
    "$name $nameEn $brand".lowercase().replace('ё', 'е').replace(Regex("\\s+"), " ").trim()

fun FoodEntity.withKey() = copy(searchKey = searchKeyOf(name, nameEn, brand))

class FoodRepository(private val context: Context, private val db: CaloraDatabase, private val catalog: RecipeCatalog) {
    private val foods = db.foods()
    private val seedMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Loads the bundled reference catalogue and applies the ready-made recipes.
     * Re-runs whenever [SEED_VERSION] grows; rows keep stable ids ("seed-NNNN" by line),
     * so new foods are only ever appended to the CSV.
     */
    suspend fun ensureSeeded() = withContext(Dispatchers.IO) { seedMutex.withLock {
        val prefs = context.getSharedPreferences("calora_seed", Context.MODE_PRIVATE)
        if (prefs.getInt("version", 0) >= SEED_VERSION && foods.seedCount() > 0) return@withLock
        val now = System.currentTimeMillis()
        // Product photos are bundled as assets/foods/NNN.jpg, NNN = 1-based row number in the CSV.
        val photos = context.assets.list("foods")?.toSet().orEmpty()
        val rows = context.assets.open("foods_seed.csv").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith("#") }.mapIndexedNotNull { i, line ->
                val p = line.split(';')
                if (p.size < 8) return@mapIndexedNotNull null
                FoodEntity(
                    id = "seed-%04d".format(i), userId = null, name = p[0], nameEn = p[1], category = p[2],
                    kcal100 = p[3].toDouble(), protein100 = p[4].toDouble(), fat100 = p[5].toDouble(),
                    carbs100 = p[6].toDouble(), servingG = p[7].toDouble(), source = FoodSource.SEED, updatedAt = now,
                    imageUrl = "%03d.jpg".format(i + 1).takeIf { it in photos }?.let { "file:///android_asset/foods/$it" },
                ).withKey()
            }.toList()
        }
        foods.upsertAll(rows)
        applyCatalog(rows.associateBy { it.name }, now)
        prefs.edit().putInt("version", SEED_VERSION).apply()
    } }

    /** Ready-made dishes: nutrition = Σ ingredients ÷ cooked yield; the photo becomes the food image. */
    private suspend fun applyCatalog(byName: Map<String, FoodEntity>, now: Long) {
        val updated = catalog.all().mapNotNull { r ->
            val dish = byName[r.food] ?: return@mapNotNull null
            val parts = catalog.resolve(r) { byName[it] }
            val k = 100.0 / r.yieldG
            dish.copy(
                kcal100 = parts.sumOf { it.total.kcal } * k, protein100 = parts.sumOf { it.total.protein } * k,
                fat100 = parts.sumOf { it.total.fat } * k, carbs100 = parts.sumOf { it.total.carbs } * k,
                servingG = r.servingG, imageUrl = dish.imageUrl ?: r.photoUri, updatedAt = now,
            )
        }
        foods.upsertAll(updated)
    }

    suspend fun seedByName(): Map<String, FoodEntity> = foods.seedRows().associateBy { it.name }

    /** Household measures for catalogue foods (assets/food_units.json): "шт" → 55 г and so on. */
    data class HouseUnit(val label: String, val grams: Double)

    private val units: Map<String, List<HouseUnit>> by lazy {
        runCatching {
            val obj = Network.json.parseToJsonElement(context.assets.open("food_units.json").bufferedReader().use { it.readText() })
            (obj as kotlinx.serialization.json.JsonObject).mapValues { (_, v) ->
                (v as kotlinx.serialization.json.JsonArray).map { u ->
                    val a = u as kotlinx.serialization.json.JsonArray
                    HouseUnit((a[0] as kotlinx.serialization.json.JsonPrimitive).content, (a[1] as kotlinx.serialization.json.JsonPrimitive).content.toDouble())
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun unitsByName(name: String): List<HouseUnit> = units[name].orEmpty()

    fun unitsFor(food: FoodEntity?): List<HouseUnit> =
        if (food == null || food.source != FoodSource.SEED) emptyList() else units[food.name].orEmpty()

    suspend fun byId(id: String) = foods.byId(id)
    fun observe(id: String) = foods.observe(id)

    suspend fun searchLocal(query: String, userId: String): List<FoodEntity> {
        val q = query.trim().lowercase().replace('ё', 'е')
        if (q.isEmpty()) return emptyList()
        return foods.search(q, userId)
    }

    /** Local catalogue first (instant, offline), then Open Food Facts when online. */
    suspend fun searchOnline(query: String): Pair<List<FoodEntity>, String?> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 3) return@withContext emptyList<FoodEntity>() to null
        try {
            // New search service first; the legacy CGI endpoint is a fallback (it often answers 503).
            val products = try {
                Network.openFoodFacts.searchNew(q = q).hits
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Network.openFoodFacts.search(q).products
            }
            val mapped = products.mapNotNull { it.toEntity() }
            if (mapped.isNotEmpty()) foods.upsertAll(mapped)
            mapped to null
        } catch (_: IOException) {
            emptyList<FoodEntity>() to "Нет интернета — показаны продукты из локальной базы"
        } catch (e: HttpException) {
            emptyList<FoodEntity>() to if (e.code() >= 500) "Open Food Facts перегружен — попробуйте чуть позже. Локальная база работает" else "Open Food Facts недоступен (${e.code()})"
        } catch (e: Exception) {
            emptyList<FoodEntity>() to "Не удалось загрузить онлайн-результаты"
        }
    }

    sealed interface BarcodeResult {
        data class Found(val food: FoodEntity) : BarcodeResult
        data class NotFound(val barcode: String) : BarcodeResult
        data class Failed(val barcode: String, val message: String) : BarcodeResult
    }

    suspend fun lookupBarcode(code: String, userId: String): BarcodeResult = withContext(Dispatchers.IO) {
        foods.byBarcode(code, userId)?.let { return@withContext BarcodeResult.Found(it) }
        try {
            val res = Network.openFoodFacts.product(code)
            val entity = res.product?.takeIf { res.status == 1 }?.toEntity(fallbackCode = code)
            if (entity == null) BarcodeResult.NotFound(code)
            else { foods.upsert(entity); BarcodeResult.Found(entity) }
        } catch (_: IOException) {
            BarcodeResult.Failed(code, "Нет интернета. Продукта нет в локальной базе — можно добавить его вручную")
        } catch (e: HttpException) {
            if (e.code() == 404) BarcodeResult.NotFound(code) else BarcodeResult.Failed(code, "Сервис недоступен (${e.code()})")
        } catch (e: Exception) {
            BarcodeResult.Failed(code, "Не удалось прочитать ответ сервера")
        }
    }

    suspend fun createCustom(
        userId: String, name: String, brand: String, kcal: Double, p: Double, f: Double, c: Double,
        servingG: Double, barcode: String?, existingId: String? = null,
    ): FoodEntity {
        val e = FoodEntity(
            id = existingId ?: UUID.randomUUID().toString(), userId = userId, name = name.trim(), brand = brand.trim(),
            barcode = barcode?.takeIf { it.isNotBlank() }, kcal100 = kcal, protein100 = p, fat100 = f, carbs100 = c,
            servingG = servingG, category = "Мои продукты", source = FoodSource.CUSTOM,
            updatedAt = System.currentTimeMillis(), dirty = true,
        ).withKey()
        foods.upsert(e)
        return e
    }

    suspend fun deleteCustom(food: FoodEntity) = foods.upsert(food.copy(deleted = true, dirty = true, updatedAt = System.currentTimeMillis()))

    fun observeCustom(userId: String) = foods.observeCustom(userId)
    fun observeFavorites(userId: String) = foods.observeFavorites(userId)
    fun observeIsFavorite(userId: String, foodId: String) = foods.observeIsFavorite(userId, foodId)

    suspend fun setFavorite(userId: String, foodId: String, fav: Boolean) {
        if (fav) foods.addFavorite(FavoriteEntity(userId, foodId, System.currentTimeMillis()))
        else foods.removeFavorite(userId, foodId)
    }

    companion object { const val SEED_VERSION = 5 }

    private fun OffProduct.toEntity(fallbackCode: String? = null): FoodEntity? {
        val name = displayName ?: return null
        val kcal = kcal100 ?: return null
        val code = code ?: fallbackCode ?: return null
        return FoodEntity(
            id = "off-$code", userId = null, name = name, brand = brands?.split(',')?.firstOrNull()?.trim().orEmpty(),
            barcode = code, kcal100 = kcal, protein100 = protein100, fat100 = fat100, carbs100 = carbs100,
            servingG = serving?.takeIf { it in 1.0..2000.0 } ?: 100.0, category = "Open Food Facts",
            source = FoodSource.OFF, imageUrl = image, updatedAt = System.currentTimeMillis(),
        ).withKey()
    }
}
