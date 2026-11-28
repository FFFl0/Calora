package com.calora.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.prefs.UserSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class NeedsProfile(val userId: String) : SessionState
    data class Ready(val userId: String) : SessionState
}

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModel(c: AppContainer) : ViewModel() {
    val state: StateFlow<SessionState> = c.auth.currentUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(SessionState.SignedOut)
        else c.profiles.observe(uid).map { p -> if (p == null) SessionState.NeedsProfile(uid) else SessionState.Ready(uid) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SessionState.Loading)

    val settings: StateFlow<UserSettings> = c.auth.currentUserId.flatMapLatest { uid ->
        if (uid == null) flowOf(UserSettings()) else c.settings.settings(uid)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())
}
