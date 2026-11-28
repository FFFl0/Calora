package com.calora.app

import android.app.Application
import androidx.work.Configuration
import com.calora.app.work.ensureNotificationChannel
import kotlinx.coroutines.launch

class CaloraApp : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    // WorkManager initialises lazily from this provider (default initializer is removed in the manifest).
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ensureNotificationChannel(this)
        container.appScope.launch { container.foods.ensureSeeded() }
    }
}
