package com.calora.app

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.calora.app.data.ai.MealAnalyzer
import com.calora.app.ui.scan.newMealPhotoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Regression: a camera photo saved to app storage must open for analysis. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MealPhotoTest {
    @Test fun loadsAndDownscalesSavedPhoto() {
        val ctx = ApplicationProvider.getApplicationContext<CaloraApp>()
        val file = newMealPhotoFile(ctx)
        val src = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        file.outputStream().use { src.compress(Bitmap.CompressFormat.JPEG, 90, it) }

        val b = MealAnalyzer(ctx).loadBitmap(Uri.fromFile(file), 1280)
        assertTrue("longest side ≤ 1280, was ${b.width}", maxOf(b.width, b.height) <= 1280)
        assertEquals(4f / 3f, b.width.toFloat() / b.height, 0.02f)
    }
}
