package com.mertcan.colorcanyy.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mertcan.colorcanyy.R
import com.mertcan.colorcanyy.data.LicenseEntry
import com.mertcan.colorcanyy.ui.IconAction
import com.mertcan.colorcanyy.ui.Note
import com.mertcan.colorcanyy.ui.theme.Spacing

/** [entries] are null until they are read. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(entries: List<LicenseEntry>?, onOpen: (LicenseEntry) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(entries, query) { entries?.filter { it.matches(query) }?.groupBy { it.group } }
    val list = rememberLazyListState()
    fun search(text: String) {
        query = text
        // or it would stay with the row that was on top
        list.requestScrollToItem(0)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_licenses)) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_back, R.string.back, onClick = onBack) },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val row = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = Spacing.medium)
            OutlinedTextField(
                query, ::search, row.padding(bottom = Spacing.small), label = { Text(stringResource(R.string.licenses_search)) },
                trailingIcon = if (query.isEmpty()) null else { { IconAction(R.drawable.ic_close, R.string.licenses_search_clear) { search("") } } },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), singleLine = true,
            )
            when {
                found == null -> Unit
                found.isEmpty() ->
                    Text(stringResource(R.string.licenses_none), row.padding(vertical = Spacing.medium).semantics { liveRegion = LiveRegionMode.Polite })
                else -> LazyColumn(Modifier.fillMaxSize(), list, horizontalAlignment = Alignment.CenterHorizontally) {
                    found.forEach { (group, members) ->
                        item(key = group.name, contentType = "group") { Section(group.label, row) }
                        items(members, key = { it.id }, contentType = { "entry" }) { entry ->
                            ActionRow(row, onClick = { onOpen(entry) }) {
                                Text(entry.name, style = MaterialTheme.typography.bodyLarge)
                                Note(entry.detail)
                                if (entry.note != null) Note(entry.note)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [entry] is null until it is read. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenseTextScreen(entry: LicenseEntry?, onBack: () -> Unit) {
    val snackbars = remember { SnackbarHostState() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(entry?.name.orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_back, R.string.back, onClick = onBack) },
            )
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        if (entry == null) return@Scaffold
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(Spacing.medium), verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                Text(entry.detail)
                if (entry.note != null) Text(entry.note)
                Link(R.string.license_source, entry.source, snackbars)
                val texts = remember(entry) { entry.texts.map(::paragraphs) }
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                        texts.forEach { paragraphs ->
                            HorizontalDivider()
                            paragraphs.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
}

/** One by one for screen readers, and without the spaces that center or indent lines on a page of 80 letters. */
fun paragraphs(text: String): List<String> = buildList {
    val lines = mutableListOf<String>()
    fun end() {
        if (lines.isNotEmpty()) add(lines.joinToString("\n"))
        lines.clear()
    }
    text.lines().map(String::trim).forEach { line -> if (line.isEmpty()) end() else lines += line }
    end()
}
