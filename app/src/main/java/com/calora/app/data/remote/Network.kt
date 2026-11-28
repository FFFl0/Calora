package com.calora.app.data.remote

import com.calora.app.BuildConfig
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

object Network {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        encodeDefaults = true
    }

    private val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val openFoodFacts: OpenFoodFactsApi by lazy {
        val client = base.newBuilder().addInterceptor { chain ->
            // OFF asks every client to identify itself.
            chain.proceed(chain.request().newBuilder().header("User-Agent", "Calora-Android/${BuildConfig.VERSION_NAME}").build())
        }.build()
        Retrofit.Builder()
            .baseUrl(OpenFoodFactsApi.BASE)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(OpenFoodFactsApi::class.java)
    }

    val supabaseConfigured: Boolean get() = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    val supabase: SupabaseApi? by lazy {
        if (!supabaseConfigured) return@lazy null
        val client = base.newBuilder().addInterceptor { chain ->
            val req = chain.request().newBuilder().header("apikey", BuildConfig.SUPABASE_ANON_KEY)
            if (chain.request().header("Authorization") == null) req.header("Authorization", "Bearer ${BuildConfig.SUPABASE_ANON_KEY}")
            chain.proceed(req.build())
        }.build()
        Retrofit.Builder()
            .baseUrl(BuildConfig.SUPABASE_URL.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(SupabaseApi::class.java)
    }
}
