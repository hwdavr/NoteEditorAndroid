package com.example.notesapp.roborazzi

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.notesapp.showMermaidReview
import com.example.notesapp.withRobolectricComposeHost
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val MERMAID_EVIDENCE = "../../.scratch/2027-01-01-mermaid-diagrams/evidence/android/ui"

/** Review captures of the diagram states (UI_contract.md of mermaid-diagrams). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
class EditorMermaidReviewCaptureTest {
    private val compose = createComposeRule()

    @get:Rule val composeWithTestHost = withRobolectricComposeHost(compose)

    // state:mermaid-panel
    @Test
    fun mermaidPanel() = capture("mermaid-panel")

    // state:mermaid-source-empty
    @Test
    fun mermaidSourceEmpty() = capture("mermaid-source-empty")

    // state:mermaid-source-keyboard
    @Test
    fun mermaidSourceKeyboard() = capture("mermaid-source-keyboard")

    // state:mermaid-body-keyboard
    @Test
    fun mermaidBodyKeyboard() = capture("mermaid-body-keyboard")

    // state:mermaid-title-keyboard
    @Test
    fun mermaidTitleKeyboard() = capture("mermaid-title-keyboard")

    // state:mermaid-source-ready
    @Test
    fun mermaidSourceReady() = capture("mermaid-source-ready")

    // state:mermaid-template-confirm
    @Test
    fun mermaidTemplateConfirm() = capture("mermaid-template-confirm")

    // state:mermaid-chart
    @Test
    fun mermaidChart() = capture("mermaid-chart")

    // state:mermaid-error
    @Test
    fun mermaidError() = capture("mermaid-error")

    // state:mermaid-unsupported
    @Test
    fun mermaidUnsupported() = capture("mermaid-unsupported")

    // state:mermaid-empty-chart
    @Test
    fun mermaidEmptyChart() = capture("mermaid-empty-chart")

    // state:mermaid-options
    @Test
    fun mermaidOptions() = capture("mermaid-options")

    // state:mermaid-options-empty
    @Test
    fun mermaidOptionsEmpty() = capture("mermaid-options-empty")

    // state:mermaid-readonly
    @Test
    fun mermaidReadOnly() = capture("mermaid-readonly")

    // state:mermaid-viewer
    @Test
    fun mermaidViewer() = capture("mermaid-viewer")

    // state:mermaid-share-error
    @Test
    fun mermaidShareError() = capture("mermaid-share-error", "mermaid-share-error-without-dialog")

    // state:mermaid-source-empty-keyboard
    @Test
    fun mermaidSourceEmptyKeyboard() = capture("mermaid-source-empty-keyboard")

    // state:mermaid-document-unsupported
    @Test
    fun mermaidDocumentUnsupported() = capture("mermaid-document-unsupported")

    // state:mermaid-conflict-draft
    @Test
    fun mermaidConflictDraft() = capture("mermaid-conflict-draft")

    // Roborazzi cannot draw a dialog over the viewer's own window, so that state's approved image is the device's
    // (DiagramShareErrorPlatformTest) and this run keeps its own under another name.
    private fun capture(name: String, file: String = name) {
        compose.showMermaidReview(name)
        val directory = File(MERMAID_EVIDENCE).canonicalFile.apply { mkdirs() }
        captureScreenRoboImage(File(directory, "$file.png").absolutePath)
    }
}
