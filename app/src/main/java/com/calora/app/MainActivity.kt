package com.calora.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.calora.app.ui.CaloraRoot
import com.calora.app.ui.SessionViewModel
import com.calora.app.ui.appViewModel
import com.calora.app.ui.theme.CaloraTheme
import com.calora.app.ui.theme.ThemeMode
import android.graphics.Color as AColor

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) com.calora.app.billing.RuStorePay.proceedIntent(intent)
        setContent {
            val session = appViewModel { SessionViewModel(it) }
            val state by session.state.collectAsStateWithLifecycle()
            val settings by session.settings.collectAsStateWithLifecycle()
            val dark = when (settings.theme) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
            androidx.compose.runtime.SideEffect {
            enableEdgeToEdge(
                statusBarStyle = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
                navigationBarStyle = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT),
            )
            }
            CaloraTheme(settings.theme) {
                CaloraRoot(state)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        com.calora.app.billing.RuStorePay.proceedIntent(intent)
    }
}
