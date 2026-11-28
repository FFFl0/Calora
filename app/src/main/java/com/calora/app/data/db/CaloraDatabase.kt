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
        RecipeEntity::class, RecipeIngredientEntity::class,
    ],
    version = 2,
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

    companion object {
        fun build(context: Context): CaloraDatabase =
            Room.databaseBuilder(context, CaloraDatabase::class.java, "calora.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** v2: photo for user recipes. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE recipes ADD COLUMN photoUri TEXT")
            }
        }
    }
}
