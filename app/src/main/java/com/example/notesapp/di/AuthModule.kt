package com.example.notesapp.di

import com.example.notesapp.BuildConfig
import com.example.notesapp.data.auth.local.AndroidSessionStore
import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Config
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.Auth0RefreshTokenRenewer
import com.example.notesapp.data.auth.remote.Auth0TokenRenewer
import com.example.notesapp.data.auth.remote.Auth0WebAuthGateway
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.data.highlight.SandboxCodeHighlighter
import com.example.notesapp.data.notes.local.editor.AndroidDraftStore
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.data.notes.remote.NotesApiConfig
import com.example.notesapp.data.notes.remote.NotesService
import com.example.notesapp.data.notes.remote.createNotesService
import com.example.notesapp.data.notes.repository.DefaultCollectionsRepository
import com.example.notesapp.data.notes.repository.DefaultEditorNoteRepository
import com.example.notesapp.data.notes.repository.DefaultItemActionsRepository
import com.example.notesapp.data.notes.repository.DefaultNoteSyncRepository
import com.example.notesapp.data.notes.repository.DefaultNoteTitleRepository
import com.example.notesapp.data.theme.SharedPreferencesThemeRepository
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.domain.notes.repository.ItemActionsRepository
import com.example.notesapp.domain.notes.repository.NoteSyncRepository
import com.example.notesapp.domain.notes.repository.NoteTitleRepository
import com.example.notesapp.domain.theme.ThemeRepository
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

    @Binds
    abstract fun bindProtectedRequestSession(repository: DefaultSessionRepository): ProtectedRequestSession

    @Binds
    abstract fun bindVerifiedDraftAccount(repository: DefaultSessionRepository): VerifiedDraftAccount

    @Binds
    @Singleton
    abstract fun bindTokenRenewer(renewer: Auth0RefreshTokenRenewer): Auth0TokenRenewer

    @Binds
    @Singleton
    abstract fun bindHomePreviewRepository(repository: DefaultNoteTitleRepository): HomePreviewRepository

    @Binds
    @Singleton
    abstract fun bindNoteTitleRepository(repository: DefaultNoteTitleRepository): NoteTitleRepository

    @Binds
    @Singleton
    abstract fun bindCollectionsRepository(repository: DefaultCollectionsRepository): CollectionsRepository

    @Binds
    @Singleton
    abstract fun bindEditorNoteRepository(repository: DefaultEditorNoteRepository): EditorNoteRepository

    @Binds
    abstract fun bindNoteContentCodec(codec: NoteContentJsonCodec): NoteContentCodec

    @Binds
    abstract fun bindCodeHighlighter(highlighter: SandboxCodeHighlighter): CodeHighlighter

    @Binds
    @Singleton
    abstract fun bindNoteSyncRepository(repository: DefaultNoteSyncRepository): NoteSyncRepository

    @Binds
    @Singleton
    abstract fun bindThemeRepository(repository: SharedPreferencesThemeRepository): ThemeRepository

    @Binds
    abstract fun bindDraftStore(store: AndroidDraftStore): DraftStore

    @Binds
    @Singleton
    abstract fun bindItemActionsRepository(repository: DefaultItemActionsRepository): ItemActionsRepository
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

@Module
@InstallIn(SingletonComponent::class)
object NotesConfigModule {
    @Provides
    @Singleton
    fun provideNotesApiConfig(): NotesApiConfig = NotesApiConfig(host = BuildConfig.NOTES_API_HOST)

    // Built on first use, so a missing NOTES_API_HOST fails the Notes request instead of app startup.
    @Provides
    @Singleton
    fun provideNotesService(config: NotesApiConfig): NotesService = createNotesService(config)
}
