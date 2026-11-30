package com.calora.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.CaloraTheme
import com.calora.app.ui.theme.ThemeMode

/** Shown by Health Connect when the user asks why Calora wants access to health data. */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CaloraTheme(ThemeMode.SYSTEM) {
                val c = Calora.colors
                Column(Modifier.fillMaxSize().background(c.paper).systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
                    Kicker("Calora и Health Connect")
                    Spacer(Modifier.height(12.dp))
                    Text("Зачем Calora данные о здоровье", style = Calora.type.display, color = c.ink)
                    Spacer(Modifier.height(16.dp))
                    listOf(
                        "Шаги — чтобы показывать их на экране «Сегодня».",
                        "Активные калории — чтобы прибавлять их к дневной норме вместо ручного ввода активности.",
                        "Вес — чтобы измерения с умных весов попадали в историю веса и норма пересчитывалась сама.",
                        "Calora только читает эти данные и ничего не записывает в Health Connect.",
                        "Данные хранятся на устройстве. Если включена облачная синхронизация, шаги и активность за день синхронизируются вместе с дневником.",
                        "Отключить доступ можно в любой момент: Настройки → Health Connect → Calora.",
                    ).forEach { Text("— $it", style = Calora.type.body, color = c.ink, modifier = Modifier.padding(vertical = 6.dp)) }
                    Spacer(Modifier.height(24.dp))
                    CaloraButton("Понятно", { finish() }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
