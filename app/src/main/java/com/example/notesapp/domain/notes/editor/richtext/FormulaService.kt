package com.example.notesapp.domain.notes.editor.richtext

/** Platform renderer validation and lossless creation or revision of a formula payload. */
interface FormulaService {
    suspend fun supports(source: String): Boolean

    suspend fun render(source: String, fontSizePx: Float): FormulaImage?

    fun payload(source: String, original: String?): String
}

/** A bounded transparent PNG and baseline measured by the platform's native math renderer. */
data class FormulaImage(
    val tiles: List<FormulaImageTile>,
    val widthPx: Int,
    val heightPx: Int,
    val baselinePx: Int
)

data class FormulaImageTile(val offsetPx: Int, val png: ByteArray, val widthPx: Int)
