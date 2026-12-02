package com.example.notesapp.di

import com.example.notesapp.BuildConfig
import com.example.notesapp.data.auth.local.AndroidSessionStore
import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Config
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.Auth0WebAuthGateway
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.domain.auth.repository.SessionRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindingsModule {
    @Binds
    @Singleton
    abstract fun bindSessionRepository(repository: DefaultSessionRepository): SessionRepository

    @Binds
    @Singleton
    abstract fun bindAuth0Gateway(gateway: Auth0WebAuthGateway): Auth0Gateway

    @Binds
    @Singleton
    abstract fun bindSessionStore(store: AndroidSessionStore): SessionStore
}

@Module
@InstallIn(SingletonComponent::class)
object AuthConfigModule {
    @Provides
    @Singleton
    fun provideAuth0Config(): Auth0Config = Auth0Config(
        domain = BuildConfig.AUTH0_DOMAIN,
        clientId = BuildConfig.AUTH0_CLIENT_ID,
        audience = BuildConfig.AUTH0_AUDIENCE,
        scheme = BuildConfig.AUTH0_SCHEME
    )
}
