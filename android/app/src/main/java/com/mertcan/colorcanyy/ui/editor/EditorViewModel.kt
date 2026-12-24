package com.mertcan.colorcanyy.ui.editor

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.toBitmap
import com.mertcan.colorcanyy.fakeengine.EditorException
import com.mertcan.colorcanyy.fakeengine.PhotoInfo
import com.mertcan.colorcanyy.fakeengine.PreviewRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditorState(
    val photo: PhotoInfo? = null,
    /** The thumbnail until the preview is there. */
    val image: Bitmap? = null,
    /** The preview has been there: loading only makes a new one, for another size. */
    val opened: Boolean = false,
    val loading: Boolean = true,
    val error: EditorException? = null,
    /** The library does not have this photo any more. */
    val gone: Boolean = false,
)

class EditorViewModel(private val photoId: ULong, private val editor: EditorHost, private val thumbnails: Thumbnails) : ViewModel() {
    private data class Request(val width: Int, val height: Int, val attempt: Int)

    private val _state = MutableStateFlow(EditorState())
    val state = _state.asStateFlow()

    /** Holds only the newest request, and one coroutine works on it: requests that come in during a render replace each other. */
    private val request = MutableStateFlow<Request?>(null)

    init {
        viewModelScope.launch { request.filterNotNull().collect { render(it) } }
    }

    /** Asks for a preview that fits [width] x [height] pixels. */
    fun fit(width: Int, height: Int) {
        if (width > 0 && height > 0) request.update { Request(width, height, it?.attempt ?: 0) }
    }

    fun retry() = request.update { it?.copy(attempt = it.attempt + 1) }

    private suspend fun render(request: Request) {
        _state.update { it.copy(loading = true, error = null) }
        try {
            val photo = state.value.photo ?: find() ?: return
            _state.update { it.copy(photo = photo, image = it.image ?: thumbnails.cached(photo)) }
            val image = editor.call {
                it.renderPreview(PreviewRequest(photoId, request.width.toUInt(), request.height.toUInt(), draft = false)).toBitmap()
            }
            _state.update { it.copy(image = image, opened = true, loading = false) }
        } catch (e: EditorException) {
            _state.update { it.copy(loading = false, error = e) }
        }
    }

    private suspend fun find(): PhotoInfo? = try {
        editor.call { it.photo(photoId) }
    } catch (_: EditorException.InvalidRequest) {
        _state.update { it.copy(loading = false, gone = true) }
        null
    }
}
