package com.example.notesapp.ui.editor.viewmodel

import com.example.notesapp.domain.notes.editor.richtext.FormulaService
import com.example.notesapp.domain.notes.editor.richtext.StyledEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Formula sheet validation and confirmation, kept separate from the editor's broader state model. */
internal class EditorFormulaActions(
    private val current: () -> EditorUiState,
    private val update: (EditorUiState) -> Unit,
    private val accepting: () -> Boolean,
    private val service: FormulaService,
    private val scope: CoroutineScope,
    private val commit: (EditorUiState, StyledEdit) -> Unit
) {
    private var validationGeneration = 0L

    fun open(editingOffset: Int? = null) {
        val state = current()
        if (!accepting() || state.formulaSheet != null) return
        if (editingOffset == null) {
            update(state.copy(formulaSheet = FormulaSheetState("", state.selection)))
            return
        }
        val formula = state.body.formulas.firstOrNull { it.offset == editingOffset } ?: return
        val generation = ++validationGeneration
        scope.launch {
            if (!service.supports(formula.source)) return@launch
            val latest = current()
            val stillCurrent = latest.body.formulas.any { it == formula }
            val editorReady = accepting() && latest.formulaSheet == null
            val formulaUnchanged = generation == validationGeneration && stillCurrent
            if (editorReady && formulaUnchanged) {
                update(
                    latest.copy(
                        formulaSheet = FormulaSheetState(
                            source = formula.source,
                            selection = latest.selection,
                            editingOffset = editingOffset,
                            validation = FormulaValidation.VALID
                        )
                    )
                )
            }
        }
    }

    fun sourceChanged(source: String) {
        val state = current()
        val sheet = state.formulaSheet ?: return
        val generation = ++validationGeneration
        val validation = if (source.isBlank()) FormulaValidation.EMPTY else FormulaValidation.CHECKING
        update(state.copy(formulaSheet = sheet.copy(source = source, validation = validation)))
        if (validation == FormulaValidation.EMPTY) return
        scope.launch {
            val valid = service.supports(source)
            val latest = current()
            val active = latest.formulaSheet
            if (generation == validationGeneration && active?.source == source) {
                val result = if (valid) FormulaValidation.VALID else FormulaValidation.INVALID
                update(latest.copy(formulaSheet = active.copy(validation = result)))
            }
        }
    }

    suspend fun render(source: String, fontSizePx: Float) = service.render(source, fontSizePx)

    fun cancel() {
        validationGeneration++
        update(current().copy(formulaSheet = null))
    }

    fun confirm() {
        val state = current()
        val sheet = state.formulaSheet
        if (sheet != null && accepting() && sheet.validation == FormulaValidation.VALID) {
            val original = sheet.editingOffset?.let { offset ->
                state.body.formulas.firstOrNull { it.offset == offset }
            }
            if (sheet.editingOffset == null || original != null) {
                val payload = runCatching { service.payload(sheet.source, original?.originalPayload) }.getOrNull()
                if (payload == null) {
                    update(state.copy(formulaSheet = sheet.copy(validation = FormulaValidation.INVALID)))
                } else {
                    val result = if (original == null) {
                        state.body.insertFormula(sheet.selection, sheet.source, payload)
                    } else {
                        StyledEdit(
                            state.body.updateFormula(original.offset, sheet.source, payload),
                            sheet.selection,
                            null
                        )
                    }
                    validationGeneration++
                    commit(state, result)
                }
            }
        }
    }
}
