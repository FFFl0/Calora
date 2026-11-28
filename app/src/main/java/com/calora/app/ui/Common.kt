package com.calora.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.calora.app.AppContainer
import com.calora.app.CaloraApp

/** Builds a ViewModel with access to the app container (manual DI). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val app = LocalContext.current.applicationContext as CaloraApp
    return viewModel(key = key, factory = viewModelFactory { initializer { create(app.container) } })
}

/** One-shot UI messages (snackbars) from ViewModels. */
data class UiMessage(val text: String, val action: String? = null, val id: Long = System.nanoTime())
