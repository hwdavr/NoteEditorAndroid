package com.example.notesapp.data.notes.formula

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.agog.mathdisplay.MTFontManager
import com.agog.mathdisplay.parse.MTLineStyle
import com.agog.mathdisplay.parse.MTMathAtom
import com.agog.mathdisplay.parse.MTMathAtomType
import com.agog.mathdisplay.parse.MTMathListBuilder
import com.agog.mathdisplay.parse.MTParseError
import com.agog.mathdisplay.render.MTTypesetter
import com.example.notesapp.domain.notes.editor.richtext.FormulaImage
import com.example.notesapp.domain.notes.editor.richtext.FormulaImageTile
import com.example.notesapp.domain.notes.editor.richtext.FormulaService
import com.example.notesapp.domain.notes.editor.richtext.containsExcludedFormulaCommand
import com.example.notesapp.domain.notes.editor.richtext.formulaContainsUnsupportedLiteral
import com.example.notesapp.domain.notes.editor.richtext.formulaExceedsNestingLimit
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import okio.Buffer

/** Checks untrusted formula source off the UI thread without logging it. */
object NativeFormulaValidator : FormulaService {
    private const val MAX_SOURCE_UNITS = 4096
    private const val MAX_IMAGE_DIMENSION = 4096
    private const val MIN_FONT_PX = 8f

    // Body text at the largest system text size on the densest screens is about 112 px.
    private const val MAX_FONT_PX = 192f
    private const val MAX_IMAGE_WIDTH = 65_536
    private const val MAX_IMAGE_PIXELS = 8_388_608L
    private const val IMAGE_TILE_WIDTH = 1024

    // The native font face and the parser's symbol table are shared and not thread safe: one call at a time.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val nativeDispatcher = Dispatchers.Default.limitedParallelism(1)

    @Volatile
    private var applicationContext: Context? = null

    fun initialize(context: Context) {
        applicationContext = context.applicationContext
        MTFontManager.setContext(context.applicationContext)
    }

    // The Android port has different meanings for diamond and lacks therefore; align with the iOS renderer.
    private val symbolsReady: Unit by lazy {
        MTMathAtom.addLatexSymbol("diamond", MTMathAtom(MTMathAtomType.KMTMathAtomBinaryOperator, "⋄"))
        MTMathAtom.addLatexSymbol("therefore", MTMathAtom(MTMathAtomType.KMTMathAtomRelation, "∴"))
    }

    /** Keeps every non-source value as original JSON when an existing formula is revised. */
    override fun payload(source: String, original: String?): String {
        val json = Moshi.Builder().build().adapter(Any::class.java)
        if (original == null) return json.toJson(linkedMapOf("type" to "formula", "source" to source))
        val parsed = json.fromJson(original) as? Map<*, *>
        require(parsed?.get("type") == "formula" && parsed["source"] is String)
        val reader = JsonReader.of(Buffer().writeUtf8(original))
        val fields = mutableListOf<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            val originalValue = reader.nextSource().readUtf8()
            val value = if (name == "source") json.toJson(source) else originalValue
            fields.add(json.toJson(name) + ":" + value)
        }
        reader.endObject()
        return fields.joinToString(",", "{", "}")
    }

    override suspend fun supports(source: String): Boolean = withContext(nativeDispatcher) {
        if (source.isBlank() || source.length > MAX_SOURCE_UNITS) return@withContext false
        if (containsExcludedFormulaCommand(source) || formulaExceedsNestingLimit(source)) return@withContext false
        if (formulaContainsUnsupportedLiteral(source)) return@withContext false
        symbolsReady
        try {
            MTMathListBuilder.buildFromString(source, MTParseError()) != null
        } catch (_: Exception) {
            false
        } catch (_: StackOverflowError) {
            false
        }
    }

    override suspend fun render(source: String, fontSizePx: Float): FormulaImage? = withContext(nativeDispatcher) {
        val context = applicationContext ?: return@withContext null
        if (fontSizePx !in MIN_FONT_PX..MAX_FONT_PX || !supports(source)) return@withContext null
        try {
            MTFontManager.setContext(context)
            val parsed = MTMathListBuilder.buildFromString(source, MTParseError()) ?: return@withContext null
            val font = MTFontManager.latinModernFontWithSize(fontSizePx) ?: return@withContext null
            val display = MTTypesetter.createLineForMathList(parsed, font, MTLineStyle.KMTLineStyleText)
            val padding = 2
            val width = kotlin.math.ceil(display.width.toDouble()).toInt() + padding * 2
            val height = kotlin.math.ceil((display.ascent + display.descent).toDouble()).toInt() + padding * 2
            if (width !in 1..MAX_IMAGE_WIDTH || height !in 1..MAX_IMAGE_DIMENSION ||
                width.toLong() * height > MAX_IMAGE_PIXELS
            ) {
                return@withContext null
            }
            val tiles = (0 until width step IMAGE_TILE_WIDTH).map { offset ->
                val tileWidth = minOf(IMAGE_TILE_WIDTH, width - offset)
                val bitmap = Bitmap.createBitmap(tileWidth, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.clipRect(0, 0, tileWidth, height)
                canvas.translate((padding - offset).toFloat(), padding + display.ascent)
                // The renderer draws with y pointing up.
                canvas.scale(1f, -1f)
                display.draw(canvas)
                val output = java.io.ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                FormulaImageTile(offset, output.toByteArray(), tileWidth)
            }
            FormulaImage(tiles, width, height, kotlin.math.ceil(display.ascent).toInt() + padding)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}
