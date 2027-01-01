package com.example.notesapp.ui.editor.screen

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.notesapp.R
import com.example.notesapp.domain.notes.editor.diagram.Diagram
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.richtext.codeText
import com.example.notesapp.ui.editor.viewmodel.EditorUiState
import com.example.notesapp.ui.editor.viewmodel.renderOf
import com.example.notesapp.ui.theme.AppColors
import kotlin.math.roundToInt

private const val TAG = "NotesApp/DiagramViewer"
private const val SMALLEST = 0.25f
private const val LARGEST = 4f
private const val STEP = 1.25f
private const val PERCENT = 100
private val CANVAS = RoundedCornerShape(18.dp)
private val PILL = RoundedCornerShape(28.dp)
private val BUTTON = RoundedCornerShape(12.dp)
private val INSET = 16.dp
private val UNDER_CONTROLS = 88.dp

/**
 * One diagram on the whole screen, with zoom, Fit, Copy source and Share SVG (mermaid-diagrams#AC-004, AC-005). It
 * changes nothing in the note, so it is offered for a read-only one too, and leaving it returns to the note as it was.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DiagramViewer(state: EditorUiState, callbacks: CodeCallbacks) {
    val id = state.diagrams.viewer ?: return
    val block = state.shownBody.codes.firstOrNull { it.id == id && it.diagram }
    val render = state.renderOf(id)
    // A block that is gone, or that no longer draws, has nothing to show here.
    val gone = block == null || render != null && render !is DiagramRender.Ready
    LaunchedEffect(gone) { if (gone) callbacks.diagram.closeViewer() }
    if (block == null || gone) return
    val source = state.shownBody.codeText(block)
    val clipboard = LocalClipboardManager.current
    Dialog(
        onDismissRequest = callbacks.diagram.closeViewer,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        // The viewer is a whole screen, so nothing behind it is dimmed into the system bars.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        Column(
            Modifier.fillMaxSize().background(AppColors.Background).safeDrawingPadding()
                .semantics { testTagsAsResourceId = true }
                .testTag("mermaid_viewer")
        ) {
            ViewerHeader(callbacks.diagram.closeViewer, state.copiedBlock == id)
            ViewerCanvas(id, (render as? DiagramRender.Ready)?.diagram, Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(INSET), Arrangement.spacedBy(INSET)) {
                Action(R.drawable.ic_copy, R.string.editor_mermaid_copy_source, "mermaid_copy_source", false) {
                    clipboard.setText(AnnotatedString(source))
                    callbacks.copied(id)
                }
                Action(R.drawable.ic_share, R.string.editor_mermaid_share_svg, "mermaid_share_svg", true) {
                    callbacks.diagram.share(id)
                }
            }
        }
        ShareHandOff(state, callbacks.diagram)
    }
}

// Hands the written file to the system chooser once; leaving the chooser changes nothing here.
@Composable
private fun ShareHandOff(state: EditorUiState, callbacks: DiagramCallbacks) {
    val context = LocalContext.current
    val file = state.diagrams.share
    LaunchedEffect(file) {
        if (file != null) callbacks.shared(context.share(Uri.parse(file)))
    }
    if (state.diagrams.shareFailed) ShareFailedDialog(callbacks.dismissShareError)
}

// The read grant travels with the one address, to the app the user picks and no other.
private fun Context.share(file: Uri): Boolean {
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/svg+xml")
        .putExtra(Intent.EXTRA_STREAM, file)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("", file)
    return try {
        startActivity(Intent.createChooser(send, null))
        true
    } catch (error: ActivityNotFoundException) {
        Log.w(TAG, "No app can take a diagram: ${error.javaClass.simpleName}")
        false
    }
}

@Composable
private fun ViewerHeader(close: () -> Unit, copied: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val back = stringResource(R.string.editor_back_description)
        IconButton(onClick = close, modifier = Modifier.size(48.dp).testTag("mermaid_viewer_back")) {
            Icon(painterResource(R.drawable.ic_chevron_left), back, Modifier.size(22.dp), tint = AppColors.Text)
        }
        Heading(R.string.editor_mermaid_viewer_title, 12.dp, 24.sp, FontWeight.Bold)
        if (copied) CopiedNote()
    }
}

// Zoom is a share of the diagram's own size; the middle of the diagram starts in the middle of the canvas.
@Composable
private fun ViewerCanvas(id: String, diagram: Diagram?, modifier: Modifier) {
    var zoom by rememberSaveable(id) { mutableFloatStateOf(1f) }
    var panX by rememberSaveable(id) { mutableFloatStateOf(0f) }
    var panY by rememberSaveable(id) { mutableFloatStateOf(0f) }
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = INSET)
            .clip(CANVAS).background(AppColors.Surface).border(1.dp, AppColors.Border, CANVAS)
    ) {
        if (diagram == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = AppColors.Primary)
            return@BoxWithConstraints
        }
        val unit = LocalDensity.current.density
        val wide = (maxWidth - INSET * 2).value / diagram.width
        val tall = (maxHeight - UNDER_CONTROLS - INSET).value / diagram.height
        val fit = minOf(wide, tall).coerceIn(SMALLEST, LARGEST)
        val description = stringResource(R.string.editor_mermaid_chart_description, diagram.labels)
        Canvas(
            Modifier.fillMaxSize().clipToBounds()
                .pointerInput(id) {
                    detectTransformGestures { _, pan, change, _ ->
                        zoom = (zoom * change).coerceIn(SMALLEST, LARGEST)
                        panX += pan.x
                        panY += pan.y
                    }
                }
                .semantics { contentDescription = description }
                .testTag("mermaid_viewer_canvas")
        ) {
            val drawn = unit * zoom
            val free = size.height - UNDER_CONTROLS.toPx()
            val left = (size.width - diagram.width * drawn) / 2 + panX
            val top = (free - diagram.height * drawn) / 2 + panY
            translate(left, top) { scale(drawn, drawn, pivot = Offset.Zero) { drawDiagram(diagram) } }
        }
        ZoomControls(
            zoom,
            set = { zoom = it.coerceIn(SMALLEST, LARGEST) },
            fit = {
                zoom = fit
                panX = 0f
                panY = 0f
            },
            Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
        )
    }
}

@Composable
private fun ZoomControls(zoom: Float, set: (Float) -> Unit, fit: () -> Unit, modifier: Modifier) {
    Row(
        modifier.shadow(8.dp, PILL).background(AppColors.Surface, PILL).border(1.dp, AppColors.Border, PILL)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Zoom(R.drawable.ic_minus, R.string.editor_mermaid_zoom_out, "mermaid_zoom_out", zoom > SMALLEST) {
            set(zoom / STEP)
        }
        Text(
            stringResource(R.string.editor_mermaid_zoom_value, (zoom * PERCENT).roundToInt()),
            Modifier.widthIn(min = 56.dp).testTag("mermaid_zoom_value"),
            color = AppColors.Text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Zoom(R.drawable.ic_plus, R.string.editor_mermaid_zoom_in, "mermaid_zoom_in", zoom < LARGEST) {
            set(zoom * STEP)
        }
        Row(
            Modifier.padding(start = 8.dp).heightIn(min = 48.dp).testTag("mermaid_fit")
                .clickable(role = Role.Button, onClick = fit)
                .padding(vertical = 4.dp)
                .background(AppColors.Purple, PILL)
                .heightIn(min = 40.dp)
                .padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically
        ) {
            IconLabel(R.drawable.ic_fit, R.string.editor_mermaid_fit)
        }
    }
}

@Composable
private fun Zoom(icon: Int, name: Int, tag: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp).testTag(tag)) {
        val alpha = if (enabled) 1f else 0.38f
        Icon(painterResource(icon), stringResource(name), Modifier.size(20.dp), AppColors.Text.copy(alpha = alpha))
    }
}

@Composable
private fun RowScope.Action(icon: Int, name: Int, tag: String, filled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).heightIn(min = 48.dp).testTag(tag)
            .background(if (filled) AppColors.Purple else AppColors.Surface, BUTTON)
            .border(1.dp, if (filled) AppColors.Purple else AppColors.Border, BUTTON)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically
    ) {
        IconLabel(icon, name)
    }
}
