package com.example.notesapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.data.notes.formula.NativeFormulaValidator
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The review captures draw the note at 14 px and the sheet's preview at 20 px (mdpi). */
private const val REVIEW_FONT_PX = 14f
private const val PREVIEW_FONT_PX = 20f

/**
 * The review captures run off device, where the native math renderer cannot load. This writes the production
 * renderer's output for the formulas they show; copy it to `src/test/resources/formula-renders/`.
 */
@RunWith(AndroidJUnit4::class)
class ReviewFormulaImagesExportTest {
    @Test
    fun exportTheFormulaImagesTheReviewCapturesShow() = runBlocking {
        val terms = ('a'..'n').joinToString(" + ") { "${it}_i" }
        val sources = mapOf("square" to "x^2", "wide" to "\\sum_{i=1}^{n}($terms + $terms + $terms)")
        val cells = "\\sum_{i=1}^{n}x_i\\\\\\int_{0}^{1}f(x)\\,dx\\\\\\frac{a}{b}"
        val renders = sources.map { (name, source) -> Triple(name, source, REVIEW_FONT_PX) } + listOf(
            Triple("square-preview", "x^2", PREVIEW_FONT_PX),
            Triple("matrix-preview", "\\begin{pmatrix}$cells\\end{pmatrix}", PREVIEW_FONT_PX)
        )
        NativeFormulaValidator.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val directory = File(
            checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")) {
                "Run through Gradle so the images are pulled from the device"
            },
            "formula-renders"
        ).apply { mkdirs() }
        val manifest = JSONArray()

        renders.forEach { (name, source, fontSizePx) ->
            val image = NativeFormulaValidator.render(source, fontSizePx) ?: error("$name failed to render")
            val tiles = JSONArray()
            image.tiles.forEachIndexed { index, tile ->
                val file = "$name-$index.png"
                File(directory, file).writeBytes(tile.png)
                tiles.put(JSONObject().put("file", file).put("offsetPx", tile.offsetPx).put("widthPx", tile.widthPx))
            }
            manifest.put(
                JSONObject().put("source", source).put("fontSizePx", fontSizePx.toDouble())
                    .put("widthPx", image.widthPx).put("heightPx", image.heightPx)
                    .put("baselinePx", image.baselinePx).put("tiles", tiles)
            )
        }

        File(directory, "manifest.json").writeText(manifest.toString(2) + "\n")
        assertTrue(File(directory, "manifest.json").length() > 0)
    }
}
