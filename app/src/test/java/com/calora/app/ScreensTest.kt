package com.calora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.Goal
import com.calora.app.data.db.Meal
import com.calora.app.data.db.Sex
import com.calora.app.data.repo.BodyData
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage("build/screens/$name.png") }
    private fun waitText(t: String, ms: Long = 8000) = rule.waitUntil(ms) {
        // Robolectric's paused looper only runs delayed messages (debounces) when its clock moves.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        rule.onAllNodesWithText(t, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
    private fun click(t: String) { waitText(t); rule.onAllNodesWithText(t, substring = true, ignoreCase = true)[0].performClick(); rule.waitForIdle() }
    private fun type(index: Int, text: String) { rule.onAllNodes(hasSetTextAction())[index].performTextInput(text) }

    @Test fun onboardingFlow() {
        waitText("Создать аккаунт")
        shot("01_welcome")
        click("Создать аккаунт")
        type(0, "Анна"); type(1, "anna@example.com"); type(2, "short")
        click("Продолжить")
        shot("02_signup_validation")
        type(2, "12345word")
        click("Продолжить")
        waitText("Расскажите о себе", 15000)
        click("Женский"); type(0, "31")
        shot("03_onboarding_about")
        click("Далее")
        type(0, "168"); type(1, "71,5")
        click("Далее")
        click("Снижение веса"); type(0, "64")
        click("Далее")
        click("Средняя")
        shot("04_onboarding_activity")
        click("Далее")
        shot("05_onboarding_result")
        click("Начать дневник")
        waitText("Осталось на день", 15000)
        shot("06_today_empty")
    }

    @Test @Config(qualifiers = "w400dp-h2200dp-xhdpi")
    fun populatedScreens() {
        val c = ApplicationProvider.getApplicationContext<CaloraApp>().container
        runBlocking {
            c.foods.ensureSeeded()
            val uid = c.auth.signUp("Марк Орлов", "mark@example.com", "calora2026")
            c.profiles.saveBody(uid, BodyData(Sex.MALE, 34, 182.0, 86.4, 79.0, ActivityLevel.MODERATE, Goal.LOSE), keepManualTargets = false)
            c.settings.setPremium(uid, true, System.currentTimeMillis() + 86_400_000)
            val today = LocalDate.now()
            val pick = { q: String -> runBlocking { c.foods.searchLocal(q, uid).first() } }
            val plan = listOf(
                Triple(Meal.BREAKFAST, "Овсяная каша на молоке", 250.0), Triple(Meal.BREAKFAST, "Банан", 120.0),
                Triple(Meal.BREAKFAST, "Капучино", 250.0), Triple(Meal.LUNCH, "Гречка отварная", 180.0),
                Triple(Meal.LUNCH, "Куриная грудка запечённая", 160.0), Triple(Meal.LUNCH, "Салат из свежих овощей", 150.0),
                Triple(Meal.DINNER, "Лосось атлантический", 150.0), Triple(Meal.DINNER, "Рис бурый отварной", 150.0),
                Triple(Meal.SNACK, "Йогурт греческий 2%", 150.0), Triple(Meal.SNACK, "Миндаль", 30.0),
            )
            for (d in 0L..20L) {
                val date = today.minusDays(d)
                if (d == 9L) continue // a gap day, so empty days are visible
                plan.forEachIndexed { i, (meal, q, g) ->
                    if (d == 0L && meal == Meal.DINNER) return@forEachIndexed
                    val factor = 1.0 + ((d * 7 + i * 3) % 9 - 4) / 18.0 + if (date.dayOfWeek.value >= 6) 0.25 else 0.0
                    c.diary.add(uid, date, meal, pick(q), g * factor)
                }
                if (d % 3 == 1L) c.diary.setActivity(uid, date, 280 + (d.toInt() % 4) * 60)
            }
            for (d in 40L downTo 0L step 3) c.weights.log(uid, today.minusDays(d), 86.4 - (40 - d) * 0.09 + (d % 2) * 0.25)
            c.profiles.onWeightLogged(uid, c.weights.all(uid).last().weightKg)
        }
        waitText("Приёмы пищи", 15000)
        shot("10_today")
        click("DIARY"); waitText("Заметка дня"); shot("11_diary")
        click("INSIGHTS"); waitText("Средняя калорийность"); shot("12_insights_week")
        click("Месяц"); waitText("Калории по дням"); shot("13_insights_month")
        click("PROFILE"); waitText("Цели и нормы"); shot("14_profile")
        click("Вес и прогресс"); waitText("Достижения"); shot("15_weight")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("Calora Premium"); waitText("Больше, чем"); shot("16_premium")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("Дневная норма"); waitText("Нормы на день"); shot("17_targets")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("TODAY"); waitText("Добавить еду")
        click("Добавить еду"); waitText("Недавние"); shot("18_add_food")
        type(0, "кур"); waitText("Котлета куриная"); shot("19_search")
        click("Куриная грудка отварная"); waitText("Пищевая ценность"); shot("20_food_detail")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("Вручную"); waitText("Новый продукт"); shot("21_manual")
    }
}
