package com.mertcan.colorcanyy.data

import kotlinx.coroutines.CompletableDeferred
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

    /** Returns once every edit made before this call is done, so that what is read next has them. */
    suspend fun awaitEarlier() {
        val reached = CompletableDeferred<Unit>()
        add { reached.complete(Unit) }
        reached.await()
    }
}
