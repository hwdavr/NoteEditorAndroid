package com.example.notesapp.data.diagram

import com.example.notesapp.domain.notes.editor.diagram.Diagram
import com.example.notesapp.domain.notes.editor.diagram.DiagramAnchor
import com.example.notesapp.domain.notes.editor.diagram.DiagramRender
import com.example.notesapp.domain.notes.editor.diagram.DiagramRole
import com.example.notesapp.domain.notes.editor.diagram.DiagramShape
import com.example.notesapp.domain.notes.editor.diagram.DiagramStep
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The shared script's answer. Anything that cannot be drawn exactly as given is a failed render. */
internal fun parseDiagram(output: String): DiagramRender = try {
    val answer = JSONObject(output)
    when (answer.getString("status")) {
        "ready" -> DiagramRender.Ready(
            Diagram(
                width = answer.size("width"),
                height = answer.size("height"),
                shapes = answer.getJSONArray("shapes").objects().map { it.shape() },
                svg = answer.getString("svg")
            )
        )
        "empty" -> DiagramRender.Empty
        "invalid" -> DiagramRender.Invalid
        "unsupported" -> DiagramRender.Unsupported
        else -> DiagramRender.Failed
    }
} catch (_: JSONException) {
    DiagramRender.Failed
} catch (_: IllegalArgumentException) {
    DiagramRender.Failed
}

private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

private fun JSONObject.number(name: String): Float = getDouble(name).toFloat().also { require(it.isFinite()) }

private fun JSONObject.size(name: String): Float = number(name).also { require(it > 0f) }

private fun JSONArray.number(index: Int): Float = getDouble(index).toFloat().also { require(it.isFinite()) }

private fun JSONObject.role(name: String): DiagramRole? =
    if (isNull(name)) null else DiagramRole.valueOf(getString(name).uppercase())

private fun JSONObject.shape(): DiagramShape = when (getString("type")) {
    "path" -> {
        val commands = getJSONArray("commands")
        val dashes = optJSONArray("dashes")
        DiagramShape.Path(
            steps = List(commands.length()) { commands.getJSONArray(it).step() },
            fill = role("fill"),
            stroke = role("stroke"),
            strokeWidth = if (has("width")) number("width") else 0f,
            dashes = dashes?.let { list -> List(list.length()) { list.number(it) } }.orEmpty()
        )
    }
    "text" -> DiagramShape.Label(
        x = number("x"),
        y = number("y"),
        text = getString("text"),
        size = size("size"),
        bold = getBoolean("bold"),
        italic = getBoolean("italic"),
        anchor = DiagramAnchor.valueOf(getString("anchor").uppercase()),
        fill = requireNotNull(role("fill"))
    )
    else -> throw JSONException("Unknown shape")
}

private fun JSONArray.step(): DiagramStep = when (getString(0)) {
    "M" -> DiagramStep.Move(number(1), number(2))
    "L" -> DiagramStep.Line(number(1), number(2))
    "C" -> DiagramStep.Curve(number(1), number(2), number(3), number(4), number(5), number(6))
    "Z" -> DiagramStep.Close
    else -> throw JSONException("Unknown step")
}
