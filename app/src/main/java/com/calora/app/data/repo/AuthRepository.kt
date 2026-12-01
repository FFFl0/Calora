package com.calora.app.data.repo

import android.util.Base64
import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.db.UserEntity
import com.calora.app.data.prefs.SettingsStore
import com.calora.app.data.remote.AuthRequest
import com.calora.app.data.remote.Network
import com.calora.app.data.remote.RefreshRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed class AuthError(message: String) : Exception(message) {
    class Invalid(message: String) : AuthError(message)
    class WrongCredentials : AuthError("Неверная почта или пароль")
    class EmailTaken : AuthError("Аккаунт с этой почтой уже существует")
    class Network : AuthError("Нет соединения с сервером. Попробуйте ещё раз")
    class ConfirmEmail : AuthError("Мы отправили письмо для подтверждения. Подтвердите почту и войдите")
}

/**
 * Accounts are always created locally (so the diary works offline from minute one).
 * When a Supabase project is configured, the same account is registered in the cloud
 * and the local user id equals the cloud user id — that is what makes sync line up.
 */
class AuthRepository(private val db: CaloraDatabase, private val settings: SettingsStore) {

    val currentUserId: Flow<String?> = settings.session.map { it.userId }.distinctUntilChanged()

    fun observeUser(id: String) = db.users().observe(id)

    val cloudAvailable get() = Network.supabaseConfigured

    suspend fun signUp(name: String, email: String, password: String): String {
        val n = name.trim(); val e = email.trim().lowercase()
        validate(n, e, password, signUp = true)
        if (db.users().byEmail(e) != null) throw AuthError.EmailTaken()

        var id = UUID.randomUUID().toString()
        var access: String? = null; var refresh: String? = null; var linked = false
        val api = Network.supabase
        if (api != null) {
            try {
                val res = api.signUp(AuthRequest(e, password, mapOf("display_name" to n, "consent_version" to "1", "consent_at" to System.currentTimeMillis().toString())))
                id = res.user?.id ?: res.id ?: id
                access = res.accessToken; refresh = res.refreshToken; linked = true
            } catch (ex: HttpException) {
                val body = ex.response()?.errorBody()?.string().orEmpty()
                if (ex.code() == 422 || body.contains("already", true)) throw AuthError.EmailTaken()
                throw AuthError.Invalid("Сервер отклонил регистрацию (${ex.code()})")
            } catch (_: IOException) {
                // Offline: keep a local-only account; it can be linked later from Profile.
            }
        }
        val salt = newSalt()
        db.users().insert(UserEntity(id, e, n, hash(password, salt), salt, linked, System.currentTimeMillis()))
        settings.setSession(id, access, refresh)
        return id
    }

    suspend fun signIn(email: String, password: String): String {
        val e = email.trim().lowercase()
        validate("x", e, password, signUp = false)
        val local = db.users().byEmail(e)
        val api = Network.supabase

        if (api != null) {
            try {
                val res = api.signIn(body = AuthRequest(e, password))
                val cloudId = res.user?.id ?: throw AuthError.WrongCredentials()
                val salt = newSalt()
                if (local == null) {
                    db.users().upsert(UserEntity(cloudId, e, e.substringBefore('@'), hash(password, salt), salt, true, System.currentTimeMillis()))
                } else {
                    db.users().upsert(local.copy(passwordHash = hash(password, salt), salt = salt, cloudLinked = true))
                }
                settings.setSession(local?.id ?: cloudId, res.accessToken, res.refreshToken)
                return local?.id ?: cloudId
            } catch (ex: HttpException) {
                val body = ex.response()?.errorBody()?.string().orEmpty()
                if (body.contains("not confirmed", true)) throw AuthError.ConfirmEmail()
                if (local == null) throw AuthError.WrongCredentials()
                // fall through to local check (e.g. local-only account on a cloud build)
            } catch (_: IOException) {
                // offline: fall through to local check
            }
        }
        if (local == null) throw if (api != null) AuthError.Network() else AuthError.WrongCredentials()
        if (!constantTimeEquals(hash(password, local.salt), local.passwordHash)) throw AuthError.WrongCredentials()
        settings.setSession(local.id, null, null)
        return local.id
    }

    suspend fun signOut() = settings.setSession(null, null, null)

    /**
     * Deletes the account everywhere: the cloud user (rows cascade on the server) and
     * every local row. Throws if the server can't be reached, so nothing is half-deleted
     * in the cloud while the device forgets the account.
     */
    suspend fun deleteAccount(userId: String) {
        val user = db.users().byId(userId)
        if (user?.cloudLinked == true) {
            val api = Network.supabase ?: throw AuthError.Invalid("Сервер недоступен в этой сборке")
            val token = settings.currentSession().accessToken ?: refreshAccessToken()
                ?: throw AuthError.Invalid("Войдите заново, чтобы удалить облачный аккаунт")
            try {
                try { api.rpc("Bearer $token", "delete_my_account", kotlinx.serialization.json.JsonObject(emptyMap())) }
                catch (e: HttpException) {
                    if (e.code() != 401) throw e
                    api.rpc("Bearer ${refreshAccessToken() ?: throw e}", "delete_my_account", kotlinx.serialization.json.JsonObject(emptyMap()))
                }
            } catch (e: IOException) { throw AuthError.Invalid("Нет соединения. Подключитесь к интернету и повторите") }
            catch (e: HttpException) { throw AuthError.Invalid("Сервер не удалил аккаунт (${e.code()}). Попробуйте позже") }
        }
        db.wipe().all(userId)
        settings.setSession(null, null, null)
    }

    suspend fun rename(id: String, name: String) {
        require(name.isNotBlank())
        db.users().rename(id, name.trim())
    }

    /** Returns a valid bearer token or null when the user has no cloud session. */
    suspend fun refreshAccessToken(): String? {
        val api = Network.supabase ?: return null
        val s = settings.currentSession()
        val refresh = s.refreshToken ?: return null
        val res = api.refresh(body = RefreshRequest(refresh))
        val access = res.accessToken ?: return null
        settings.setTokens(access, res.refreshToken ?: refresh)
        return access
    }

    private fun validate(name: String, email: String, password: String, signUp: Boolean) {
        if (signUp && name.isBlank()) throw AuthError.Invalid("Введите имя")
        if (!EMAIL.matches(email)) throw AuthError.Invalid("Проверьте адрес почты")
        if (signUp && password.length < 8) throw AuthError.Invalid("Пароль — минимум 8 символов")
        if (signUp && (password.none { it.isDigit() } || password.none { it.isLetter() }))
            throw AuthError.Invalid("Пароль должен содержать буквы и цифры")
        if (!signUp && password.isEmpty()) throw AuthError.Invalid("Введите пароль")
    }

    companion object {
        private val EMAIL = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
        private const val ITERATIONS = 120_000

        fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.let { Base64.encodeToString(it, Base64.NO_WRAP) }

        fun hash(password: String, salt: String): String {
            val spec = PBEKeySpec(password.toCharArray(), Base64.decode(salt, Base64.NO_WRAP), ITERATIONS, 256)
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return Base64.encodeToString(bytes, Base64.NO_WRAP)
        }

        private fun constantTimeEquals(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }
}
