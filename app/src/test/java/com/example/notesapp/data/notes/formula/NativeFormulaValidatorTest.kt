package com.example.notesapp.data.notes.formula

import com.agog.mathdisplay.parse.MTMathAtom
import com.agog.mathdisplay.parse.MTMathAtomType
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeFormulaValidatorTest {
    // note-editor#AC-114 note-editor#AC-117
    @Test
    fun requiredExamplesAndSharedSymbolsAreValidated() = runBlocking {
        assertTrue(NativeFormulaValidator.supports("x^2"))
        assertTrue(NativeFormulaValidator.supports("\\frac{a}{b}"))
        assertTrue(NativeFormulaValidator.supports("a \\diamond b"))
        assertTrue(NativeFormulaValidator.supports("\\therefore x"))
        assertEquals("⋄", MTMathAtom.atomForLatexSymbolName("diamond")?.nucleus)
        assertEquals(MTMathAtomType.KMTMathAtomBinaryOperator, MTMathAtom.atomForLatexSymbolName("diamond")?.type)
        assertEquals("∴", MTMathAtom.atomForLatexSymbolName("therefore")?.nucleus)
    }

    // note-editor#AC-122
    @Test
    fun matricesHoldingSumsIntegralsAndFractionsAreAccepted() = runBlocking {
        val cells = "\\sum_{i=1}^{n}x_i\\\\\\int_{0}^{1}f(x)\\,dx\\\\\\frac{a}{b}"
        assertTrue(NativeFormulaValidator.supports("\\begin{pmatrix}$cells\\end{pmatrix}"))
        assertTrue(NativeFormulaValidator.supports("\\begin{bmatrix}1&0\\\\0&1\\end{bmatrix}"))
    }

    // note-editor#AC-117 note-editor#AC-119
    @Test
    fun sharedNativeParserCorpusHasTheSameOutcomes() = runBlocking {
        val file = File("../../sharedContracts/test-scenarios/note-editor-formula-validation.json")
        val cases = JSONObject(file.readText()).getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (index in 0 until cases.length()) {
            val row = cases.getJSONObject(index)
            assertEquals(row.getBoolean("supported"), NativeFormulaValidator.supports(row.getString("source")))
        }
    }

    // note-editor#AC-116
    @Test
    fun editingFormulaSourcePreservesUnknownValuesExactly() {
        val original = """{"type":"formula","source":"x","unknown":{"n":12345678901234567890,"v":null}}"""
        val updated = NativeFormulaValidator.payload("y^2", original)
        assertTrue(updated.contains("\"source\":\"y^2\""))
        assertTrue(updated.contains("\"unknown\":{\"n\":12345678901234567890,\"v\":null}"))
        assertEquals("y^2", JSONObject(updated).getString("source"))
        assertEquals("formula", JSONObject(NativeFormulaValidator.payload("x", null)).getString("type"))
    }

    // note-editor#AC-114 note-editor#AC-117 note-editor#AC-119
    @Test
    fun malformedExcludedAndOversizedInputFailsSafely() = runBlocking {
        assertFalse(NativeFormulaValidator.supports(""))
        assertFalse(NativeFormulaValidator.supports("\\frac{"))
        assertFalse(NativeFormulaValidator.supports("a \\ll b"))
        assertFalse(NativeFormulaValidator.supports("a \\gg b"))
        assertFalse(NativeFormulaValidator.supports("x".repeat(4097)))
        assertFalse(NativeFormulaValidator.supports("\\sqrt{".repeat(65) + "x" + "}".repeat(65)))
    }
}
