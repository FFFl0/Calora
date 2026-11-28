package com.calora.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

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
data class OffProduct(
    val code: String? = null,
    @SerialName("product_name") val productName: String? = null,
    @SerialName("product_name_ru") val productNameRu: String? = null,
    @SerialName("product_name_en") val productNameEn: String? = null,
    val brands: String? = null,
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
    val displayName: String? get() = listOf(productNameRu, productName, productNameEn).firstOrNull { !it.isNullOrBlank() }?.trim()
}
