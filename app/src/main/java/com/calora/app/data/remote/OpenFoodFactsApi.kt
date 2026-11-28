package com.calora.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

/** Open Food Facts — open product database (ODbL). https://openfoodfacts.github.io/openfoodfacts-server/api/ */
interface OpenFoodFactsApi {
    @GET("api/v2/product/{code}.json")
    suspend fun product(
        @Path("code") code: String,
        @Query("fields") fields: String = FIELDS,
    ): OffProductResponse

    @GET("cgi/search.pl")
    suspend fun search(
        @Query("search_terms") terms: String,
        @Query("search_simple") simple: Int = 1,
        @Query("action") action: String = "process",
        @Query("json") json: Int = 1,
        @Query("page_size") pageSize: Int = 20,
        @Query("fields") fields: String = FIELDS,
    ): OffSearchResponse

    /** Search-a-licious (search.openfoodfacts.org) — the current full-text search service. */
    @GET
    suspend fun searchNew(
        @Url url: String = "https://search.openfoodfacts.org/search",
        @Query("q") q: String,
        @Query("page_size") pageSize: Int = 20,
        @Query("langs") langs: String = "ru,en",
        @Query("fields") fields: String = FIELDS,
    ): OffSearchNewResponse

    companion object {
        const val BASE = "https://world.openfoodfacts.org/"
        const val FIELDS = "code,product_name,product_name_ru,product_name_en,brands,nutriments,image_front_small_url,serving_quantity"
    }
}

@Serializable
data class OffProductResponse(val status: Int = 0, val product: OffProduct? = null)

@Serializable
data class OffSearchResponse(val count: Int = 0, val products: List<OffProduct> = emptyList())

@Serializable
data class OffSearchNewResponse(val hits: List<OffProduct> = emptyList(), val count: Int = 0)

/** OFF fields come back as a string, a list or a per-language map depending on the endpoint. */
private fun JsonElement?.text(): String? = when (this) {
    is JsonPrimitive -> contentOrNullSafe()
    is JsonArray -> firstOrNull()?.text()
    is JsonObject -> (this["ru"] ?: this["main"] ?: this["en"] ?: values.firstOrNull()).text()
    else -> null
}?.trim()?.takeIf { it.isNotEmpty() }

private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is kotlinx.serialization.json.JsonNull) null else content

@Serializable
data class OffProduct(
    val code: String? = null,
    @SerialName("product_name") val productName: JsonElement? = null,
    @SerialName("product_name_ru") val productNameRu: JsonElement? = null,
    @SerialName("product_name_en") val productNameEn: JsonElement? = null,
    @SerialName("brands") val brandsRaw: JsonElement? = null,
    val nutriments: Map<String, JsonElement> = emptyMap(),
    @SerialName("image_front_small_url") val image: String? = null,
    // OFF returns this as either a number or a string.
    @SerialName("serving_quantity") val servingQuantity: JsonElement? = null,
) {
    private fun n(key: String): Double? = (nutriments[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.replace(',', '.').toDoubleOrNull() }

    val kcal100: Double? get() = n("energy-kcal_100g") ?: n("energy_100g")?.let { it / 4.184 }
    val protein100: Double get() = n("proteins_100g") ?: 0.0
    val fat100: Double get() = n("fat_100g") ?: 0.0
    val carbs100: Double get() = n("carbohydrates_100g") ?: 0.0
    val serving: Double? get() = (servingQuantity as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
    val displayName: String? get() = listOf(productNameRu, productName, productNameEn).firstNotNullOfOrNull { it.text() }
    val brands: String? get() = brandsRaw.text()
}
