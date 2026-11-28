package com.calora.app

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import com.calora.app.work.ensureNotificationChannel
import kotlinx.coroutines.launch

class CaloraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WorkManager.initialize(this, Configuration.Builder().build())
        ensureNotificationChannel(this)
        container.appScope.launch { container.foods.ensureSeeded() }
    }
}
