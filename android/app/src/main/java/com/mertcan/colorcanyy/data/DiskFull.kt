package com.mertcan.colorcanyy.data

import android.system.ErrnoException
import android.system.OsConstants
import java.io.IOException

/** Whether writing failed because the phone, or the app's share of it, is full. */
internal fun IOException.isDiskFull(): Boolean {
    val errno = generateSequence<Throwable>(this) { it.cause }.filterIsInstance<ErrnoException>().firstOrNull()?.errno
    return errno == OsConstants.ENOSPC || errno == OsConstants.EDQUOT
}
