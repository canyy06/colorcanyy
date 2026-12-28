package com.mertcan.colorcanyy.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.LIGHTCRAFT
import com.mertcan.colorcanyy.data.SOURCE_CODE
import com.mertcan.colorcanyy.engine.ExportFormat
import com.mertcan.colorcanyy.engine.engineVersion
import com.mertcan.colorcanyy.ui.ChoiceChip
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.Note
import com.mertcan.colorcanyy.ui.Quality
import com.mertcan.colorcanyy.ui.SwitchRow
import com.mertcan.colorcanyy.ui.export.SizeOption
import com.mertcan.colorcanyy.ui.export.label
import com.mertcan.colorcanyy.ui.theme.Accent
import com.mertcan.colorcanyy.ui.focusRing
import com.mertcan.colorcanyy.ui.theme.Spacing
import com.mertcan.colorcanyy.ui.theme.hasDynamicColor
import com.mertcan.colorcanyy.ui.theme.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(store: SettingsStore, onLicenses: () -> Unit, onBack: () -> Unit) {
    val settings by store.state.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_back, R.string.back, onClick = onBack) },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                // a switch must not be a whole tablet away from its name
                Modifier.widthIn(max = 640.dp).padding(Spacing.medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                Appearance(settings, store::update)
                Editing(settings, store::update)
                ExportDefaults(settings, store::update)
                Language()
                About(snackbars, onLicenses)
            }
        }
    }
}

@Composable
private fun Appearance(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    Section(R.string.settings_appearance)
    Choice(R.string.theme) {
        ThemeChoice.entries.forEach { theme ->
            ChoiceChip(stringResource(theme.label), settings.theme == theme, { update { it.copy(theme = theme) } })
        }
    }
    val dynamic = hasDynamicColor && settings.dynamicColor
    val dark = isDark()
    Choice(R.string.accent) {
        Accent.entries.forEach { accent ->
            val selected = settings.accent == accent && !dynamic
            ChoiceChip(stringResource(accent.label), selected, { update { it.copy(accent = accent) } }, enabled = !dynamic) {
                Box(Modifier.size(20.dp).background(accent.color(dark), CircleShape), contentAlignment = Alignment.Center) {
                    if (selected) CompositionLocalProvider(LocalContentColor provides accent.onColor(dark)) { SegmentedButtonDefaults.ActiveIcon() }
                }
            }
        }
    }
    if (dynamic) Note(stringResource(R.string.accent_from_wallpaper))
    if (hasDynamicColor) {
        SwitchRow(R.string.dynamic_color, settings.dynamicColor, note = R.string.dynamic_color_note) { on -> update { it.copy(dynamicColor = on) } }
    }
}

@Composable
private fun Editing(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    Section(R.string.settings_editing)
    Choice(R.string.panel_size) {
        PanelSize.entries.forEach { size ->
            ChoiceChip(stringResource(size.label), settings.panel == size, { update { it.copy(panel = size) } })
        }
    }
    SwitchRow(R.string.haptics, settings.haptics, note = R.string.haptics_note) { on -> update { it.copy(haptics = on) } }
}

@Composable
private fun ExportDefaults(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    val export = settings.export
    Section(R.string.settings_export)
    Note(stringResource(R.string.settings_export_note))
    Choice(R.string.export_format) {
        ExportFormat.entries.forEach { format ->
            ChoiceChip(stringResource(format.label), export.format == format, { update { it.copy(export = it.export.copy(format = format)) } })
        }
    }
    Choice(R.string.export_size) {
        // a size of one's own depends on the photo
        (SizeOption.entries - SizeOption.Custom).forEach { size ->
            val name = stringResource(size.label) + (size.edge?.let { " · " + stringResource(R.string.export_edge, it) } ?: "")
            ChoiceChip(name, (export.size ?: SizeOption.Full) == size, { update { it.copy(export = it.export.copy(size = size)) } })
        }
    }
    if (export.format == ExportFormat.JPEG) {
        Quality(export.quality) { quality -> update { it.copy(export = it.export.copy(quality = quality)) } }
    }
    SwitchRow(R.string.export_remove_location, export.removeLocation) { on -> update { it.copy(export = it.export.copy(removeLocation = on)) } }
    SwitchRow(R.string.export_remove_camera, export.removeCamera, note = R.string.export_remove_camera_note) { on ->
        update { it.copy(export = it.export.copy(removeCamera = on)) }
    }
}

@Composable
private fun Language() {
    var chosen by remember { mutableStateOf(AppLanguage.chosen()) }
    // the phone's own settings can have changed it, also to the language the app had anyway
    LifecycleResumeEffect(Unit) {
        chosen = AppLanguage.chosen()
        onPauseOrDispose {}
    }
    Section(R.string.settings_language)
    Choice(R.string.app_language) {
        AppLanguage.entries.forEach { language ->
            ChoiceChip(stringResource(language.label), chosen == language, {
                chosen = language
                language.choose()
            })
        }
    }
}

@Composable
private fun About(snackbars: SnackbarHostState, onLicenses: () -> Unit) {
    val context = LocalContext.current
    // the first call loads the engine library, so it stays off the UI thread
    val engine by produceState<String?>(null) { value = withContext(Dispatchers.IO) { engineVersion() } }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Section(R.string.settings_about)
    Text(stringResource(R.string.settings_privacy))
    Text(stringResource(R.string.settings_version, version))
    engine?.let { Text(stringResource(R.string.settings_engine_version, it)) }
    Note(stringResource(R.string.settings_based_on))
    Link(R.string.privacy_policy, stringResource(R.string.privacy_policy_address), snackbars)
    ActionRow(onClick = onLicenses) { Text(stringResource(R.string.settings_licenses), color = MaterialTheme.colorScheme.primary) }
    Link(R.string.source_code, SOURCE_CODE, snackbars)
    Link(R.string.source_code_lightcraft, LIGHTCRAFT, snackbars)
}

/** Opens [address] in the browser; the app itself has no way to the internet. */
@Composable
internal fun Link(@StringRes name: Int, address: String, snackbars: SnackbarHostState) {
    val uris = LocalUriHandler.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    ActionRow(
        onClick = {
            try {
                uris.openUri(address)
            } catch (_: IllegalArgumentException) {
                scope.launch { snackbars.showSnackbar(resources.getString(R.string.error_no_browser)) }
            }
        },
    ) {
        Text(stringResource(name), color = MaterialTheme.colorScheme.primary)
        Note(address.substringAfter("://"))
    }
}

@Composable
internal fun ActionRow(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.focusRing().clickable(role = Role.Button, onClick = onClick).then(modifier).fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp),
    verticalArrangement = Arrangement.Center,
    content = content,
)

@Composable
internal fun Section(@StringRes name: Int, modifier: Modifier = Modifier) = Text(
    stringResource(name),
    modifier.padding(top = Spacing.medium).semantics { heading() },
    color = MaterialTheme.colorScheme.primary,
    style = MaterialTheme.typography.titleMedium,
)

/** Some chips under the [name] of what they choose. */
@Composable
private fun Choice(@StringRes name: Int, chips: @Composable () -> Unit) = Column {
    Text(stringResource(name), style = MaterialTheme.typography.bodyLarge)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Spacing.small)) { chips() }
}
