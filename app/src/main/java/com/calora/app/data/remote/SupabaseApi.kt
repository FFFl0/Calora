package com.calora.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/**
 * Supabase GoTrue + PostgREST. The anon key is attached by an interceptor;
 * row access is restricted by RLS policies (see supabase/schema.sql).
 */
interface SupabaseApi {
    @POST("auth/v1/signup")
    suspend fun signUp(@Body body: AuthRequest): AuthResponse

    @POST("auth/v1/token")
    suspend fun signIn(@Query("grant_type") grant: String = "password", @Body body: AuthRequest): AuthResponse

    @POST("auth/v1/token")
    suspend fun refresh(@Query("grant_type") grant: String = "refresh_token", @Body body: RefreshRequest): AuthResponse

    @POST("rest/v1/{table}")
    suspend fun upsert(
        @Header("Authorization") bearer: String,
        @Path("table") table: String,
        @Query("on_conflict") onConflict: String,
        @Body rows: JsonArray,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates,return=minimal",
    )

    @GET("rest/v1/{table}")
    suspend fun select(
        @Header("Authorization") bearer: String,
        @Path("table") table: String,
        @QueryMap filters: Map<String, String>,
    ): List<JsonObject>
}

@Serializable
data class AuthRequest(val email: String, val password: String, val data: Map<String, String>? = null)

@Serializable
data class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class AuthResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseUser? = null,
    // signUp without session returns the user fields at the top level
    val id: String? = null,
)

@Serializable
data class SupabaseUser(val id: String, val email: String? = null)
