package com.calora.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.calora.app.data.db.UnitSystem
import com.calora.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "calora_settings")

data class Reminder(val enabled: Boolean, val minuteOfDay: Int)

data class UserSettings(
    val units: UnitSystem = UnitSystem.METRIC,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = false,
    val breakfast: Reminder = Reminder(true, 9 * 60),
    val lunch: Reminder = Reminder(true, 13 * 60 + 30),
    val dinner: Reminder = Reminder(true, 19 * 60),
    val weighIn: Reminder = Reminder(false, 8 * 60),
    val summary: Reminder = Reminder(false, 21 * 60 + 30),
    val aiProvider: com.calora.app.data.ai.AiProvider = com.calora.app.data.ai.AiProvider.ANTHROPIC,
    /** Key and model for [aiProvider]; keys are stored per provider. */
    val aiApiKey: String = "",
    val aiModel: String = aiProvider.defaultModel,
    val premium: Boolean = false,
    val premiumUntil: Long = 0,
    val lastSyncAt: Long = 0,
    val scansToday: Int = 0,
    val scansDay: Long = 0,
)

data class Session(val userId: String?, val accessToken: String?, val refreshToken: String?)

/**
 * App-wide keys (session) and per-user keys ("u.<id>.<key>"), so that two accounts
 * on one device never see each other's preferences.
 */
class SettingsStore(private val context: Context) {
    private val ds get() = context.dataStore

    private object K {
        val userId = stringPreferencesKey("session.userId")
        val access = stringPreferencesKey("session.access")
        val refresh = stringPreferencesKey("session.refresh")
        val onboarded = booleanPreferencesKey("app.introSeen")
    }

    private fun s(uid: String, k: String) = stringPreferencesKey("u.$uid.$k")
    private fun b(uid: String, k: String) = booleanPreferencesKey("u.$uid.$k")
    private fun i(uid: String, k: String) = intPreferencesKey("u.$uid.$k")
    private fun l(uid: String, k: String) = longPreferencesKey("u.$uid.$k")

    val session: Flow<Session> = ds.data.map { Session(it[K.userId], it[K.access], it[K.refresh]) }
    suspend fun currentSession() = session.first()

    suspend fun setSession(userId: String?, access: String?, refresh: String?) = ds.edit {
        if (userId == null) it.remove(K.userId) else it[K.userId] = userId
        if (access == null) it.remove(K.access) else it[K.access] = access
        if (refresh == null) it.remove(K.refresh) else it[K.refresh] = refresh
    }

    suspend fun setTokens(access: String, refresh: String) = ds.edit { it[K.access] = access; it[K.refresh] = refresh }

    val introSeen: Flow<Boolean> = ds.data.map { it[K.onboarded] ?: false }
    suspend fun setIntroSeen() = ds.edit { it[K.onboarded] = true }

    fun settings(uid: String): Flow<UserSettings> = ds.data.map { p ->
        fun rem(key: String, def: Reminder) = Reminder(p[b(uid, "$key.on")] ?: def.enabled, p[i(uid, "$key.min")] ?: def.minuteOfDay)
        val d = UserSettings()
        UserSettings(
            units = p[s(uid, "units")]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: d.units,
            theme = p[s(uid, "theme")]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            notificationsEnabled = p[b(uid, "notif")] ?: d.notificationsEnabled,
            breakfast = rem("r.breakfast", d.breakfast),
            lunch = rem("r.lunch", d.lunch),
            dinner = rem("r.dinner", d.dinner),
            weighIn = rem("r.weigh", d.weighIn),
            summary = rem("r.summary", d.summary),
            aiProvider = com.calora.app.data.ai.AiProvider.of(p[s(uid, "aiProvider")]),
            aiApiKey = p[s(uid, aiKeyPref(com.calora.app.data.ai.AiProvider.of(p[s(uid, "aiProvider")])))] ?: "",
            aiModel = com.calora.app.data.ai.AiProvider.of(p[s(uid, "aiProvider")]).let { pr -> p[s(uid, "aiModel.${pr.id}")]?.takeIf { it.isNotBlank() } ?: pr.defaultModel },
            premium = p[b(uid, "premium")] ?: false,
            premiumUntil = p[l(uid, "premiumUntil")] ?: 0,
            lastSyncAt = p[l(uid, "lastSync")] ?: 0,
            scansToday = p[i(uid, "scans")] ?: 0,
            scansDay = p[l(uid, "scansDay")] ?: 0,
        )
    }

    suspend fun get(uid: String) = settings(uid).first()

    suspend fun setUnits(uid: String, v: UnitSystem) = ds.edit { it[s(uid, "units")] = v.name }
    suspend fun setTheme(uid: String, v: ThemeMode) = ds.edit { it[s(uid, "theme")] = v.name }
    suspend fun setNotifications(uid: String, v: Boolean) = ds.edit { it[b(uid, "notif")] = v }
    suspend fun setReminder(uid: String, key: ReminderKey, r: Reminder) = ds.edit {
        it[b(uid, "${key.pref}.on")] = r.enabled
        it[i(uid, "${key.pref}.min")] = r.minuteOfDay
    }
    /** Anthropic keeps its original preference name so existing keys survive the update. */
    private fun aiKeyPref(p: com.calora.app.data.ai.AiProvider) = if (p == com.calora.app.data.ai.AiProvider.ANTHROPIC) "claudeKey" else "aiKey.${p.id}"
    suspend fun aiKey(uid: String, p: com.calora.app.data.ai.AiProvider) = ds.data.first()[s(uid, aiKeyPref(p))] ?: ""
    suspend fun aiModel(uid: String, p: com.calora.app.data.ai.AiProvider) = ds.data.first()[s(uid, "aiModel.${p.id}")]?.takeIf { it.isNotBlank() } ?: p.defaultModel
    suspend fun setAiProvider(uid: String, p: com.calora.app.data.ai.AiProvider) = ds.edit { it[s(uid, "aiProvider")] = p.id }
    suspend fun setAiKey(uid: String, p: com.calora.app.data.ai.AiProvider, key: String) = ds.edit { it[s(uid, aiKeyPref(p))] = key.trim() }
    suspend fun setAiModel(uid: String, p: com.calora.app.data.ai.AiProvider, model: String) = ds.edit { it[s(uid, "aiModel.${p.id}")] = model.trim() }
    suspend fun setPremium(uid: String, active: Boolean, until: Long) = ds.edit {
        it[b(uid, "premium")] = active; it[l(uid, "premiumUntil")] = until
    }
    suspend fun setLastSync(uid: String, t: Long) = ds.edit { it[l(uid, "lastSync")] = t }
    suspend fun countScan(uid: String, epochDay: Long) = ds.edit {
        val sameDay = (it[l(uid, "scansDay")] ?: 0L) == epochDay
        it[i(uid, "scans")] = if (sameDay) (it[i(uid, "scans")] ?: 0) + 1 else 1
        it[l(uid, "scansDay")] = epochDay
    }
}

enum class ReminderKey(val pref: String) {
    BREAKFAST("r.breakfast"), LUNCH("r.lunch"), DINNER("r.dinner"), WEIGH_IN("r.weigh"), SUMMARY("r.summary")
}
