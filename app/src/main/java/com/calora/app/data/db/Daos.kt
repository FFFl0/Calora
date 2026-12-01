package com.calora.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: UserEntity)

    @Upsert
    suspend fun upsert(user: UserEntity)

    @Query("SELECT * FROM users WHERE lower(email) = lower(:email) LIMIT 1")
    suspend fun byEmail(email: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id")
    suspend fun byId(id: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id")
    fun observe(id: String): Flow<UserEntity?>

    @Query("UPDATE users SET displayName = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles WHERE userId = :userId")
    fun observe(userId: String): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles WHERE userId = :userId")
    suspend fun get(userId: String): ProfileEntity?

    @Upsert
    suspend fun upsert(profile: ProfileEntity)

    @Query("SELECT * FROM profiles WHERE userId = :userId AND dirty = 1")
    suspend fun dirty(userId: String): List<ProfileEntity>

    @Query("UPDATE profiles SET dirty = 0 WHERE userId = :userId AND updatedAt <= :upTo")
    suspend fun markClean(userId: String, upTo: Long)
}

@Dao
interface FoodDao {
    @Query("SELECT COUNT(*) FROM foods WHERE source = 'SEED'")
    suspend fun seedCount(): Int

    @Query("SELECT * FROM foods WHERE source = 'SEED' AND deleted = 0")
    suspend fun seedRows(): List<FoodEntity>

    @Query("SELECT * FROM foods WHERE source = 'COMMUNITY'")
    suspend fun communityRows(): List<FoodEntity>

    @Upsert
    suspend fun upsertAll(foods: List<FoodEntity>)

    @Upsert
    suspend fun upsert(food: FoodEntity)

    @Query("SELECT * FROM foods WHERE id = :id")
    suspend fun byId(id: String): FoodEntity?

    @Query("SELECT * FROM foods WHERE id = :id")
    fun observe(id: String): Flow<FoodEntity?>

    @Query("SELECT * FROM foods WHERE barcode = :barcode AND deleted = 0 AND (userId IS NULL OR userId = :userId) LIMIT 1")
    suspend fun byBarcode(barcode: String, userId: String): FoodEntity?

    /**
     * Prefix matches rank above infix matches; the user's own foods and recipes
     * rank above the shared catalogue.
     */
    @Query(
        """
        SELECT * FROM foods
        WHERE deleted = 0 AND (userId IS NULL OR userId = :userId)
          AND searchKey LIKE '%' || :q || '%'
        ORDER BY
          CASE WHEN searchKey LIKE :q || '%' THEN 0 WHEN searchKey LIKE '% ' || :q || '%' THEN 1 ELSE 2 END,
          CASE WHEN userId IS NULL THEN 1 ELSE 0 END,
          length(name)
        LIMIT :limit
        """
    )
    suspend fun search(q: String, userId: String, limit: Int = 40): List<FoodEntity>

    @Query("SELECT * FROM foods WHERE userId = :userId AND source = 'CUSTOM' AND deleted = 0 ORDER BY name")
    fun observeCustom(userId: String): Flow<List<FoodEntity>>

    @Query(
        """
        SELECT f.* FROM foods f INNER JOIN favorites fav ON fav.foodId = f.id
        WHERE fav.userId = :userId AND f.deleted = 0 ORDER BY fav.createdAt DESC
        """
    )
    fun observeFavorites(userId: String): Flow<List<FoodEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE userId = :userId AND foodId = :foodId)")
    fun observeIsFavorite(userId: String, foodId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE userId = :userId AND foodId = :foodId")
    suspend fun removeFavorite(userId: String, foodId: String)

    @Query("SELECT * FROM foods WHERE userId = :userId AND dirty = 1")
    suspend fun dirty(userId: String): List<FoodEntity>

    @Query("UPDATE foods SET dirty = 0 WHERE userId = :userId AND updatedAt <= :upTo")
    suspend fun markClean(userId: String, upTo: Long)
}

data class RecentFood(
    val foodId: String,
    val name: String,
    val brand: String,
    val kcal100: Double,
    val protein100: Double,
    val fat100: Double,
    val carbs100: Double,
    val lastGrams: Double,
    val lastUsed: Long,
    val uses: Int,
)

data class DayTotals(
    val date: Long,
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
    val entries: Int,
)

@Dao
interface DiaryDao {
    @Query("SELECT * FROM diary_entries WHERE userId = :userId AND date = :date AND deleted = 0 ORDER BY eatenAt")
    fun observeDay(userId: String, date: Long): Flow<List<DiaryEntryEntity>>

    @Query("SELECT * FROM diary_entries WHERE userId = :userId AND date = :date AND deleted = 0 ORDER BY eatenAt")
    suspend fun day(userId: String, date: Long): List<DiaryEntryEntity>

    @Query("SELECT * FROM diary_entries WHERE id = :id")
    suspend fun byId(id: String): DiaryEntryEntity?

    @Query("SELECT * FROM diary_entries WHERE id = :id")
    fun observe(id: String): Flow<DiaryEntryEntity?>

    @Upsert
    suspend fun upsert(e: DiaryEntryEntity)

    @Upsert
    suspend fun upsertAll(e: List<DiaryEntryEntity>)

    @Query(
        """
        SELECT date,
          SUM(kcal100 * grams / 100.0) AS kcal,
          SUM(protein100 * grams / 100.0) AS protein,
          SUM(fat100 * grams / 100.0) AS fat,
          SUM(carbs100 * grams / 100.0) AS carbs,
          COUNT(*) AS entries
        FROM diary_entries
        WHERE userId = :userId AND deleted = 0 AND date BETWEEN :from AND :to
        GROUP BY date ORDER BY date
        """
    )
    fun observeTotals(userId: String, from: Long, to: Long): Flow<List<DayTotals>>

    @Query(
        """
        SELECT date,
          SUM(kcal100 * grams / 100.0) AS kcal,
          SUM(protein100 * grams / 100.0) AS protein,
          SUM(fat100 * grams / 100.0) AS fat,
          SUM(carbs100 * grams / 100.0) AS carbs,
          COUNT(*) AS entries
        FROM diary_entries
        WHERE userId = :userId AND deleted = 0 AND date BETWEEN :from AND :to
        GROUP BY date ORDER BY date
        """
    )
    suspend fun totals(userId: String, from: Long, to: Long): List<DayTotals>

    @Query(
        """
        SELECT foodId, name, brand, kcal100, protein100, fat100, carbs100,
          grams AS lastGrams, MAX(eatenAt) AS lastUsed, COUNT(*) AS uses
        FROM diary_entries
        WHERE userId = :userId AND deleted = 0 AND foodId IS NOT NULL
        GROUP BY foodId ORDER BY lastUsed DESC LIMIT :limit
        """
    )
    fun observeRecent(userId: String, limit: Int = 30): Flow<List<RecentFood>>

    @Query("SELECT DISTINCT date FROM diary_entries WHERE userId = :userId AND deleted = 0 ORDER BY date DESC")
    suspend fun loggedDates(userId: String): List<Long>

    @Query("SELECT * FROM diary_entries WHERE userId = :userId AND deleted = 0 ORDER BY date, eatenAt")
    suspend fun all(userId: String): List<DiaryEntryEntity>

    @Query("SELECT * FROM diary_entries WHERE userId = :userId AND dirty = 1")
    suspend fun dirty(userId: String): List<DiaryEntryEntity>

    @Query("UPDATE diary_entries SET dirty = 0 WHERE userId = :userId AND updatedAt <= :upTo")
    suspend fun markClean(userId: String, upTo: Long)
}

@Dao
interface WeightDao {
    @Query("SELECT * FROM weights WHERE userId = :userId AND deleted = 0 ORDER BY date ASC, updatedAt ASC")
    fun observeAll(userId: String): Flow<List<WeightEntity>>

    @Query("SELECT * FROM weights WHERE userId = :userId AND deleted = 0 ORDER BY date ASC")
    suspend fun all(userId: String): List<WeightEntity>

    @Query("SELECT * FROM weights WHERE id = :id")
    suspend fun byId(id: String): WeightEntity?

    @Query("SELECT * FROM weights WHERE userId = :userId AND date = :date AND deleted = 0 LIMIT 1")
    suspend fun onDate(userId: String, date: Long): WeightEntity?

    @Upsert
    suspend fun upsert(w: WeightEntity)

    @Upsert
    suspend fun upsertAll(w: List<WeightEntity>)

    @Query("SELECT * FROM weights WHERE userId = :userId AND dirty = 1")
    suspend fun dirty(userId: String): List<WeightEntity>

    @Query("UPDATE weights SET dirty = 0 WHERE userId = :userId AND updatedAt <= :upTo")
    suspend fun markClean(userId: String, upTo: Long)
}

@Dao
interface DayLogDao {
    @Query("SELECT * FROM day_logs WHERE userId = :userId AND date = :date")
    fun observe(userId: String, date: Long): Flow<DayLogEntity?>

    @Query("SELECT * FROM day_logs WHERE userId = :userId AND date = :date")
    suspend fun get(userId: String, date: Long): DayLogEntity?

    @Query("SELECT * FROM day_logs WHERE userId = :userId AND date BETWEEN :from AND :to")
    fun observeRange(userId: String, from: Long, to: Long): Flow<List<DayLogEntity>>

    @Upsert
    suspend fun upsert(d: DayLogEntity)

    @Upsert
    suspend fun upsertAll(d: List<DayLogEntity>)

    @Query("SELECT * FROM day_logs WHERE userId = :userId AND dirty = 1")
    suspend fun dirty(userId: String): List<DayLogEntity>

    @Query("UPDATE day_logs SET dirty = 0 WHERE userId = :userId AND updatedAt <= :upTo")
    suspend fun markClean(userId: String, upTo: Long)
}

data class RecipeWithIngredients(
    val recipe: RecipeEntity,
    val ingredients: List<RecipeIngredientEntity>,
)

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes WHERE userId = :userId AND deleted = 0 ORDER BY updatedAt DESC")
    fun observeAll(userId: String): Flow<List<RecipeEntity>>

    @Query("SELECT COUNT(*) FROM recipes WHERE userId = :userId AND deleted = 0")
    suspend fun count(userId: String): Int

    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun byId(id: String): RecipeEntity?

    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun ingredients(recipeId: String): List<RecipeIngredientEntity>

    @Upsert
    suspend fun upsert(r: RecipeEntity)

    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId")
    suspend fun clearIngredients(recipeId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredients(list: List<RecipeIngredientEntity>)

    @Transaction
    suspend fun replace(r: RecipeEntity, ingredients: List<RecipeIngredientEntity>) {
        upsert(r)
        clearIngredients(r.id)
        insertIngredients(ingredients)
    }

    @Query("SELECT * FROM recipes WHERE userId = :userId AND dirty = 1")
    suspend fun dirty(userId: String): List<RecipeEntity>

    @Query("UPDATE recipes SET dirty = 0 WHERE userId = :userId AND updatedAt <= :upTo")
    suspend fun markClean(userId: String, upTo: Long)
}

@Dao
interface MealSetDao {
    @Query("SELECT * FROM meal_sets WHERE userId = :userId ORDER BY usedAt DESC, createdAt DESC")
    fun observe(userId: String): Flow<List<MealSetEntity>>

    @Query("SELECT * FROM meal_sets WHERE id = :id")
    suspend fun byId(id: String): MealSetEntity?

    @Upsert
    suspend fun upsert(s: MealSetEntity)

    @Query("DELETE FROM meal_sets WHERE id = :id")
    suspend fun delete(id: String)
}

/** Removes everything a user stored on this device (account deletion). */
@Dao
interface WipeDao {
    @Query("DELETE FROM recipe_ingredients WHERE recipeId IN (SELECT id FROM recipes WHERE userId = :userId)") suspend fun ingredients(userId: String)
    @Query("DELETE FROM recipes WHERE userId = :userId") suspend fun recipes(userId: String)
    @Query("DELETE FROM diary_entries WHERE userId = :userId") suspend fun diary(userId: String)
    @Query("DELETE FROM weights WHERE userId = :userId") suspend fun weights(userId: String)
    @Query("DELETE FROM day_logs WHERE userId = :userId") suspend fun dayLogs(userId: String)
    @Query("DELETE FROM favorites WHERE userId = :userId") suspend fun favorites(userId: String)
    @Query("DELETE FROM meal_sets WHERE userId = :userId") suspend fun mealSets(userId: String)
    @Query("DELETE FROM foods WHERE userId = :userId") suspend fun foods(userId: String)
    @Query("DELETE FROM profiles WHERE userId = :userId") suspend fun profile(userId: String)
    @Query("DELETE FROM users WHERE id = :userId") suspend fun user(userId: String)

    @androidx.room.Transaction
    suspend fun all(userId: String) {
        ingredients(userId); recipes(userId); diary(userId); weights(userId); dayLogs(userId)
        favorites(userId); mealSets(userId); foods(userId); profile(userId); user(userId)
    }
}
