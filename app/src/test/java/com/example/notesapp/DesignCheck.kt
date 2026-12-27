package com.example.notesapp

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertTrue

private const val DESIGN = "../../.scratch/2026-12-26-note-editor-code-blocks/design"
private const val TOLERANCE = 4f
private const val MOST_LIGHT_IN_DARK = 0.08

// Near white, as light surfaces are: the dark theme's own accent is lighter than mid grey and is not counted.
private const val LIGHT = 0.75

/** One text of a design frame, in dp, from design/mockup_<state>.layout.json. */
private data class DesignText(val text: String, val x: Float, val y: Float, val width: Float, val height: Float)

/** The texts the design frame draws as app UI: the status bar, the keyboard and text below the frame are not. */
private fun designTexts(state: String): List<DesignText> {
    val nodes = JSONObject(File("$DESIGN/mockup_$state.layout.json").readText()).getJSONArray("nodes")
    return (0 until nodes.length()).map { nodes.getJSONObject(it) }
        .filter { it.has("text") }
        .filterNot { node ->
            val path = node.getString("path").lowercase()
            "status bar" in path || "keyboard" in path
        }
        .map {
            DesignText(
                it.getJSONObject("text").getString("characters"),
                it.getDouble("x").toFloat(),
                it.getDouble("y").toFloat(),
                it.getDouble("width").toFloat(),
                it.getDouble("height").toFloat()
            )
        }
        .filter { it.text.isNotBlank() && it.y + it.height / 2 < 844f }
}

private fun SemanticsNode.strings(): List<String> =
    config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text)

/** The design status bar is 62 dp high where an editor capture's review chrome is 57 dp. */
private const val EDITOR_STATUS_BAR = 62
private const val SIZE_SHARE = 0.05f
private const val SCREEN_WIDTH = 390
private const val SCREEN_HEIGHT = 844

private data class Box(val x: Float, val y: Float, val width: Float, val height: Float)

private fun designBox(state: String, control: Control): Box {
    val nodes = JSONObject(File("$DESIGN/mockup_$state.layout.json").readText()).getJSONArray("nodes")
    val node = (0 until nodes.length()).map { nodes.getJSONObject(it) }
        .filter { it.getString("path").endsWith("/" + control.node) }
        .getOrNull(control.nodeIndex)
    checkNotNull(node) { "$state: the design has no node ${control.node}" }
    fun value(key: String) = node.getDouble(key).toFloat()
    return Box(value("x"), value("y"), value("width"), value("height"))
}

/** An alert dialog has its own centred window, so its bounds are moved to where that window is on the screen. */
private fun SemanticsNode.onScreen(): Rect {
    var root = this
    while (root.parent != null) root = checkNotNull(root.parent)
    val window = root.size
    if (window.height >= SCREEN_HEIGHT / 2) return boundsInRoot
    // A window that already spans the screen's width places its content horizontally by itself.
    val left = if (window.width < SCREEN_WIDTH) (SCREEN_WIDTH - window.width) / 2f else 0f
    return boundsInRoot.translate(left, (SCREEN_HEIGHT - window.height) / 2f)
}

private fun ComposeContentTestRule.differences(state: String, control: Control): List<String> {
    val name = "${control.tag}[${control.index}]"
    val matches = onAllNodesWithTag(control.tag, useUnmergedTree = true)
    if (matches.fetchSemanticsNodes().size <= control.index) return listOf("$name is not in the app")
    val app = matches[control.index].assertIsDisplayed().fetchSemanticsNode().onScreen()
    // Read only when a measure has no accepted value, so a control the frame does not name can still be checked.
    val design by lazy { designBox(state, control) }
    fun check(what: String, drawn: () -> Float, actual: Float, tolerance: (Float) -> Float = { TOLERANCE }): String? {
        val accepted = ACCEPTED_DIFFERENCES[state]?.get("$name $what")
        val expected = accepted ?: drawn()
        val source = if (accepted == null) "design" else "accepted"
        if (abs(expected - actual) <= tolerance(expected)) return null
        return "$name $what: $source $expected, app $actual"
    }
    fun size(expected: Float) = maxOf(TOLERANCE, expected * SIZE_SHARE)
    return when (control.compare) {
        Compare.ROW -> listOfNotNull(check("centre y", { design.y + design.height / 2 }, app.center.y))
        Compare.CENTRE -> listOfNotNull(
            check("centre x", { design.x + design.width / 2 }, app.center.x),
            check("centre y", { design.y + design.height / 2 }, app.center.y)
        )
        Compare.BOX -> listOfNotNull(
            check("left", { design.x }, app.left),
            check("top", { design.y }, app.top),
            check("width", { design.width }, app.width, ::size),
            check("height", { design.height }, app.height, ::size)
        )
    }
}

/**
 * Structural check of one state against its approved design frame: every [required] tag is displayed, the screen's
 * identified controls (SCREEN_CONTROLS) are where the frame draws them, and a `-dark` state is drawn dark. A screen
 * without identified controls is checked by the places of its texts. It reports every difference at once.
 */
internal fun ComposeContentTestRule.assertMatchesDesign(state: String, vararg required: String) {
    val screen = state.removeSuffix("-dark")
    showReview(screen, EDITOR_STATUS_BAR)
    required.forEach { onAllNodesWithTag(it, useUnmergedTree = true)[0].assertIsDisplayed() }
    val controls = SCREEN_CONTROLS.getValue(screen)
    val differences = if (controls.isEmpty()) {
        val nodes = onAllNodes(SemanticsMatcher("any node") { true }, useUnmergedTree = true).fetchSemanticsNodes()
        designTexts(state).mapNotNull { difference(it, nodes) }
    } else {
        controls.flatMap { differences(state, it) }
    }
    assertTrue("$state differs from its design:\n" + differences.joinToString("\n"), differences.isEmpty())
    if (state.endsWith("-dark")) assertDark(state)
}

private fun difference(design: DesignText, nodes: List<SemanticsNode>): String? {
    val full = design.text.trim()
    // The frame may cut a long text with an ellipsis that the app's semantics do not carry.
    val wanted = if (nodes.any { node -> node.strings().any { it.trim() == full } }) full else full.removeSuffix("…")
    val exact = nodes.filter { node -> node.strings().any { it.trim() == wanted } }
    val centreX = design.x + design.width / 2
    val centreY = design.y + design.height / 2
    val placed = exact.any { node ->
        val bounds = node.onScreen()
        abs(bounds.center.y - centreY) <= TOLERANCE &&
            (abs(bounds.left - design.x) <= TOLERANCE || abs(bounds.center.x - centreX) <= TOLERANCE)
    }
    if (placed) return null
    val containing = nodes.filter { node -> node.strings().any { wanted in it } }
    // A paragraph of a longer text field has no node of its own: it has to lie inside the field.
    val inside = containing.any { node ->
        val bounds = node.onScreen()
        node !in exact && centreY in bounds.top..bounds.bottom && design.x >= bounds.left - TOLERANCE
    }
    if (inside) return null
    val found = exact.ifEmpty { containing }.firstOrNull()?.onScreen()
    val where = found?.let { "app left ${it.left} centre ${it.center.x}, ${it.center.y}" } ?: "not in the app"
    return "'${design.text}' design left ${design.x} centre $centreX, $centreY; $where"
}

/** Measured on the drawn screen, dialogs and sheets included, below the status bar band. */
@OptIn(ExperimentalRoborazziApi::class)
private fun assertDark(state: String) {
    // The keyboard is the platform's own and is left out: the measured part ends where the frame draws it.
    val nodes = JSONObject(File("$DESIGN/mockup_$state.layout.json").readText()).getJSONArray("nodes")
    val keyboardTop = (0 until nodes.length()).map { nodes.getJSONObject(it) }
        .firstOrNull { it.getString("name") == "system-ime" }?.getInt("y")
    val file = File.createTempFile(state, ".png")
    captureScreenRoboImage(file.path, RoborazziOptions(taskType = RoborazziTaskType.Record))
    val screen = checkNotNull(BitmapFactory.decodeFile(file.path)) { "$state: the screen was not drawn" }
    var light = 0
    var counted = 0
    for (y in EDITOR_STATUS_BAR until (keyboardTop ?: screen.height) step 2) {
        for (x in 0 until screen.width step 2) {
            val pixel = screen.getPixel(x, y)
            counted++
            val brightness = (0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)) / 255
            if (brightness > LIGHT) light++
        }
    }
    file.delete()
    val share = light.toDouble() / counted
    assertTrue("$state: ${(share * 100).toInt()}% of the screen is light", share <= MOST_LIGHT_IN_DARK)
}
