package com.calora.app

import android.content.Context
import com.calora.app.billing.PremiumRepository
import com.calora.app.data.ai.MealAnalyzer
import com.calora.app.data.catalog.RecipeCatalog
import com.calora.app.data.db.CaloraDatabase
import com.calora.app.data.prefs.SettingsStore
import com.calora.app.data.repo.AuthRepository
import com.calora.app.data.repo.DiaryRepository
import com.calora.app.data.repo.FoodRepository
import com.calora.app.data.repo.ProfileRepository
import com.calora.app.data.repo.RecipeRepository
import com.calora.app.data.repo.SyncRepository
import com.calora.app.data.repo.WeightRepository
import com.calora.app.export.ExportRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency graph — one instance of each repository per process. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db = CaloraDatabase.build(context)
    val settings = SettingsStore(context)
    val auth = AuthRepository(db, settings)
    val catalog = RecipeCatalog(context)
    val foods = FoodRepository(context, db, catalog)
    val diary = DiaryRepository(db)
    val mealSets = com.calora.app.data.repo.MealSetRepository(db, diary)
    val weights = WeightRepository(db)
    val profiles = ProfileRepository(db)
    val recipes = RecipeRepository(db)
    val sync = SyncRepository(db, settings, auth)
    val community = com.calora.app.data.repo.CommunityRepository(context, db, settings, auth, catalog)
    val premium = PremiumRepository(context, settings, appScope)
    val analyzer = MealAnalyzer(context)
    val export = ExportRepository(context, db)
    val health = com.calora.app.data.health.HealthConnectRepository(context, diary, weights, profiles)

    init {
        // Approved community recipes: cached copy first, then a refresh when online.
        if (community.available) appScope.launch { community.loadCache(); community.refreshApproved() }
    }
}
