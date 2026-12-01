package com.duoc.prestaaula.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duoc.prestaaula.data.repository.UserRepository
import com.duoc.prestaaula.data.session.SessionManager
import com.duoc.prestaaula.domain.model.UserProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SessionState {
    data object Loading : SessionState
    data object LoggedOut : SessionState
    data class LoggedIn(val user: UserProfile) : SessionState
}

class SessionViewModel(
    private val userRepository: UserRepository,
    private val sessionManager: SessionManager
) : ViewModel() {
    val state: StateFlow<SessionState> = sessionManager.current
        .map { session ->
            if (session == null) SessionState.LoggedOut else SessionState.LoggedIn(session.user)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SessionState.Loading)

    fun logout() {
        val active = sessionManager.logout() ?: return
        viewModelScope.launch { userRepository.logout(active.token) }
    }
}
