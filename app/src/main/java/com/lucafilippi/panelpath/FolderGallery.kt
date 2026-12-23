package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import androidx.compose.ui.graphics.Brush

@Composable internal fun LibraryV2Screen(
    vm: PanelViewModel, onManual: () -> Unit, onIssue: (String) -> Unit,
    onSeries: (Int) -> Unit, onSaga: (String) -> Unit, onSettings: () -> Unit, onQueue: () -> Unit,
    onHistory: () -> Unit, onFolder: (String?) -> Unit
) {
    val preferences by vm.libraryPreferences.collectAsStateWithLifecycle()
    val folders = preferences.foldersView
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelLogo(Modifier.size(34.dp), vm.universe)
            Text(stringResource(R.string.app_name), Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.headlineSmall, color = PanelPalette.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onSettings) {
                Icon(Icons.Outlined.Settings, stringResource(R.string.ui_settings), tint = PanelPalette.muted)
            }
            if (!folders) FilledTonalIconButton(onClick = onManual, shape = PanelShape.control) {
                Icon(Icons.Outlined.Add, stringResource(R.string.ui_add_comic_manually), tint = PanelPalette.accent)
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).background(PanelPalette.surface, PanelShape.card)
            .selectableGroup().padding(4.dp)) {
            listOf(R.string.folder_all, R.string.folder_tabs).forEachIndexed { i, label ->
                val active = folders == (i == 1)
                val tint = if (active) PanelPalette.ink else PanelPalette.muted
                Row(Modifier.weight(1f).clip(PanelShape.control)
                    .then(if (active) Modifier.background(PanelPalette.raised) else Modifier)
                    .selectable(active, role = Role.Tab) {
                        if (!active) vm.updateLibraryPreferences { it.copy(foldersView = i == 1) }
                    }.heightIn(min = 48.dp).padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (i == 0) Icons.Outlined.GridView else Icons.Outlined.Folder, null,
                        Modifier.size(19.dp), tint = if (active) PanelPalette.accent else tint)
                    Text(stringResource(label), Modifier.padding(start = 8.dp), color = tint,
                        style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (folders) FolderGallery(vm, onFolder)
        else AllLibrary(vm, onManual, onIssue, onSeries, onSaga, onQueue, onHistory)
    }
}

@Composable internal fun FolderSearch(value: String, label: Int, update: (String) -> Unit) {
    OutlinedTextField(value, update, Modifier.fillMaxWidth(), shape = PanelShape.control, colors = panelSearchColors(),
        singleLine = true, placeholder = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Outlined.Search, stringResource(R.string.ui_search)) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { update("") }) {
                Icon(Icons.Outlined.Close, stringResource(R.string.ui_clear))
            }
        })
}

@Composable private fun FolderGallery(vm: PanelViewModel, open: (String?) -> Unit) {
    val library by vm.folderLibrary.collectAsStateWithLifecycle()
    val data = library ?: return LinearProgressIndicator(Modifier.fillMaxWidth())
    val locale = LocalContext.current.resources.configuration.locales[0]
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    val folders = remember(data.index.folders, locale) { data.index.folders.alphabetical(locale) }
    val shown = remember(folders, query) {
        val key = query.searchKey()
        if (key.isEmpty()) folders else folders.filter { key in it.name.searchKey() }
    }
    val system = stringResource(R.string.folder_unorganized)
    val showSystem = data.unorganized.isNotEmpty() && query.searchKey() in system.searchKey()
    if (creating) FolderNameDialog(vm, folders, dismiss = { creating = false }) {
        creating = false
        query = ""
        open(it.id)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pluralStringResource(R.plurals.folder_count, folders.size, folders.size),
            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Button(onClick = { creating = true }, shape = PanelShape.control, colors = panelActionColors()) { Text(stringResource(R.string.folder_new)) }
    }
    Spacer(Modifier.height(8.dp))
    FolderSearch(query, R.string.folder_find) { query = it }
    LazyVerticalGrid(columns = GridCells.Adaptive(292.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
        if (showSystem) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeading(stringResource(R.string.folder_system)) }
            item(key = "system") {
                FolderCard(system, remember(data) { preview(data.unorganized) }, smart = true) { open(null) }
            }
        }
        if (shown.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionHeading(stringResource(R.string.folder_personal)) }
            items(shown, key = { "custom:${it.id}" }) { folder ->
                FolderCard(folder.name, remember(data, folder.id) { preview(data.contents(folder.id)) }) { open(folder.id) }
            }
        } else if (!showSystem || folders.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            PanelNotice(stringResource(if (query.isBlank()) R.string.folder_none else R.string.folder_nomatch))
        }
    }
}

@Composable internal fun folderCount(series: Int, issues: Int): String =
    pluralStringResource(R.plurals.folder_series_count, series, series) + " • " +
        pluralStringResource(R.plurals.folder_issue_count, issues, issues)

@Composable private fun FolderCard(name: String, preview: FolderPreview, smart: Boolean = false, open: () -> Unit) {
    val accent = if (smart) PanelPalette.gold else PanelPalette.accent
    Card(onClick = open, shape = PanelShape.card, border = BorderStroke(1.dp, PanelPalette.border),
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(accent.copy(alpha = .08f),
            PanelPalette.surface))).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.width(88.dp).height(126.dp).clip(PanelShape.control).background(PanelPalette.raised),
                contentAlignment = Alignment.Center) {
                if (preview.covers.isEmpty()) Icon(Icons.Outlined.FolderOpen, null, Modifier.size(46.dp), tint = accent)
                else CoverCollage(preview.covers, name)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (smart) Icons.Outlined.AutoAwesome else Icons.Outlined.Folder, null, tint = accent)
                Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(if (preview.covers.isEmpty()) stringResource(R.string.folder_empty)
                    else folderCount(preview.series, preview.issues),
                    style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = PanelPalette.muted)
        }
    }
}

@Composable private fun CoverCollage(images: List<String?>, title: String) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        val columns = when (images.size) {
            1 -> listOf(images)
            2 -> images.chunked(1)
            3 -> listOf(images.take(1), images.drop(1))
            else -> images.chunked(2)
        }
        columns.forEach { column ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                column.forEach { url ->
                    val cell = Modifier.weight(1f).fillMaxWidth()
                    if (url != null) CoverArt(url, title, cell, if (column.size == 1 && columns.size == 2)
                        androidx.compose.ui.layout.ContentScale.Crop else androidx.compose.ui.layout.ContentScale.Fit)
                    else Box(cell.background(PanelPalette.editorial), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Outlined.MenuBook, null, tint = PanelPalette.muted)
                    }
                }
            }
        }
    }
}
