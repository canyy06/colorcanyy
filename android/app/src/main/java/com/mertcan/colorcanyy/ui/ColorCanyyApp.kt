package com.mertcan.colorcanyy.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mertcan.colorcanyy.R

private enum class Destination(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    Library("library", R.string.nav_library, R.drawable.ic_library),
    Edit("edit", R.string.nav_edit, R.drawable.ic_edit),
    Settings("settings", R.string.nav_settings, R.drawable.ic_settings),
}

@Composable
fun ColorCanyyApp() {
    val navController = rememberNavController()
    val current by navController.currentBackStackEntryAsState()

    Scaffold(
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = current?.destination?.route == destination.route,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(Destination.Library.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                        label = { Text(stringResource(destination.label)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(navController, startDestination = Destination.Library.route, modifier = Modifier.padding(padding)) {
            composable(Destination.Library.route) { LibraryScreen() }
            composable(Destination.Edit.route) { EditScreen() }
            composable(Destination.Settings.route) { SettingsScreen() }
        }
    }
}
