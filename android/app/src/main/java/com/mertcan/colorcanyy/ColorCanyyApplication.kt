package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.fakeengine.Editor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds what the whole app shares: there is one editor for as long as the process lives. */
class ColorCanyyApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val editor = EditorHost {
        val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        Editor.open(filesDir.path, memory.totalMem.toULong())
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) scope.launch { editor.trimMemory() }
    }
}
