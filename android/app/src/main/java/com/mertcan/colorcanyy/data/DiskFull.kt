package com.mertcan.colorcanyy.data

import android.system.ErrnoException
import android.system.OsConstants
import java.io.IOException

/** Whether writing failed because the phone, or the app's share of it, is full. */
internal fun IOException.isDiskFull(): Boolean {
    val errno = generateSequence<Throwable>(this) { it.cause }.filterIsInstance<ErrnoException>().firstOrNull()?.errno
    // what goes wrong in another app, as in Android's gallery, arrives without a cause, but in the same words
    val words = message.orEmpty()
    return errno == OsConstants.ENOSPC || errno == OsConstants.EDQUOT || "ENOSPC" in words || "EDQUOT" in words
}
