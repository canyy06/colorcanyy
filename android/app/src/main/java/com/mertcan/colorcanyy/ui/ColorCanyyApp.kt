package com.mertcan.colorcanyy.ui

import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mertcan.colorcanyy.ColorCanyyApplication
import com.mertcan.colorcanyy.data.LicenseEntry
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.PresetsViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.library.AlbumScreen
import com.mertcan.colorcanyy.ui.library.LibraryScreen
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import com.mertcan.colorcanyy.ui.settings.LicenseTextScreen
import com.mertcan.colorcanyy.ui.settings.LicensesScreen
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.settings.SettingsScreen
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme
import com.mertcan.colorcanyy.ui.theme.colorScheme
import com.mertcan.colorcanyy.ui.theme.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val LIBRARY = "library"
private const val SETTINGS = "settings"
private const val LICENSES = "settings/licenses"
private const val ENTRY_ID = "entryId"
private const val LICENSE = "$LICENSES/{$ENTRY_ID}"
private const val PHOTO_ID = "photoId"
private const val EDITOR = "editor/{$PHOTO_ID}"
private const val ALBUM_ID = "albumId"
private const val ALBUM = "library/album/{$ALBUM_ID}"

@Composable
fun ColorCanyyApp() {
    val app = LocalContext.current.applicationContext as ColorCanyyApplication
    val navController = rememberNavController()
    // named, so that a second tap while the screen is leaving does not close the library too
    val backToLibrary: () -> Unit = { navController.popBackStack(LIBRARY, inclusive = false) }

    val libraryOf = { album: ULong? -> LibraryViewModel(app.editor, app.importer, app.edits, { app.exporter.photosRemoved(it) }, app.copied, album) }
    val openPhoto: (ULong) -> Unit = { id -> navController.navigate("editor/$id") { launchSingleTop = true } }

    // the same tool is open again for the next photo
    var sections by rememberSaveable { mutableStateOf(emptyList<Section>()) }

    val screen by navController.currentBackStackEntryAsState()
    SystemBars(dark = isDark() || screen?.destination?.route == EDITOR)

    NavHost(navController, startDestination = LIBRARY) {
        composable(LIBRARY) {
            LibraryScreen(
                viewModel = viewModel { libraryOf(null) },
                thumbnails = app.thumbnails,
                onOpenPhoto = openPhoto,
                onOpenSettings = { navController.navigate(SETTINGS) { launchSingleTop = true } },
                onOpenAlbum = { id -> navController.navigate("library/album/$id") { launchSingleTop = true } },
            )
        }
        composable(ALBUM, listOf(navArgument(ALBUM_ID) { type = NavType.LongType })) { entry ->
            val id = checkNotNull(entry.arguments).getLong(ALBUM_ID).toULong()
            AlbumScreen(
                viewModel = viewModel { libraryOf(id) },
                // the one below this screen, which stays when this is left
                library = viewModel(remember(entry) { navController.getBackStackEntry(LIBRARY) }) { libraryOf(null) },
                thumbnails = app.thumbnails,
                onOpenPhoto = openPhoto,
                onBack = backToLibrary,
            )
        }
        composable(EDITOR, listOf(navArgument(PHOTO_ID) { type = NavType.LongType })) { entry ->
            val id = checkNotNull(entry.arguments).getLong(PHOTO_ID).toULong()
            // the photo is judged on a dark surrounding, whatever the rest of the app looks like
            ColorCanyyTheme(dark = true) {
                EditorScreen(
                    viewModel = viewModel { EditorViewModel(id, app.editor, app.thumbnails, app.edits, app.copied) },
                    exportViewModel = viewModel { ExportViewModel(id, app.exporter) },
                    presetsViewModel = viewModel { PresetsViewModel(id, app.editor, app.edits, app.presetPictures, app.presetImporter) },
                    sections = sections,
                    onSections = { sections = it },
                    // to the library or to the album it was opened from
                    onBack = { navController.popBackStack(EDITOR, inclusive = true) },
                )
            }
        }
        composable(SETTINGS) {
            SettingsScreen(app.settings, onLicenses = { navController.navigate(LICENSES) { launchSingleTop = true } }, onBack = backToLibrary)
        }
        composable(LICENSES) {
            LicensesScreen(
                licenses(app),
                onOpen = { navController.navigate("$LICENSES/${Uri.encode(it.id)}") { launchSingleTop = true } },
                onBack = { navController.popBackStack(SETTINGS, inclusive = false) },
            )
        }
        composable(LICENSE) { entry ->
            val id = checkNotNull(entry.arguments).getString(ENTRY_ID)
            LicenseTextScreen(licenses(app)?.firstOrNull { it.id == id }, onBack = { navController.popBackStack(LICENSES, inclusive = false) })
        }
    }
}

/** Null while they are read. */
@Composable
private fun licenses(app: ColorCanyyApplication): List<LicenseEntry>? =
    produceState<List<LicenseEntry>?>(null) { value = withContext(Dispatchers.IO) { app.licenses } }.value

/** What Android draws around the app: its icons must stand out, and its background shows while screens change. */
@Composable
private fun SystemBars(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    // not the theme around this: the editor has its own
    val background = colorScheme(dark, LocalSettings.current.accent).background.toArgb()
    SideEffect {
        window.setBackgroundDrawable(background.toDrawable())
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
