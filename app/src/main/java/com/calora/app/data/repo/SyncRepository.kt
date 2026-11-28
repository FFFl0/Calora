package com.calora.app.data.repo

import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.DayLogEntity
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.ProfileEntity
import com.calora.app.data.db.RecipeEntity
import com.calora.app.data.db.RecipeIngredientEntity
import com.calora.app.data.db.WeightEntity
import com.calora.app.data.prefs.SettingsStore
import com.calora.app.data.remote.Network
import com.calora.app.data.remote.SupabaseApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import retrofit2.HttpException
import java.io.IOException

sealed interface SyncState {
    data object Unavailable : SyncState       // no backend configured / not a cloud account
    data object Idle : SyncState
    data object Running : SyncState
    data class Done(val at: Long) : SyncState
    data class Failed(val message: String) : SyncState
}

/**
 * Offline-first sync: every write lands in Room with dirty=1; sync pushes dirty rows
 * (upsert, last-write-wins by updated_at) and pulls rows changed since the last sync.
 * Deletions are soft (deleted=true) so they propagate between devices.
 */
class SyncRepository(
    private val db: CaloraDatabase,
    private val settings: SettingsStore,
    private val auth: AuthRepository,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<SyncState>(if (Network.supabaseConfigured) SyncState.Idle else SyncState.Unavailable)
    val state = _state.asStateFlow()
    private val json = Network.json

    suspend fun canSync(userId: String): Boolean {
        if (!Network.supabaseConfigured) return false
        val user = db.users().byId(userId) ?: return false
        return user.cloudLinked && settings.currentSession().refreshToken != null
    }

    suspend fun sync(userId: String): SyncState = mutex.withLock {
        val api = Network.supabase
        if (api == null || !canSync(userId)) return SyncState.Unavailable.also { _state.value = it }
        _state.value = SyncState.Running
        val result = try {
            var token = settings.currentSession().accessToken ?: auth.refreshAccessToken() ?: error("no token")
            try {
                runOnce(api, "Bearer $token", userId)
            } catch (e: HttpException) {
                if (e.code() != 401) throw e
                token = auth.refreshAccessToken() ?: throw e
                runOnce(api, "Bearer $token", userId)
            }
            val now = System.currentTimeMillis()
            SyncState.Done(now)
        } catch (_: IOException) {
            SyncState.Failed("Нет соединения — данные сохранены на устройстве")
        } catch (e: HttpException) {
            SyncState.Failed("Ошибка сервера (${e.code()})")
        } catch (e: Exception) {
            SyncState.Failed("Синхронизация не удалась")
        }
        _state.value = result
        result
    }

    private suspend fun runOnce(api: SupabaseApi, bearer: String, uid: String) {
        val started = System.currentTimeMillis()
        val since = settings.get(uid).lastSyncAt

        // ── push ──
        db.profiles().dirty(uid).takeIf { it.isNotEmpty() }?.let {
            api.upsert(bearer, "profiles", "user_id", encode(ProfileEntity.serializer(), it))
        }
        db.foods().dirty(uid).takeIf { it.isNotEmpty() }?.let {
            api.upsert(bearer, "foods", "id", encode(FoodEntity.serializer(), it))
        }
        db.diary().dirty(uid).takeIf { it.isNotEmpty() }?.chunked(200)?.forEach {
            api.upsert(bearer, "diary_entries", "id", encode(DiaryEntryEntity.serializer(), it))
        }
        db.weights().dirty(uid).takeIf { it.isNotEmpty() }?.let {
            api.upsert(bearer, "weights", "id", encode(WeightEntity.serializer(), it))
        }
        db.dayLogs().dirty(uid).takeIf { it.isNotEmpty() }?.let {
            api.upsert(bearer, "day_logs", "user_id,date", encode(DayLogEntity.serializer(), it))
        }
        db.recipes().dirty(uid).takeIf { it.isNotEmpty() }?.let { list ->
            val rows = list.map { r ->
                val base = json.encodeToJsonElement(RecipeEntity.serializer(), r).jsonObject
                JsonObject(base + ("ingredients" to json.encodeToJsonElement(ListSerializer(RecipeIngredientEntity.serializer()), db.recipes().ingredients(r.id))))
            }
            api.upsert(bearer, "recipes", "id", JsonArray(rows))
        }
        db.profiles().markClean(uid, started)
        db.foods().markClean(uid, started)
        db.diary().markClean(uid, started)
        db.weights().markClean(uid, started)
        db.dayLogs().markClean(uid, started)
        db.recipes().markClean(uid, started)

        // ── pull ──
        val f = mapOf("user_id" to "eq.$uid", "updated_at" to "gt.$since", "select" to "*")
        api.select(bearer, "profiles", f).forEach { o ->
            val r = json.decodeFromJsonElement(ProfileEntity.serializer(), o).copy(dirty = false)
            val local = db.profiles().get(uid)
            if (local == null || r.updatedAt > local.updatedAt) db.profiles().upsert(r)
        }
        api.select(bearer, "foods", f).forEach { o ->
            val r = json.decodeFromJsonElement(FoodEntity.serializer(), o).withKey().copy(dirty = false)
            val local = db.foods().byId(r.id)
            if (local == null || r.updatedAt > local.updatedAt) db.foods().upsert(r)
        }
        api.select(bearer, "diary_entries", f).forEach { o ->
            val r = json.decodeFromJsonElement(DiaryEntryEntity.serializer(), o)
            val local = db.diary().byId(r.id)
            if (local == null || r.updatedAt > local.updatedAt) db.diary().upsert(r.copy(dirty = false, photoUri = local?.photoUri))
        }
        api.select(bearer, "weights", f).forEach { o ->
            val r = json.decodeFromJsonElement(WeightEntity.serializer(), o).copy(dirty = false)
            val local = db.weights().byId(r.id)
            if (local == null || r.updatedAt > local.updatedAt) db.weights().upsert(r)
        }
        api.select(bearer, "day_logs", f).forEach { o ->
            val r = json.decodeFromJsonElement(DayLogEntity.serializer(), o).copy(dirty = false)
            val local = db.dayLogs().get(uid, r.date)
            if (local == null || r.updatedAt > local.updatedAt) db.dayLogs().upsert(r)
        }
        api.select(bearer, "recipes", f).forEach { o ->
            val ingredients = o["ingredients"]?.jsonArray?.map { json.decodeFromJsonElement(RecipeIngredientEntity.serializer(), it) }.orEmpty()
            val r = json.decodeFromJsonElement(RecipeEntity.serializer(), JsonObject(o - "ingredients")).copy(dirty = false)
            val local = db.recipes().byId(r.id)
            if (local == null || r.updatedAt > local.updatedAt) db.recipes().replace(r.copy(photoUri = local?.photoUri), ingredients)
        }
        settings.setLastSync(uid, started)
    }

    private fun <T> encode(s: kotlinx.serialization.KSerializer<T>, items: List<T>) =
        JsonArray(items.map { json.encodeToJsonElement(s, it) })
}
