package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun FolderContents(vm: PanelViewModel, id: String?, adding: Boolean,
    back: () -> Unit, add: () -> Unit, open: (FolderItem) -> Unit) {
    val library by vm.folderLibrary.collectAsStateWithLifecycle()
    val data = library ?: return LinearProgressIndicator(Modifier.fillMaxWidth())
    val folder = data.index.folders.find { it.id == id }
    val name = folder?.name ?: stringResource(R.string.folder_unorganized)
    val locale = LocalContext.current.resources.configuration.locales[0]
    var search by rememberSaveable { mutableStateOf(adding) }
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<FolderKind?>(null) }
    var selecting by remember { mutableStateOf(adding) }
    var selected by remember { mutableStateOf(emptySet<FolderTarget>()) }
    var confirming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<FolderTarget?>(null) }
    val contents = remember(data, id, adding) {
        if (!adding) data.contents(id)
        else {
            val existing = data.index.byFolder[id].orEmpty()
            data.items.filterNot { it.target in existing }
        }
    }
    val seriesCount = remember(contents) { contents.count { it.series != null } }
    val visible by produceState<List<FolderItem>?>(null, contents, kind, query, locale) {
        val text = query
        val filter = kind
        value = withContext(Dispatchers.Default) { contents.visibleItems(text, filter, locale) }
    }
    LaunchedEffect(contents) {
        if (selected.isNotEmpty()) selected = selected.intersect(contents.mapTo(hashSetOf()) { it.target })
    }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    fun resetScroll() { scope.launch { grid.scrollToItem(0) } }
    fun finishSelection() { selecting = adding; selected = emptySet() }
    fun toggle(target: FolderTarget) {
        selected = if (target in selected) selected - target else selected + target
    }
    BackHandler(enabled = selecting && !adding) { finishSelection() }
    if (renaming && folder != null) FolderNameDialog(vm, data.index.folders, folder,
        dismiss = { renaming = false }) { renaming = false }
    if (confirming && folder != null) AlertDialog(onDismissRequest = { confirming = false },
        title = { Text(stringResource(R.string.folder_delete_title)) },
        text = { Text(stringResource(R.string.folder_delete_body)) },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.ui_cancel)) } },
        confirmButton = {
            TextButton(onClick = {
                confirming = false
                vm.folderAction(R.string.folder_deleted) { vm.folderStore.delete(folder.id); back() }
            }) { Text(stringResource(R.string.ui_delete), color = MaterialTheme.colorScheme.error) }
        })
    sheet?.let { FolderSheet(vm, setOf(it), { sheet = null }) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.ui_back)) }
            Text(if (adding) stringResource(R.string.folder_content) else name,
                Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!adding) {
                IconButton(onClick = { search = !search; query = ""; resetScroll() }) {
                    Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search,
                        stringResource(if (search) R.string.ui_close else R.string.ui_search))
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.folder_actions)) }
                    DropdownMenu(menu, { menu = false }) {
                        if (folder != null) DropdownMenuItem(text = { Text(stringResource(R.string.folder_rename)) },
                            onClick = { menu = false; renaming = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.folder_pick)) },
                            onClick = { menu = false; selecting = true })
                        if (folder != null) DropdownMenuItem(text = { Text(stringResource(R.string.folder_delete),
                            color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; confirming = true })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (adding) name else folderCount(seriesCount, contents.size - seriesCount),
                Modifier.weight(1f), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            if (adding && folder != null) {
                Button(enabled = selected.isNotEmpty() && !pending, shape = PanelShape.control,
                    colors = panelActionColors(), onClick = {
                    pending = true
                    val targets = selected
                    vm.folderAction(R.string.folder_updated) {
                        try { vm.folderStore.change(targets, mapOf(folder.id to true)); back() }
                        finally { pending = false }
                    }
                }) { Text(stringResource(R.string.ui_save)) }
            } else if (folder != null && !selecting) {
                FilledTonalButton(onClick = add, shape = PanelShape.control) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.folder_content))
                }
            }
        }
        if (adding) Text(stringResource(R.string.folder_hint), style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
        if (search) FolderSearch(query, R.string.folder_query) { query = it; resetScroll() }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null, FolderKind.SERIES, FolderKind.ISSUE).forEach { filter ->
                FilterChip(selected = kind == filter, onClick = { kind = filter; resetScroll() }, label = {
                    Text(stringResource(when (filter) {
                        null -> R.string.folder_items
                        FolderKind.SERIES -> R.string.ui_series
                        FolderKind.ISSUE -> R.string.ui_issues_30ce4
                    }))
                })
            }
        }
        if (selecting) {
            FolderSelectionBar(vm, selected, visible.orEmpty().map { it.target },
                { if (it.isEmpty()) finishSelection() else selected = it }, id, adding)
        }
        val rows = visible
        if (rows == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (rows.isEmpty()) PanelNotice(stringResource(when {
            contents.isNotEmpty() -> R.string.folder_nomatch
            adding -> R.string.folder_nothing
            id == null -> R.string.folder_caught_up
            else -> R.string.folder_empty
        }))
        else LazyVerticalGrid(GridCells.Adaptive(
            if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.6f) 220.dp else 144.dp), state = grid, contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rows, key = { it.target.key }) { row ->
                val target = row.target
                val checked = target in selected
                val click: () -> Unit = { if (selecting) toggle(target) else open(row) }
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val type = stringResource(if (row.issue != null) R.string.folder_issue else R.string.folder_series)
                        Text("$type · ${target.universe.label}", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                            color = if (checked) PanelPalette.gold else PanelPalette.muted, fontWeight = FontWeight.Bold)
                        if (row.issue?.isInPhysicalCollection == true)
                            CollectionIcon(true, stringResource(R.string.in_collection))
                        if (selecting) {
                            val select = stringResource(R.string.folder_select, row.title)
                            Checkbox(checked, { toggle(target) }, Modifier.semantics { contentDescription = select })
                        } else Box {
                            var expanded by remember { mutableStateOf(false) }
                            IconButton(onClick = { expanded = true }) {
                                Icon(Icons.Outlined.MoreVert, stringResource(R.string.folder_actions))
                            }
                            DropdownMenu(expanded, { expanded = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.folder_add)) },
                                    onClick = { expanded = false; sheet = target })
                                if (folder != null) DropdownMenuItem(text = { Text(stringResource(R.string.folder_remove)) },
                                    onClick = {
                                        expanded = false
                                        vm.folderAction(R.string.folder_removed) {
                                            vm.folderStore.change(setOf(target), mapOf(folder.id to false))
                                        }
                                    })
                            }
                        }
                    }
                    if (row.series != null) SeriesLibraryCard(row.series, row.completed,
                        onFavorite = { vm.favoriteIn(target.universe, row.series) }, onClick = click, selecting = selecting)
                    else IssueLibraryCard(requireNotNull(row.issue), click)
                }
            }
        }
    }
}
