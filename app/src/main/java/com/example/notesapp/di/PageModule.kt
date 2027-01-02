package com.example.notesapp.di

import com.example.notesapp.data.notes.page.OkHttpPageDetailsLookup
import com.example.notesapp.data.notes.page.PageNetwork
import com.example.notesapp.data.notes.page.SystemPageNetwork
import com.example.notesapp.domain.notes.editor.bookmark.PageDetailsLookup
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class PageLookupModule {
    @Binds
    abstract fun bindPageDetailsLookup(lookup: OkHttpPageDetailsLookup): PageDetailsLookup
}

// On its own so that instrumented tests can replace it and never reach a live site. No other build replaces it.
@Module
@InstallIn(SingletonComponent::class)
abstract class PageNetworkModule {
    @Binds
    abstract fun bindPageNetwork(network: SystemPageNetwork): PageNetwork
}
