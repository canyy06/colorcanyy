package com.mertcan.colorcanyy.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Runs the app's edits one after the other, in the order they were made. Leaving a photo does not stop its last edit, and the
 * next photo's edits come after it: the engine has one drag at a time, and choosing another photo ends it.
 */
class EditQueue(scope: CoroutineScope) {
    private val edits = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch { for (edit in edits) edit() }
    }

    fun add(edit: suspend () -> Unit) {
        edits.trySend(edit)
    }
}
