package com.mertcan.colorcanyy

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import androidx.core.content.FileProvider
import com.mertcan.colorcanyy.data.EditQueue
import com.mertcan.colorcanyy.data.EditorHost
import com.mertcan.colorcanyy.data.Exporter
import com.mertcan.colorcanyy.data.Gallery
import com.mertcan.colorcanyy.data.PhotoImporter
import com.mertcan.colorcanyy.data.PickedFiles
import com.mertcan.colorcanyy.data.PresetImporter
import com.mertcan.colorcanyy.data.PresetPictures
import com.mertcan.colorcanyy.data.StampStore
import com.mertcan.colorcanyy.data.Thumbnails
import com.mertcan.colorcanyy.data.readLicenses
import com.mertcan.colorcanyy.engine.Editor
import com.mertcan.colorcanyy.engine.engineVersion
import com.mertcan.colorcanyy.ui.settings.SettingsStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Holds what the whole app shares: there is one editor for as long as the process lives. */
class ColorCanyyApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val importCache by lazy { File(cacheDir, "import") }
    private val exportCache by lazy { File(cacheDir, "export") }
    private val shareCache by lazy { File(cacheDir, "share") } // res/xml/share_paths.xml names it too

    private val gallery by lazy { Gallery(contentResolver) }

    val editor = EditorHost {
        // Left by an earlier process. Not in onCreate: an app that reads a shared photo starts this process to get it.
        listOf(importCache, exportCache, shareCache).forEach { it.deleteRecursively() }
        gallery.removeUnfinished()
        val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        Editor.open(filesDir.path, memory.totalMem.toULong())
    }

    val edits = EditQueue(scope)

    /** The engine has settings to paste. */
    val copied = MutableStateFlow(false)

    private val picked by lazy { PickedFiles(contentResolver, importCache) }
    val importer by lazy { PhotoImporter(picked, editor) }
    val presetImporter by lazy { PresetImporter(picked, editor, scope) }

    val exporter by lazy {
        Exporter(scope, editor, edits, gallery, exportCache, shareCache) { FileProvider.getUriForFile(this, "$packageName.share", it) }
    }

    val thumbnails = Thumbnails(editor, edits)
    val presetPictures = PresetPictures(editor, edits)

    val settings by lazy { SettingsStore(getSharedPreferences("settings", MODE_PRIVATE)) }
    val stamps by lazy { StampStore(getSharedPreferences("stamps", MODE_PRIVATE)) }

    /** Reading them takes a moment, so not on the UI thread. */
    val licenses by lazy { readLicenses(resources, packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(), engineVersion()) }

    /** Photos have left the library, and so does what is kept of them outside of it. */
    fun photosRemoved(ids: Collection<ULong>) {
        exporter.photosRemoved(ids)
        stamps.remove(ids)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        thumbnails.clear()
        presetPictures.clear()
        scope.launch { editor.trimMemory() }
    }
}
