package com.mertcan.colorcanyy.ui

import androidx.annotation.StringRes
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.engine.EditorException

/** The app's own words for an engine error; the engine's message is English and may hold a file path. */
@get:StringRes
val EditorException.text: Int
    get() = when (this) {
        is EditorException.Unsupported -> R.string.error_unsupported
        is EditorException.TooLarge -> R.string.error_too_large
        is EditorException.Corrupt -> R.string.error_corrupt
        is EditorException.OutOfMemory -> R.string.error_out_of_memory
        is EditorException.LibraryInUse -> R.string.error_library_in_use
        is EditorException.NotSaved -> R.string.error_not_saved
        else -> R.string.error_generic
    }
