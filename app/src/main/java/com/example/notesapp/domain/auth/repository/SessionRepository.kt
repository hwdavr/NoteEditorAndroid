package com.example.notesapp.domain.auth.repository

import com.example.notesapp.domain.auth.model.SessionState
import com.example.notesapp.domain.auth.model.SignInResult
import com.example.notesapp.domain.auth.model.SignOutResult
import kotlinx.coroutines.flow.StateFlow

interface SessionRepository {
    val state: StateFlow<SessionState>

    suspend fun restore()

    suspend fun signIn(): SignInResult

    suspend fun signOut(): SignOutResult

    suspend fun expire(generation: Long)
}
