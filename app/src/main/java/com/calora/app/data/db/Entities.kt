package com.calora.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

enum class Sex { FEMALE, MALE }
enum class Goal { LOSE, MAINTAIN, GAIN }
enum class Meal { BREAKFAST, LUNCH, DINNER, SNACK }
enum class FoodSource { SEED, OFF, CUSTOM, RECIPE, COMMUNITY }
enum class UnitSystem { METRIC, IMPERIAL }

/** Activity multiplier for TDEE (FAO/WHO PAL bands). */
enum class ActivityLevel(val factor: Double) {
    SEDENTARY(1.2), LIGHT(1.375), MODERATE(1.55), HIGH(1.725), ATHLETE(1.9)
}

@Entity(tableName = "users", indices = [Index(value = ["email"], unique = true)])
data class UserEntity(
    @PrimaryKey val id: String,
    val email: String,
    val displayName: String,
    /** PBKDF2 hash for offline sign-in; empty for cloud-only sessions restored from tokens. */
    val passwordHash: String,
    val salt: String,
    val cloudLinked: Boolean,
    val createdAt: Long,
)

@Serializable
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey @SerialName("user_id") val userId: String,
    val sex: Sex,
    val age: Int,
    @SerialName("height_cm") val heightCm: Double,
    @SerialName("start_weight_kg") val startWeightKg: Double,
    @SerialName("target_weight_kg") val targetWeightKg: Double,
    val activity: ActivityLevel,
    val goal: Goal,
    @SerialName("kcal_target") val kcalTarget: Int,
    @SerialName("protein_g") val proteinG: Int,
    @SerialName("fat_g") val fatG: Int,
    @SerialName("carbs_g") val carbsG: Int,
    /** When true targets are recomputed from body data; false = user edited them by hand. */
    @SerialName("auto_targets") val autoTargets: Boolean = true,
    @SerialName("updated_at") val updatedAt: Long,
    @Transient val dirty: Boolean = true,
)

@Serializable
@Entity(
    tableName = "foods",
    indices = [Index("barcode"), Index("userId"), Index("searchKey")],
)
data class FoodEntity(
    @PrimaryKey val id: String,
    /** null for shared catalogue rows (seed, Open Food Facts cache). */
    @SerialName("user_id") val userId: String?,
    val name: String,
    @SerialName("name_en") val nameEn: String = "",
    val brand: String = "",
    val barcode: String? = null,
    @SerialName("kcal_100") val kcal100: Double,
    @SerialName("protein_100") val protein100: Double,
    @SerialName("fat_100") val fat100: Double,
    @SerialName("carbs_100") val carbs100: Double,
    /** Typical portion in grams, used as the default weight. */
    @SerialName("serving_g") val servingG: Double = 100.0,
    val category: String = "",
    val source: FoodSource,
    @SerialName("image_url") val imageUrl: String? = null,
    /** Lower-cased "name nameEn brand" for LIKE search. */
    @Transient val searchKey: String = "",
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    @Transient val dirty: Boolean = false,
)

@Entity(tableName = "favorites", primaryKeys = ["userId", "foodId"])
data class FavoriteEntity(val userId: String, val foodId: String, val createdAt: Long)

@Serializable
@Entity(tableName = "diary_entries", indices = [Index(value = ["userId", "date"])])
data class DiaryEntryEntity(
    @PrimaryKey val id: String,
    @SerialName("user_id") val userId: String,
    /** LocalDate.toEpochDay() */
    val date: Long,
    val meal: Meal,
    @SerialName("food_id") val foodId: String?,
    val name: String,
    val brand: String = "",
    val grams: Double,
    // Per-100 g snapshot keeps the entry stable if the catalogue row changes.
    @SerialName("kcal_100") val kcal100: Double,
    @SerialName("protein_100") val protein100: Double,
    @SerialName("fat_100") val fat100: Double,
    @SerialName("carbs_100") val carbs100: Double,
    /** Local file:// URI of the meal photo. Not synced. */
    @Transient val photoUri: String? = null,
    /** True when grams/composition came from a photo estimate. */
    val estimated: Boolean = false,
    @SerialName("eaten_at") val eatenAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    @Transient val dirty: Boolean = true,
) {
    val kcal get() = kcal100 * grams / 100.0
    val protein get() = protein100 * grams / 100.0
    val fat get() = fat100 * grams / 100.0
    val carbs get() = carbs100 * grams / 100.0
}

@Serializable
@Entity(tableName = "weights", indices = [Index(value = ["userId", "date"])])
data class WeightEntity(
    @PrimaryKey val id: String,
    @SerialName("user_id") val userId: String,
    val date: Long,
    @SerialName("weight_kg") val weightKg: Double,
    val note: String = "",
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    @Transient val dirty: Boolean = true,
)

@Serializable
@Entity(tableName = "day_logs", primaryKeys = ["userId", "date"])
data class DayLogEntity(
    @SerialName("user_id") val userId: String,
    val date: Long,
    @SerialName("activity_kcal") val activityKcal: Int = 0,
    val note: String = "",
    @SerialName("water_ml") val waterMl: Int = 0,
    /** From Health Connect when connected. */
    val steps: Int = 0,
    @SerialName("updated_at") val updatedAt: Long,
    @Transient val dirty: Boolean = true,
)

@Serializable
@Entity(tableName = "recipes", indices = [Index("userId")])
data class RecipeEntity(
    @PrimaryKey val id: String,
    @SerialName("user_id") val userId: String,
    val name: String,
    /** Cooked weight of the whole batch; nutrition per 100 g is derived from it. */
    @SerialName("yield_g") val yieldG: Double,
    val servings: Int,
    val instructions: String = "",
    /** The generated FoodEntity that represents this recipe in search. */
    @SerialName("food_id") val foodId: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    @Transient val dirty: Boolean = true,
    /** Local file:// URI of the recipe photo. Device-only, not synced. */
    @Transient val photoUri: String? = null,
)

@Serializable
@Entity(tableName = "recipe_ingredients", indices = [Index("recipeId")])
data class RecipeIngredientEntity(
    @PrimaryKey val id: String,
    @SerialName("recipe_id") val recipeId: String,
    @SerialName("food_id") val foodId: String?,
    val name: String,
    val grams: Double,
    @SerialName("kcal_100") val kcal100: Double,
    @SerialName("protein_100") val protein100: Double,
    @SerialName("fat_100") val fat100: Double,
    @SerialName("carbs_100") val carbs100: Double,
)

/**
 * A saved combination of foods ("мой обычный завтрак") added to the diary in one tap.
 * [items] is a JSON array of [MealSetItem]. Device-only.
 */
@Entity(tableName = "meal_sets", indices = [Index("userId")])
data class MealSetEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val items: String,
    val createdAt: Long,
    val usedAt: Long = 0,
)

@Serializable
data class MealSetItem(
    val foodId: String? = null,
    val name: String,
    val brand: String = "",
    val grams: Double,
    val kcal100: Double, val protein100: Double, val fat100: Double, val carbs100: Double,
)
