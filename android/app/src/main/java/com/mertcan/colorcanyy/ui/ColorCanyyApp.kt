package com.mertcan.colorcanyy.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mertcan.colorcanyy.ColorCanyyApplication
import com.mertcan.colorcanyy.ui.editor.EditorScreen
import com.mertcan.colorcanyy.ui.editor.EditorViewModel
import com.mertcan.colorcanyy.ui.editor.Section
import com.mertcan.colorcanyy.ui.export.ExportViewModel
import com.mertcan.colorcanyy.ui.library.LibraryScreen
import com.mertcan.colorcanyy.ui.library.LibraryViewModel
import com.mertcan.colorcanyy.ui.settings.SettingsScreen

private const val LIBRARY = "library"
private const val SETTINGS = "settings"
private const val PHOTO_ID = "photoId"

@Composable
fun ColorCanyyApp() {
    val app = LocalContext.current.applicationContext as ColorCanyyApplication
    val navController = rememberNavController()
    // named, so that a second tap while the screen is leaving does not close the library too
    val backToLibrary: () -> Unit = { navController.popBackStack(LIBRARY, inclusive = false) }

    // the same tool is open again for the next photo
    var sections by rememberSaveable { mutableStateOf(emptyList<Section>()) }

    NavHost(navController, startDestination = LIBRARY) {
        composable(LIBRARY) {
            LibraryScreen(
                viewModel = viewModel { LibraryViewModel(app.editor, app.importer, app.edits) },
                thumbnails = app.thumbnails,
                onOpenPhoto = { id -> navController.navigate("editor/$id") { launchSingleTop = true } },
                onOpenSettings = { navController.navigate(SETTINGS) { launchSingleTop = true } },
            )
        }
        composable("editor/{$PHOTO_ID}", listOf(navArgument(PHOTO_ID) { type = NavType.LongType })) { entry ->
            val id = checkNotNull(entry.arguments).getLong(PHOTO_ID).toULong()
            EditorScreen(
                viewModel = viewModel { EditorViewModel(id, app.editor, app.thumbnails, app.edits, app.copied) },
                exportViewModel = viewModel { ExportViewModel(id, app.editor, app.exporter) },
                sections = sections,
                onSections = { sections = it },
                onBack = backToLibrary,
            )
        }
        composable(SETTINGS) { SettingsScreen(onBack = backToLibrary) }
    }
}
