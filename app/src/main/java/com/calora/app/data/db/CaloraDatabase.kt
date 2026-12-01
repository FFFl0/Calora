package com.calora.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class Converters {
    @TypeConverter fun sex(v: Sex): String = v.name
    @TypeConverter fun sex(v: String): Sex = Sex.valueOf(v)
    @TypeConverter fun goal(v: Goal): String = v.name
    @TypeConverter fun goal(v: String): Goal = Goal.valueOf(v)
    @TypeConverter fun meal(v: Meal): String = v.name
    @TypeConverter fun meal(v: String): Meal = Meal.valueOf(v)
    @TypeConverter fun source(v: FoodSource): String = v.name
    @TypeConverter fun source(v: String): FoodSource = FoodSource.valueOf(v)
    @TypeConverter fun activity(v: ActivityLevel): String = v.name
    @TypeConverter fun activity(v: String): ActivityLevel = ActivityLevel.valueOf(v)
}

@Database(
    entities = [
        UserEntity::class, ProfileEntity::class, FoodEntity::class, FavoriteEntity::class,
        DiaryEntryEntity::class, WeightEntity::class, DayLogEntity::class,
        RecipeEntity::class, RecipeIngredientEntity::class, MealSetEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class CaloraDatabase : RoomDatabase() {
    abstract fun users(): UserDao
    abstract fun profiles(): ProfileDao
    abstract fun foods(): FoodDao
    abstract fun diary(): DiaryDao
    abstract fun weights(): WeightDao
    abstract fun dayLogs(): DayLogDao
    abstract fun recipes(): RecipeDao
    abstract fun mealSets(): MealSetDao
    abstract fun wipe(): WipeDao

    companion object {
        fun build(context: Context): CaloraDatabase =
            Room.databaseBuilder(context, CaloraDatabase::class.java, "calora.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /** v2: photo for user recipes. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN photoUri TEXT")
            }
        }

        /** v3: water and steps per day, saved meal sets. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_logs ADD COLUMN waterMl INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE day_logs ADD COLUMN steps INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `meal_sets` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, `name` TEXT NOT NULL, `items` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `usedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_sets_userId` ON `meal_sets` (`userId`)")
            }
        }
    }
}
