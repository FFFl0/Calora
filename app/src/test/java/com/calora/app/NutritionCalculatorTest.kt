package com.calora.app

import com.calora.app.data.db.ActivityLevel
import com.calora.app.data.db.Goal
import com.calora.app.data.db.Sex
import com.calora.app.domain.Macros
import com.calora.app.domain.NutritionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionCalculatorTest {
    @Test fun mifflinStJeorMatchesReference() {
        // 30-year-old woman, 165 cm, 60 kg: 10*60 + 6.25*165 − 5*30 − 161 = 1320.25
        assertEquals(1320.25, NutritionCalculator.bmr(Sex.FEMALE, 30, 165.0, 60.0), 0.01)
        // 40-year-old man, 180 cm, 85 kg: 850 + 1125 − 200 + 5 = 1780
        assertEquals(1780.0, NutritionCalculator.bmr(Sex.MALE, 40, 180.0, 85.0), 0.01)
    }

    @Test fun targetsAreConsistentWithAtwater() {
        val t = NutritionCalculator.targets(Sex.MALE, 40, 180.0, 85.0, ActivityLevel.MODERATE, Goal.LOSE)
        val fromMacros = t.protein * 4 + t.fat * 9 + t.carbs * 4
        assertTrue("macros ≈ kcal", kotlin.math.abs(fromMacros - t.kcal) < 15)
        assertEquals(2210, t.kcal) // 1780 × 1.55 × 0.8 = 2207 → rounded to 10
    }

    @Test fun lossNeverBelowFloor() {
        val t = NutritionCalculator.targets(Sex.FEMALE, 70, 150.0, 42.0, ActivityLevel.SEDENTARY, Goal.LOSE)
        assertTrue(t.kcal >= 1200)
    }

    @Test fun portionScalingIsLinear() {
        val per100 = Macros(130.0, 2.7, 0.3, 28.2)
        val m = Macros.of(per100, 180.0)
        assertEquals(234.0, m.kcal, 0.001)
        assertEquals(50.76, m.carbs, 0.001)
    }
}
