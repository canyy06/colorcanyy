package com.mertcan.colorcanyy.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PresetPictures
import com.mertcan.colorcanyy.engine.EditorException
import com.mertcan.colorcanyy.engine.PresetInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PresetsState(
    /** Null until the list has been read. */
    val all: List<PresetInfo>? = null,
    val notice: EditorException? = null,
)

/** The list of presets, and what each makes of the photo. Applying one is an edit: see [EditorViewModel]. */
class PresetsViewModel(val photoId: ULong, private val editor: EditorHost, val pictures: PresetPictures) : ViewModel() {
    private val _state = MutableStateFlow(PresetsState())
    val state = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        try {
            val all = editor.call { it.presets() }
            _state.update { it.copy(all = all) }
        } catch (e: EditorException) {
            _state.update { it.copy(notice = e) }
        }
    }

    fun noticeShown(notice: EditorException) = _state.update { if (it.notice === notice) it.copy(notice = null) else it }
}
