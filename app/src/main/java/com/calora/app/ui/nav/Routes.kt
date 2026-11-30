package com.calora.app.ui.nav

import android.net.Uri
import com.calora.app.data.db.Meal
import java.time.LocalDate

object Routes {
    const val WELCOME = "welcome"
    const val SIGN_IN = "signin"
    const val SIGN_UP = "signup"
    const val ONBOARDING = "onboarding"

    const val TODAY = "today"
    const val DIARY = "diary"
    const val SCAN = "scan?date={date}&meal={meal}&mode={mode}"
    const val INSIGHTS = "insights"
    const val PROFILE = "profile"

    const val ADD = "add?date={date}&meal={meal}"
    const val FOOD = "food/{foodId}?date={date}&meal={meal}&grams={grams}"
    const val ENTRY = "entry/{entryId}"
    const val MANUAL = "manual?date={date}&meal={meal}&barcode={barcode}&foodId={foodId}"
    const val REVIEW = "review?uri={uri}&date={date}&meal={meal}"
    const val WEIGHT = "weight"
    const val BODY = "profile/body"
    const val TARGETS = "profile/targets"
    const val REMINDERS = "profile/reminders"
    const val PREMIUM = "premium"
    const val RECIPES = "recipes"
    const val MODERATION = "recipes/moderation"
    const val RECIPE = "recipe/{id}"
    const val MY_FOODS = "myfoods"
    const val AI_KEY = "profile/ai"
    const val HEALTH = "profile/health"

    fun scan(date: LocalDate = LocalDate.now(), meal: Meal? = null, mode: String = "photo") = "scan?date=${date.toEpochDay()}&meal=${meal?.name ?: ""}&mode=$mode"
    fun add(date: LocalDate, meal: Meal?) = "add?date=${date.toEpochDay()}&meal=${meal?.name ?: ""}"
    fun food(id: String, date: LocalDate, meal: Meal?, grams: Double? = null) =
        "food/${Uri.encode(id)}?date=${date.toEpochDay()}&meal=${meal?.name ?: ""}&grams=${grams ?: ""}"
    fun entry(id: String) = "entry/$id"
    fun manual(date: LocalDate, meal: Meal?, barcode: String? = null, foodId: String? = null) =
        "manual?date=${date.toEpochDay()}&meal=${meal?.name ?: ""}&barcode=${barcode ?: ""}&foodId=${foodId?.let { Uri.encode(it) } ?: ""}"
    fun review(uri: String, date: LocalDate, meal: Meal?) = "review?uri=${Uri.encode(uri)}&date=${date.toEpochDay()}&meal=${meal?.name ?: ""}"
    fun recipe(id: String?) = "recipe/${id ?: "new"}"
}
