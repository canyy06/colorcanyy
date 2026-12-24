package com.mertcan.colorcanyy.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.ExportResult
import com.mertcan.colorcanyy.data.ExportState
import com.mertcan.colorcanyy.data.ExportTarget
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.fakeengine.EditorException
import com.mertcan.colorcanyy.fakeengine.ExportSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How large the memory lets the photo be exported. */
sealed interface SizeLimit {
    data object Loading : SizeLimit
    data object Unknown : SizeLimit

    /** Null when full size fits. */
    data class Known(val longEdge: Int?) : SizeLimit
}

class ExportViewModel(val photoId: ULong, private val editor: EditorHost, private val exporter: Exporter) : ViewModel() {
    private val _limit = MutableStateFlow<SizeLimit>(SizeLimit.Loading)
    val limit = _limit.asStateFlow()

    val exports: StateFlow<ExportState> = exporter.state

    /** Asked again each time the sheet opens, because a crop changes the answer. */
    fun loadLimit() {
        _limit.value = SizeLimit.Loading
        viewModelScope.launch {
            _limit.value = try {
                SizeLimit.Known(editor.call { it.maxExportLongEdge(photoId) }?.toInt())
            } catch (_: EditorException) {
                SizeLimit.Unknown
            }
        }
    }

    fun start(settings: ExportSettings, target: ExportTarget) {
        exporter.start(photoId, settings, target)
    }

    fun cancel() = exporter.cancel(photoId)

    fun resultShown(result: ExportResult) = exporter.resultShown(result)

    /** The photo was left for good, not just turned: nobody waits for its export any more. */
    override fun onCleared() = cancel()
}
