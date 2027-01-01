package com.example.notesapp.di

import com.example.notesapp.data.diagram.CacheDiagramFiles
import com.example.notesapp.data.diagram.SandboxDiagramRenderer
import com.example.notesapp.domain.notes.editor.diagram.DiagramFiles
import com.example.notesapp.domain.notes.editor.diagram.DiagramRenderer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

// Apart from the session bindings, which tests replace: diagrams run for real there.
@Module
@InstallIn(SingletonComponent::class)
abstract class DiagramModule {
    @Binds
    abstract fun bindDiagramRenderer(renderer: SandboxDiagramRenderer): DiagramRenderer

    @Binds
    abstract fun bindDiagramFiles(files: CacheDiagramFiles): DiagramFiles
}
