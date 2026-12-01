package com.calora.app.data.repo

import android.content.Context
import android.net.Uri
import com.calora.app.BuildConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import com.calora.app.data.catalog.CatalogIngredient
import com.calora.app.data.catalog.CatalogRecipe
import com.calora.app.data.catalog.RecipeCatalog
import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.FoodSource
import com.calora.app.data.prefs.SettingsStore
import com.calora.app.data.remote.Network
import com.calora.app.data.remote.SupabaseApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException

/** A row of public.community_recipes (see supabase/schema.sql). */
@Serializable
data class CommunityRecipe(
    val id: String,
    @SerialName("author_id") val authorId: String? = null,
    @SerialName("author_name") val authorName: String = "",
    val title: String,
    val servings: Int,
    @SerialName("yield_g") val yieldG: Double,
    val ingredients: List<CommunityIngredient>,
    val steps: List<String> = emptyList(),
    @SerialName("photo_url") val photoUrl: String? = null,
    val status: String = STATUS_PENDING,
    @SerialName("reject_reason") val rejectReason: String = "",
    @SerialName("reviewed_by") val reviewedBy: String? = null,
    @SerialName("reviewed_at") val reviewedAt: Long? = null,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    /** Maintained by a server trigger; whatever a client sends is ignored. */
    val likes: Int = 0,
) {
    val foodId get() = "community-$id"
    val totalKcal get() = ingredients.sumOf { it.kcal100 * it.grams / 100 }

    fun toCatalog() = CatalogRecipe(
        id = "community-$id", food = title, title = title, time = "", servings = servings, yieldG = yieldG,
        ingredients = ingredients.map { CatalogIngredient(it.name, it.grams, it.kcal100, it.protein100, it.fat100, it.carbs100) },
        steps = steps, photo = photoUrl, foodId = foodId, author = authorName.ifBlank { null },
        likes = likes, updatedAt = updatedAt,
    )

    fun toFood(now: Long): FoodEntity {
        val k = 100.0 / yieldG
        return FoodEntity(
            id = foodId, userId = null, name = title,
            kcal100 = ingredients.sumOf { it.kcal100 * it.grams / 100 } * k,
            protein100 = ingredients.sumOf { it.protein100 * it.grams / 100 } * k,
            fat100 = ingredients.sumOf { it.fat100 * it.grams / 100 } * k,
            carbs100 = ingredients.sumOf { it.carbs100 * it.grams / 100 } * k,
            servingG = yieldG / servings, category = "Рецепты сообщества", source = FoodSource.COMMUNITY,
            imageUrl = photoUrl, updatedAt = now,
        ).withKey()
    }

    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_APPROVED = "approved"
        const val STATUS_REJECTED = "rejected"
    }
}

@Serializable
data class CommunityIngredient(
    val name: String,
    val grams: Double,
    @SerialName("kcal_100") val kcal100: Double,
    @SerialName("protein_100") val protein100: Double,
    @SerialName("fat_100") val fat100: Double,
    @SerialName("carbs_100") val carbs100: Double,
)

class CommunityException(message: String) : Exception(message)

/**
 * Users' recipes shared with everyone after moderation.
 * Approved recipes are cached on the device (a JSON file plus catalogue rows), so they
 * stay searchable offline; the cache is refreshed whenever the recipes screen opens.
 */
class CommunityRepository(
    private val context: Context,
    private val db: CaloraDatabase,
    private val settings: SettingsStore,
    private val auth: AuthRepository,
    private val catalog: RecipeCatalog,
) {
    private val json = Network.json
    private val cacheFile get() = File(context.filesDir, "community_recipes.json")
    private val listSerializer = ListSerializer(CommunityRecipe.serializer())

    val available: Boolean get() = Network.supabaseConfigured

    /** Loads the cached approved recipes into the catalogue (no network). */
    suspend fun loadCache() = withContext(Dispatchers.IO) {
        if (catalog.community.isNotEmpty()) return@withContext
        val list = runCatching { json.decodeFromString(listSerializer, cacheFile.readText()) }.getOrDefault(emptyList())
        catalog.community = list.map { it.toCatalog() }
    }

    /** Downloads approved recipes and mirrors them into the local catalogue. */
    suspend fun refreshApproved(): Result<Int> = withContext(Dispatchers.IO) {
        val api = Network.supabase ?: return@withContext Result.failure(CommunityException("Сервер не настроен"))
        runCatching {
            val rows = api.selectPublic(
                "community_recipes",
                mapOf("status" to "eq.${CommunityRecipe.STATUS_APPROVED}", "select" to "*", "order" to "updated_at.desc", "limit" to "500"),
            ).mapNotNull { runCatching { json.decodeFromJsonElement(CommunityRecipe.serializer(), it) }.getOrNull() }
            cacheFile.writeText(json.encodeToString(listSerializer, rows))
            catalog.community = rows.map { it.toCatalog() }
            val now = System.currentTimeMillis()
            val keep = rows.map { it.foodId }.toSet()
            val stale = db.foods().communityRows().filter { it.id !in keep && !it.deleted }.map { it.copy(deleted = true, updatedAt = now) }
            db.foods().upsertAll(rows.map { it.toFood(now) } + stale)
            rows.size
        }
    }

    /** True if this account can moderate; false when signed out of the cloud or not a moderator. */
    suspend fun isModerator(userId: String): Boolean = runCatching {
        withAuth { api, bearer -> api.select(bearer, "moderators", mapOf("user_id" to "eq.$userId", "select" to "user_id")).isNotEmpty() }
    }.getOrDefault(false)

    /** The user's own submissions, keyed by local recipe id. */
    suspend fun mySubmissions(userId: String): Map<String, CommunityRecipe> =
        withAuth { api, bearer ->
            api.select(bearer, "community_recipes", mapOf("author_id" to "eq.$userId", "select" to "*"))
                .mapNotNull { runCatching { json.decodeFromJsonElement(CommunityRecipe.serializer(), it) }.getOrNull() }
                .associateBy { it.id }
        }

    /** Sends a local recipe to moderation (a new submission or an edit of an earlier one). */
    suspend fun submit(userId: String, recipeId: String): CommunityRecipe {
        val (recipe, ingredients) = db.recipes().byId(recipeId)?.let { it to db.recipes().ingredients(recipeId) }
            ?: throw CommunityException("Рецепт не найден")
        if (ingredients.isEmpty()) throw CommunityException("Добавьте ингредиенты")
        val steps = recipe.instructions.lines()
            .map { it.trim().replace(Regex("^\\d+[.)]\\s*"), "") }
            .filter { it.isNotBlank() }
        if (steps.isEmpty()) throw CommunityException("Опишите, как готовить: без шагов рецепт не пройдёт модерацию")
        val author = db.users().byId(userId)?.displayName.orEmpty()
        return withAuth { api, bearer ->
            val photo = recipe.photoUri?.let { uploadPhoto(api, bearer, userId, recipeId, it) }
            val now = System.currentTimeMillis()
            val row = CommunityRecipe(
                id = recipeId, authorId = userId, authorName = author.take(40), title = recipe.name, servings = recipe.servings,
                yieldG = recipe.yieldG,
                ingredients = ingredients.map { CommunityIngredient(it.name, it.grams, it.kcal100, it.protein100, it.fat100, it.carbs100) },
                steps = steps.take(40), photoUrl = photo, createdAt = now, updatedAt = now,
            )
            val body = json.encodeToJsonElement(CommunityRecipe.serializer(), row)
            api.upsert(bearer, "community_recipes", "id", JsonArray(listOf(body)))
            row
        }
    }

    /** Removes the user's submission (and the published recipe, if it was approved). */
    suspend fun withdraw(recipeId: String) = withAuth { api, bearer ->
        api.delete(bearer, "community_recipes", mapOf("id" to "eq.$recipeId"))
    }

    /** Before account deletion: removes the user's recipe photos (the rows cascade on the server). */
    suspend fun deleteMyPhotos(userId: String) = runCatching {
        withAuth { api, bearer ->
            mySubmissionsRaw(api, bearer, userId).forEach { r ->
                r.photoUrl?.substringAfter("/recipe-photos/", "")?.substringBefore('?')?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { api.deleteObject(bearer, "recipe-photos", it) } }
            }
        }
    }

    private suspend fun mySubmissionsRaw(api: SupabaseApi, bearer: String, userId: String) =
        api.select(bearer, "community_recipes", mapOf("author_id" to "eq.$userId", "select" to "id,photo_url,title,servings,yield_g,ingredients,created_at,updated_at"))
            .mapNotNull { runCatching { json.decodeFromJsonElement(CommunityRecipe.serializer(), it) }.getOrNull() }

    // ── Likes ────────────────────────────────────────────────────
    /** Ids of community recipes (catalogue ids, "community-…") this user liked. */
    suspend fun myLikes(userId: String): Set<String> = runCatching {
        withAuth { api, bearer ->
            api.select(bearer, "community_likes", mapOf("user_id" to "eq.$userId", "select" to "recipe_id"))
                .mapNotNull { (it["recipe_id"] as? JsonPrimitive)?.content?.let { id -> "community-$id" } }.toSet()
        }
    }.getOrDefault(emptySet())

    /** [catalogId] is "community-<uuid>". Updates the cached counter right away. */
    suspend fun setLiked(catalogId: String, liked: Boolean) {
        val id = catalogId.removePrefix("community-")
        withAuth { api, bearer ->
            if (liked) api.upsert(bearer, "community_likes", "recipe_id,user_id", JsonArray(listOf(buildJsonObject { put("recipe_id", JsonPrimitive(id)) })),
                prefer = "resolution=ignore-duplicates,return=minimal")
            else api.delete(bearer, "community_likes", mapOf("recipe_id" to "eq.$id"))
        }
        catalog.community = catalog.community.map { if (it.id == catalogId) it.copy(likes = (it.likes + if (liked) 1 else -1).coerceAtLeast(0)) else it }
    }

    // ── Moderation ───────────────────────────────────────────────
    suspend fun pending(): List<CommunityRecipe> = withAuth { api, bearer ->
        api.select(bearer, "community_recipes", mapOf("status" to "eq.${CommunityRecipe.STATUS_PENDING}", "select" to "*", "order" to "updated_at.asc"))
            .mapNotNull { runCatching { json.decodeFromJsonElement(CommunityRecipe.serializer(), it) }.getOrNull() }
    }

    /** Published recipes, newest first, for the moderator's "Опубликованные" list. */
    suspend fun approved(): List<CommunityRecipe> = withAuth { api, bearer ->
        api.select(bearer, "community_recipes", mapOf("status" to "eq.${CommunityRecipe.STATUS_APPROVED}", "select" to "*", "order" to "updated_at.desc", "limit" to "500"))
            .mapNotNull { runCatching { json.decodeFromJsonElement(CommunityRecipe.serializer(), it) }.getOrNull() }
    }

    /** Takes a published recipe down; the author sees [reason] and can fix and resubmit it. */
    suspend fun unpublish(moderatorId: String, id: String, reason: String) {
        review(moderatorId, id, approve = false, reason = reason)
        refreshApproved()
    }

    /** Removes someone's recipe for good, with its photo. The author's own copy on their phone stays. */
    suspend fun deleteAsModerator(r: CommunityRecipe) {
        withAuth { api, bearer ->
            api.delete(bearer, "community_recipes", mapOf("id" to "eq.${r.id}"))
            r.photoUrl?.substringAfter("/recipe-photos/", "")?.substringBefore('?')?.takeIf { it.isNotBlank() }?.let { path ->
                runCatching { api.deleteObject(bearer, "recipe-photos", path) }
            }
        }
        refreshApproved()
    }

    suspend fun review(moderatorId: String, id: String, approve: Boolean, reason: String) = withAuth { api, bearer ->
        val now = System.currentTimeMillis()
        api.update(
            bearer, "community_recipes", mapOf("id" to "eq.$id"),
            buildJsonObject {
                put("status", JsonPrimitive(if (approve) CommunityRecipe.STATUS_APPROVED else CommunityRecipe.STATUS_REJECTED))
                put("reject_reason", JsonPrimitive(if (approve) "" else reason.trim().take(300)))
                put("reviewed_by", JsonPrimitive(moderatorId))
                put("reviewed_at", JsonPrimitive(now))
                put("updated_at", JsonPrimitive(now))
            },
        )
    }

    // ── Helpers ──────────────────────────────────────────────────
    private suspend fun uploadPhoto(api: SupabaseApi, bearer: String, userId: String, recipeId: String, uri: String): String? {
        val bytes = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() } }.getOrNull()
        } ?: return null
        val path = "$userId/$recipeId.jpg"
        api.upload(bearer, "recipe-photos", path, bytes.toRequestBody("image/jpeg".toMediaType()))
        // A version suffix makes clients reload the image after the author replaces it.
        return BuildConfig.SUPABASE_URL.trimEnd('/') + "/storage/v1/object/public/recipe-photos/$path?v=${System.currentTimeMillis()}"
    }

    private suspend fun <T> withAuth(block: suspend (SupabaseApi, String) -> T): T {
        val api = Network.supabase ?: throw CommunityException("Сервер не настроен в этой сборке")
        return withAuthRaw { bearer -> block(api, bearer) }
    }

    private suspend fun <T> withAuthRaw(block: suspend (String) -> T): T {
        val token = settings.currentSession().accessToken ?: auth.refreshAccessToken()
            ?: throw CommunityException("Войдите в облачный аккаунт, чтобы делиться рецептами")
        return try {
            try {
                block("Bearer $token")
            } catch (e: HttpException) {
                if (e.code() != 401) throw e
                val fresh = auth.refreshAccessToken() ?: throw e
                block("Bearer $fresh")
            }
        } catch (e: IOException) {
            throw CommunityException("Нет соединения с сервером")
        } catch (e: HttpException) {
            throw CommunityException(
                when (e.code()) {
                    401, 403 -> "Нет доступа. Войдите в облачный аккаунт заново"
                    400, 422 -> "Сервер отклонил рецепт: проверьте название, вес и состав"
                    else -> "Ошибка сервера (${e.code()})"
                }
            )
        }
    }
}
