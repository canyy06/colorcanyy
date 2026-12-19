package com.mertcan.colorcanyy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.engine.engineVersion
import com.mertcan.colorcanyy.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen() = EmptyScreen(stringResource(R.string.library_empty))

@Composable
fun EditScreen() = EmptyScreen(stringResource(R.string.edit_empty))

@Composable
fun SettingsScreen() {
    // the first call loads the engine library, so it stays off the UI thread
    val version by produceState<String?>(null) { value = withContext(Dispatchers.IO) { engineVersion() } }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleLarge)
        version?.let { Text(stringResource(R.string.settings_engine_version, it)) }
        Text(
            stringResource(R.string.settings_based_on),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyScreen(message: String) {
    Box(Modifier.fillMaxSize().padding(Spacing.large), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
