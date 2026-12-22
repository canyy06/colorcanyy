package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.fakeengine.Editor
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds what the whole app shares: there is one editor for as long as the process lives. */
class ColorCanyyApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val importCache by lazy { File(cacheDir, "import") }

    val editor = EditorHost {
        importCache.deleteRecursively() // left by a process that was killed while importing
        val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        Editor.open(filesDir.path, memory.totalMem.toULong())
    }

    val importer by lazy { PhotoImporter(contentResolver, importCache, editor) }

    val thumbnails = Thumbnails(editor)

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        thumbnails.clear()
        scope.launch { editor.trimMemory() }
    }
}
