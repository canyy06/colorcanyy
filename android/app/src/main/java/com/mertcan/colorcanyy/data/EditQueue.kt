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
    suspend fun awaitEarlier() = run { }

    /** Runs [work] as if it were an edit: with every one made before this call, and while no other runs. */
    suspend fun <T> run(work: suspend () -> T): T {
        val result = CompletableDeferred<Result<T>>()
        add { result.complete(runCatching { work() }) }
        return result.await().getOrThrow()
    }

    /** Runs [work] with every edit made before this call. The later ones wait until it calls `goOn`, or has ended. */
    suspend fun <T> runBefore(work: suspend (goOn: () -> Unit) -> T): T {
        val reached = CompletableDeferred<Unit>()
        val passed = CompletableDeferred<Unit>()
        add {
            reached.complete(Unit)
            passed.await()
        }
        try {
            reached.await()
            return work { passed.complete(Unit) }
        } finally {
            passed.complete(Unit)
        }
    }
}
