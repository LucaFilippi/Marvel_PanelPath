@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lucafilippi.panelpath.data.*

@Composable internal fun AllLibrary(
    vm: PanelViewModel, onManual: () -> Unit, onIssue: (String) -> Unit,
    onSeries: (Int) -> Unit, onSaga: (String) -> Unit, onQueue: () -> Unit, onHistory: () -> Unit
) {
    val strings = LocalContext.current.resources
    val issues by vm.allIssues.collectAsStateWithLifecycle()
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val entries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val preferences by vm.libraryPreferences.collectAsStateWithLifecycle()
    var physical by rememberSaveable { mutableStateOf(false) }
    val tab = if (physical) 2 else preferences.libraryTab
    val libraryFilter = LibraryFilter.valueOf(preferences.libraryFilter)
    val librarySort = LibrarySort.valueOf(preferences.librarySort)
    var librarySearch by rememberSaveable { mutableStateOf("") }
    var selection by remember { mutableStateOf(emptySet<FolderTarget>()) }
    val index by vm.folderIndex.collectAsStateWithLifecycle()
    val locale = strings.configuration.locales[0]
    val folders = remember(index, locale) { index?.folders?.alphabetical(locale).orEmpty() }
    var filterId by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = folders.find { it.id == filterId }
    val allowed = folder?.let { index?.byFolder[it.id].orEmpty() }
    fun target(kind: FolderKind, id: String) = FolderTarget(vm.universe, kind, id)
    val savedIssues = remember(issues, allowed, physical) {
        issues.filter { issue ->
            (if (physical) issue.isInPhysicalCollection else issue.inLibrary) &&
                (allowed == null || target(FolderKind.ISSUE, issue.id) in allowed)
        }
    }
    val physicalCount = remember(physical, issues) {
        if (physical) issues.count { it.isInPhysicalCollection } else 0
    }
    val savedSeries = remember(series, allowed) {
        series.filter { it.inLibrary && (allowed == null || target(FolderKind.SERIES, it.id) in allowed) }
    }
    val completed = remember(savedIssues) { savedIssues.filter { it.status == ReadingStatus.COMPLETED } }
    val shownSeries = remember(savedSeries, issues, libraryFilter, librarySearch, librarySort, physical) {
        if (physical) return@remember emptyList()
        sortLibrarySeries(filterLibrarySeries(savedSeries, issues, libraryFilter, librarySearch), librarySort)
    }
    val continueRows = remember(savedSeries, issues, tab) {
        if (tab == 0) continueReadingSeries(savedSeries, issues) else emptyList()
    }
    val visible = remember(tab, shownSeries, savedIssues, completed) {
        buildList {
            if (tab == 0 || tab == 1) shownSeries.forEach { add(target(FolderKind.SERIES, it.series.id)) }
            if (tab != 1) (if (tab == 3) completed else savedIssues).forEach { if (it.inLibrary) add(target(FolderKind.ISSUE, it.id)) }
        }
    }
    LaunchedEffect(physical, visible) {
        if (physical && selection.isNotEmpty()) selection = selection.intersect(visible.toSet())
    }
    fun toggle(item: FolderTarget) { selection = if (item in selection) selection - item else selection + item }
    val activeSaga = sagas.maxByOrNull { it.updatedAt }
    val activeProgress = activeSaga?.let { sagaProgress(entries.filter { e -> e.sagaId == it.id }, tracked, issues) }
    Column(Modifier.fillMaxSize()) {
        if (selection.isNotEmpty()) {
            FolderSelectionBar(vm, selection, visible, { selection = it }) {
                if (selection.all { it.kind == FolderKind.ISSUE }) {
                    val selected = issues.filter { target(FolderKind.ISSUE, it.id) in selection }
                    bulkActions(strings).forEach { (action, label) ->
                        TextButton(onClick = { vm.bulkAction(selected, action); selection = emptySet() }) { Text(label) }
                    }
                }
            }
        }
        val minCoverCell = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.6f) 220.dp else 144.dp
        LazyVerticalGrid(columns = GridCells.Adaptive(minCoverCell), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (tab == 0 && continueRows.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading(strings.getString(R.string.ui_continue_reading))
                    continueRows.take(4).forEach { row ->
                        Card(onClick = { row.nextIssue?.let { onIssue(it.id) } }, shape = PanelShape.card, colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                CoverArt(row.series.image, row.series.title, Modifier.size(54.dp, 72.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(row.series.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(strings.getString(R.string.ui_of_issues_read, row.completed, row.series.issueCount ?: "?"), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                                    Text(strings.getString(R.string.ui_next, row.nextIssue?.number ?: "?"), color = PanelPalette.accent)
                                }
                                Icon(Icons.Outlined.ChevronRight, contentDescription = strings.getString(R.string.ui_continue_2e026), tint = PanelPalette.accent)
                            }
                        }
                    }
                }
            }
            if (folder == null && tab == 0 && activeSaga != null && activeProgress != null && activeProgress.nextIssueId != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Card(onClick = { onSaga(activeSaga.id) }, shape = PanelShape.feature, colors = CardDefaults.cardColors(containerColor = PanelPalette.surface),
                    border = BorderStroke(1.dp, PanelPalette.border)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CoverArt(activeSaga.cover, activeSaga.name, Modifier.width(112.dp).height(150.dp))
                        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(activeSaga.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
                            Text(strings.getString(R.string.ui_continue_your_journey), color = PanelPalette.muted)
                            Text(strings.getString(R.string.ui_of_issues, activeProgress.completed, activeProgress.total), color = PanelPalette.muted)
                            PanelProgress(activeProgress.percent / 100f, Modifier.fillMaxWidth())
                            activeProgress.nextIssueId?.let { next ->
                                Button(onClick = { onIssue(next) }, colors = panelActionColors()) { Text(strings.getString(R.string.ui_continue_ab346)) }
                            }
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading(strings.getString(R.string.ui_my_library),
                        if (physical) strings.getQuantityString(R.plurals.physical_count, physicalCount, physicalCount)
                        else strings.getString(R.string.ui_issues_completed_91a45, savedIssues.size, completed.size))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = onHistory) { Text(strings.getString(R.string.ui_reading_history)) }
                        FilledTonalButton(onClick = onQueue) { Text(strings.getString(R.string.ui_reading_queue_36266, issues.count { it.queued })) }
                        TextButton(onClick = onManual) { Text(strings.getString(R.string.ui_add_comic_manually_2e64d)) }
                        FilterChip(selected = physical, onClick = { physical = !physical; selection = emptySet() },
                            label = { Text(stringResource(R.string.physical_collection)) },
                            leadingIcon = { CollectionIcon(physical) }, shape = PanelShape.control)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(strings.getString(R.string.ui_all), strings.getString(R.string.ui_series), strings.getString(R.string.ui_issues_30ce4), strings.getString(R.string.ui_completed)).forEachIndexed { index, label ->
                            FilterChip(!physical && tab == index, onClick = {
                                if (physical) selection = emptySet()
                                physical = false
                                vm.updateLibraryPreferences { it.copy(libraryTab = index) }
                            }, label = { Text(label) },
                                shape = PanelShape.control)
                        }
                    }
                    if (folders.isNotEmpty()) AnalyticsChoice(stringResource(R.string.folder_filter),
                        folder, listOf(null) + folders, { it?.name ?: strings.getString(R.string.folder_any) }) {
                        filterId = it?.id
                    }
                    if (tab == 0 || tab == 1) {
                        OutlinedTextField(librarySearch, { librarySearch = it }, shape = PanelShape.control, colors = panelSearchColors(), label = { Text(strings.getString(R.string.ui_search_saved_series)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LibraryFilter.values().forEach { option -> FilterChip(libraryFilter == option, onClick = { vm.updateLibraryPreferences { it.copy(libraryFilter = option.name) } }, label = { Text(option.displayName(strings)) }) }
                        }
                        var sortMenu by remember { mutableStateOf(false) }
                        Box {
                            TextButton(onClick = { sortMenu = true }) { Text(strings.getString(R.string.ui_sort, librarySort.displayName(strings))) }
                            DropdownMenu(sortMenu, { sortMenu = false }) { LibrarySort.values().forEach { option -> DropdownMenuItem(text = { Text(option.displayName(strings)) }, onClick = { vm.updateLibraryPreferences { it.copy(librarySort = option.name) }; sortMenu = false }) } }
                        }
                    }
                }
            }
            if (tab == 0 || tab == 1) gridItems(shownSeries, key = { "series-${it.series.id}" }) { row ->
                val item = target(FolderKind.SERIES, row.series.id)
                LibraryItemActions(vm, item, row.series.title, item in selection, { toggle(item) }) { longPress ->
                    SeriesLibraryCard(row.series, row.completed, { vm.favoriteSeries(row.series.metronId, !row.series.favorite) },
                        { onSeries(row.series.metronId) }, longPress = longPress)
                }
            }
            if (tab != 1) gridItems(if (tab == 3) completed else savedIssues, key = { "issue-${it.id}" }) { item ->
                val ref = target(FolderKind.ISSUE, item.id)
                LibraryItemActions(vm, ref, item.title, ref in selection, { toggle(ref) }, item) { longPress ->
                    IssueLibraryCard(item, { onIssue(item.id) }, longPress)
                    IssueQuickActions(vm, item, onIssue)
                }
            }
            if ((tab == 0 && shownSeries.isEmpty() && savedIssues.isEmpty()) || (tab == 1 && shownSeries.isEmpty()) ||
                (tab == 2 && savedIssues.isEmpty()) || (tab == 3 && completed.isEmpty())) item(span = { GridItemSpan(maxLineSpan) }) {
                PanelNotice(if (physical) stringResource(R.string.physical_empty) else when (tab) { 1 -> strings.getString(R.string.ui_no_series_saved_yet_find_one_in_search); 2 -> strings.getString(R.string.ui_no_issues_saved_yet_add_a_comic_or_search_metron); 3 -> strings.getString(R.string.ui_completed_issues_will_appear_here_including_issues_finished_); else -> strings.getString(R.string.ui_your_library_is_empty_add_a_comic_to_begin) })
            }
        }
    }
}

@Composable private fun LibraryItemActions(vm: PanelViewModel, target: FolderTarget, title: String,
    selected: Boolean, toggle: () -> Unit, issue: SavedIssue? = null, card: @Composable (onLongPress: (() -> Unit)?) -> Unit) {
    var show by remember { mutableStateOf(false) }
    val label = stringResource(R.string.folder_select, title)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (issue?.inLibrary != false) Checkbox(selected, { toggle() }, Modifier.semantics { contentDescription = label })
            if (issue != null) CollectionToggle(issue.isInPhysicalCollection, title) { vm.togglePhysical(issue) }
            if (issue?.inLibrary != false) IconButton(onClick = { show = true }) {
                Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.folder_add), tint = PanelPalette.muted)
            }
        }
        card(if (issue?.inLibrary != false) ({ show = true }) else null)
    }
    if (show) FolderSheet(vm, setOf(target), { show = false })
}

@Composable internal fun SeriesLibraryCard(series: SavedSeries, completed: Int, onFavorite: () -> Unit,
    onClick: () -> Unit, selecting: Boolean = false, longPress: (() -> Unit)? = null) {
    val strings = LocalContext.current.resources
    Card(shape = PanelShape.card, colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), border = BorderStroke(1.dp, PanelPalette.border)) {
        Column(Modifier.combinedClickable(onClick = onClick, onLongClick = longPress,
            onLongClickLabel = longPress?.let { strings.getString(R.string.folder_add) })) {
            CoverArt(series.image, series.title, Modifier.fillMaxWidth().aspectRatio(.68f))
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(series.title.displaySeriesTitle(strings), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                listOfNotNull(series.year?.toString(), series.volume?.let { "Vol. $it" }).joinToString(" · ").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted) }
                if (!selecting) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onFavorite, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(if (series.favorite) strings.getString(R.string.ui_favorite) else strings.getString(R.string.ui_favorite_328d0), color = if (series.favorite) PanelPalette.accent else PanelPalette.muted) }
                    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(strings.getString(R.string.ui_open)) }
                }
                Text(if (series.issueCount != null) strings.getString(R.string.ui_of_issues, completed, series.issueCount) else strings.getString(R.string.ui_completed_04c16, completed), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                series.issueCount?.takeIf { it > 0 }?.let { PanelProgress(completed.toFloat() / it, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable internal fun IssueLibraryCard(issue: SavedIssue, onClick: () -> Unit, longPress: (() -> Unit)? = null) {
    val strings = LocalContext.current.resources
    Card(shape = PanelShape.card, colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), border = BorderStroke(1.dp, PanelPalette.border)) {
        Column(Modifier.combinedClickable(onClick = onClick, onLongClick = longPress,
            onLongClickLabel = longPress?.let { strings.getString(R.string.folder_add) })) {
            CoverArt(issue.image, issue.title, Modifier.fillMaxWidth().aspectRatio(.68f))
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(issue.title.displayIssueTitle(strings), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val edition = listOfNotNull(issue.volume?.let { "Vol. $it" }, issue.number.takeIf { it.isNotBlank() }?.let { "#$it" }).joinToString(" · ")
                if (edition.isNotEmpty()) Text(edition, color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                Text(issue.status.label(), color = if (issue.status == ReadingStatus.COMPLETED) PanelPalette.success else PanelPalette.ink,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable internal fun SearchV2Screen(
    vm: PanelViewModel,
    onSeries: (Int) -> Unit,
    onIssue: (Int) -> Unit,
    onSettings: () -> Unit,
    onProviders: () -> Unit
) {
    val strings = LocalContext.current.resources
    val series by vm.searchResults.collectAsStateWithLifecycle()
    val issues by vm.issueSearchResults.collectAsStateWithLifecycle()
    val seriesNext by vm.searchHasNext.collectAsStateWithLifecycle()
    val issuesNext by vm.issueSearchHasNext.collectAsStateWithLifecycle()
    val savedSeries by vm.savedSeries.collectAsStateWithLifecycle()
    val busy by vm.searchBusy.collectAsStateWithLifecycle()
    val query by vm.searchTerm.collectAsStateWithLifecycle()
    val selection by vm.searchProvider.collectAsStateWithLifecycle()
    val notice by vm.searchNotice.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var showProviders by remember { mutableStateOf(false) }
    val showSeries = tab != 2
    val showIssues = tab != 1
    val empty = (!showSeries || series.isEmpty()) && (!showIssues || issues.isEmpty())
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PanelHeader(strings.getString(R.string.ui_discover), "", onSettings)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { showProviders = true }) {
                    Text(selection?.label ?: stringResource(R.string.provider_automatic))
                }
                DropdownMenu(showProviders, { showProviders = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.provider_automatic)) }, onClick = {
                        vm.chooseSearchProvider(null); showProviders = false
                    })
                    ComicProvider.entries.forEach { provider ->
                        DropdownMenuItem(text = { Text(provider.label) }, onClick = {
                            vm.chooseSearchProvider(provider); showProviders = false
                        })
                    }
                }
            }
            TextButton(onClick = onProviders) { Text(stringResource(R.string.provider_settings)) }
        }
        OutlinedTextField(query, vm::search, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(strings.getString(R.string.ui_search_series_or_issues)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = { if (query.isNotBlank()) IconButton(onClick = { vm.search("") }) { Icon(Icons.Outlined.Close, strings.getString(R.string.ui_clear_search)) } },
            shape = PanelShape.control, colors = panelSearchColors())
        FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(strings.getString(R.string.ui_all), strings.getString(R.string.ui_series), strings.getString(R.string.ui_issues_30ce4)).forEachIndexed { index, label ->
                FilterChip(tab == index, onClick = { tab = index }, label = { Text(label) }, shape = PanelShape.control)
            }
        }
        if (busy && !empty) LinearProgressIndicator(color = PanelPalette.accent, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
            item { SectionHeading(strings.getString(R.string.ui_search_results),
                if (query.isBlank()) strings.getString(R.string.ui_enter_a_title) else strings.getString(R.string.ui_matching_comics)) }
            if (notice != null) item { PanelNotice(notice.orEmpty()) }
            if (query.isBlank() && (selection == null || selection == ComicProvider.GCD)) {
                item { Text(stringResource(R.string.provider_issue_search_hint), color = PanelPalette.muted) }
            }
            if (busy && empty) item { PanelLoading(strings.getString(R.string.ui_searching)) }
            if (showSeries) items(series, key = { "series-${it.id}" }) { item ->
                val cover = savedSeries.find { it.matchesCatalogId(item.id) }?.image ?: item.image
                    ?: issues.firstOrNull { it.series?.id == item.id }?.image
                SearchResultCard(true, item.series.displaySeriesTitle(strings), item.yearBegan?.toString(),
                    item.publisher?.name, cover, item.id, { onSeries(item.id) }, { vm.saveSeries(item, cover) })
            }
            if (showIssues) items(issues, key = { "issue-${it.id}" }) { item ->
                SearchResultCard(false, item.officialTitle().displayIssueTitle(strings), item.coverDate?.take(4),
                    item.publisher?.name ?: item.series?.publisher?.name, item.image, item.id,
                    { onIssue(item.id) }, { vm.saveCatalogIssue(item) {} })
            }
            if (showSeries && seriesNext) item {
                TextButton(onClick = vm::loadMoreSeries, enabled = !busy) { Text(strings.getString(R.string.ui_load_more_series)) }
            }
            if (showIssues && issuesNext) item {
                TextButton(onClick = vm::loadMoreSearchIssues, enabled = !busy) { Text(strings.getString(R.string.ui_load_more_issues)) }
            }
            if (query.isNotBlank() && !busy && empty) {
                if (notice == null) item { PanelNotice(strings.getString(R.string.ui_no_matching_comics_found)) }
                item {
                    TextButton(onClick = { showProviders = true }) { Text(stringResource(R.string.provider_manual_alternative)) }
                }
            }
        }
    }
}

@Composable private fun SearchResultCard(isSeries: Boolean, title: String, year: String?, publisher: String?, cover: String?, key: Int, onOpen: () -> Unit, onSave: () -> Unit) {
    val strings = LocalContext.current.resources
    val type = if (isSeries) strings.getString(R.string.ui_series_74f19) else strings.getString(R.string.ui_issue)
    Card(onClick = onOpen, shape = PanelShape.card, border = BorderStroke(1.dp, PanelPalette.border),
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            CoverArt(cover, title, Modifier.size(76.dp, 110.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Surface(color = if (isSeries) PanelPalette.editorial else PanelPalette.track,
                    contentColor = if (isSeries) PanelPalette.accent else PanelPalette.ink, shape = PanelShape.control) {
                    Text(type, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                year?.let { Text("($it)", style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted) }
                publisher?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted) }
                ComicProvider.fromKey(key)?.let { Text(stringResource(R.string.provider_source, it.label), color = PanelPalette.muted, style = MaterialTheme.typography.labelSmall) }
            }
            IconButton(onClick = onSave) { Icon(Icons.Outlined.BookmarkAdd, contentDescription = strings.getString(R.string.ui_save_f8fb4, type), tint = PanelPalette.accent) }
        }
    }
}

@Composable internal fun SettingsV2Screen(
    vm: PanelViewModel,
    onBackup: () -> Unit,
    onProviders: () -> Unit,
    language: PanelLanguage,
    onLanguage: (PanelLanguage) -> Unit,
    onTutorial: () -> Unit,
    onUniverse: (Universe) -> Unit,
    onUpdates: () -> Unit,
    onNotifications: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalContext.current.resources
    val profile by vm.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showName by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var name by remember(profile?.name) { mutableStateOf(profile?.name.orEmpty()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, strings.getString(R.string.ui_back)) }
            Spacer(Modifier.width(12.dp))
            Text(strings.getString(R.string.ui_settings), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        }
        EditorialPanel {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(50.dp).background(PanelPalette.action, PanelShape.control), contentAlignment = Alignment.Center) {
                    Text(profile?.name?.take(1)?.uppercase() ?: "P", color = Color.White, style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.weight(1f)) {
                    Text(profile?.name ?: strings.getString(R.string.ui_reader), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(strings.getString(R.string.ui_local_reading_profile), color = PanelPalette.muted)
                    TextButton(onClick = { showName = true }, contentPadding = PaddingValues(0.dp)) { Text(strings.getString(R.string.ui_edit_profile)) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        SettingsTitle(stringResource(R.string.provider_settings))
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(stringResource(R.string.provider_settings), stringResource(R.string.provider_settings_detail),
                    onProviders, icon = Icons.Outlined.Lock)
            }
        }
        Spacer(Modifier.height(24.dp))
        SettingsTitle(strings.getString(R.string.ui_preferences))
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(stringResource(R.string.updates_title), stringResource(R.string.updates_intro), onUpdates)
                HorizontalDivider(color = PanelPalette.border)
                SettingsRow(stringResource(R.string.notifications_title), stringResource(R.string.reminder_settings_detail), onNotifications)
                HorizontalDivider(color = PanelPalette.border)
                val other = Universe.entries.first { it != vm.universe }
                SettingsRow(stringResource(R.string.switch_universe, other.label),
                    stringResource(R.string.current_universe, vm.universe.label), { onUniverse(other) })
                HorizontalDivider(color = PanelPalette.border)
                SettingsRow(stringResource(R.string.language), language.label, { showLanguage = true })
                HorizontalDivider(color = PanelPalette.border)
                SettingsRow(strings.getString(R.string.ui_appearance), strings.getString(R.string.ui_dark), { info = strings.getString(R.string.ui_appearance) to strings.getString(R.string.ui_panelpath_currently_uses_the_dark_theme_shown_here) }, icon = Icons.Outlined.DarkMode)
                HorizontalDivider(color = PanelPalette.border)
                SettingsRow(strings.getString(R.string.ui_comic_library), strings.getString(R.string.ui_saved_locally), { info = strings.getString(R.string.ui_comic_library) to strings.getString(R.string.ui_saved_series_issues_reading_progress_and_ratings_are_availab) }, icon = Icons.Outlined.Book)
                HorizontalDivider(color = PanelPalette.border)
                SettingsRow(strings.getString(R.string.ui_data_storage), strings.getString(R.string.ui_on_this_device), { info = strings.getString(R.string.ui_data_storage) to strings.getString(R.string.ui_your_reading_data_is_stored_on_this_device_uninstalling_the_) }, icon = Icons.Outlined.Storage)
            }
        }
        Spacer(Modifier.height(24.dp))
        SettingsTitle(strings.getString(R.string.ui_data_backup))
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(strings.getString(R.string.ui_data_backup), strings.getString(R.string.ui_export_merge_or_restore_your_data), onBackup, icon = Icons.Outlined.Storage)
            }
        }
        Spacer(Modifier.height(24.dp))
        SettingsTitle(strings.getString(R.string.ui_maintenance))
        val repair by vm.metadataProgress.collectAsStateWithLifecycle()
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(strings.getString(R.string.ui_repair_library_metadata), repair?.displaySummary(strings) ?: strings.getString(R.string.ui_recover_missing_series_and_issue_titles), { vm.repairMetadata() }, enabled = repair?.running != true, icon = Icons.Outlined.Build)
                if (repair?.running == true) LinearProgressIndicator(progress = { (repair!!.checked.toFloat() / repair!!.total.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(24.dp))
        SettingsTitle(stringResource(R.string.tutorial_help))
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(stringResource(R.string.tutorial_restart), onClick = onTutorial)
            }
        }
        Spacer(Modifier.height(24.dp))
        SettingsTitle(strings.getString(R.string.ui_about))
        Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), shape = PanelShape.card) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SettingsRow(strings.getString(R.string.ui_about_panelpath), onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/LucaFilippi/Marvel_PanelPath"))) }, icon = Icons.Outlined.Info)
                HorizontalDivider(color = PanelPalette.border)
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PanelBrandIdentity(vm.universe)
                    MosaikCredit()
                }
                Text(stringResource(R.string.panelpath_independent), Modifier.padding(bottom = 12.dp),
                    color = PanelPalette.muted)
                SettingsRow(stringResource(R.string.provider_licenses), onClick = onProviders)
                HorizontalDivider(color = PanelPalette.border)
                val version = stringResource(R.string.beta_version, BuildConfig.VERSION_NAME)
                val betaDetails = stringResource(R.string.brand_release_name)
                SettingsRow(strings.getString(R.string.ui_version), version, { info = version to betaDetails })
            }
        }
        MosaikCredit(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 28.dp))
    }
    if (showLanguage) AlertDialog(
        onDismissRequest = { showLanguage = false },
        title = { Text(stringResource(R.string.language)) },
        text = {
            LanguageOptions(language) {
                showLanguage = false
                onLanguage(it)
            }
        },
        confirmButton = {
            TextButton(onClick = { showLanguage = false }) {
                Text(stringResource(R.string.close_action))
            }
        }
    )
    if (showName) AlertDialog(onDismissRequest = { showName = false }, title = { Text(strings.getString(R.string.ui_edit_profile)) }, text = {
        OutlinedTextField(name, { name = it }, label = { Text(strings.getString(R.string.ui_profile_name)) }, singleLine = true)
    }, confirmButton = { TextButton(onClick = { vm.rename(name); showName = false }, enabled = name.isNotBlank()) { Text(strings.getString(R.string.ui_save)) } },
        dismissButton = { TextButton(onClick = { showName = false }) { Text(strings.getString(R.string.ui_cancel)) } })
    info?.let { (title, detail) -> AlertDialog(onDismissRequest = { info = null }, title = { Text(title) }, text = { Text(detail) }, confirmButton = { TextButton(onClick = { info = null }) { Text(strings.getString(R.string.ui_ok)) } }) }
}

@Composable private fun SettingsTitle(title: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
}

@Composable private fun SettingsRow(label: String, detail: String? = null, onClick: () -> Unit, enabled: Boolean = true, icon: ImageVector? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        icon?.let { Icon(it, contentDescription = null, tint = PanelPalette.accent, modifier = Modifier.size(20.dp)) }
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            detail?.let { Text(it, color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall) }
        }
        if (detail != BuildConfig.VERSION_NAME) Icon(Icons.Outlined.ChevronRight, null, tint = PanelPalette.muted)
    }
}

@Composable internal fun SagaPickerDialog(vm: PanelViewModel, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val strings = LocalContext.current.resources
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(strings.getString(R.string.ui_choose_a_saga)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sagas.forEach { saga -> TextButton(onClick = { onPick(saga.id) }) { Text(saga.name) } }
            OutlinedTextField(newName, { newName = it }, label = { Text(strings.getString(R.string.ui_or_create_a_saga)) })
            TextButton(onClick = { vm.createSaga(newName, "") { onPick(it) } }, enabled = newName.isNotBlank()) { Text(strings.getString(R.string.ui_create_and_choose)) }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(strings.getString(R.string.ui_cancel)) } })
}

@Composable internal fun SavedDetailsV2Screen(vm: PanelViewModel, id: String, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    val issues by vm.allIssues.collectAsStateWithLifecycle()
    val issue = issues.find { it.id == id }
    var choosingSaga by remember { mutableStateOf(false) }
    var readingEditor by remember { mutableStateOf(false) }
    val readingEvents by vm.readingEvents.collectAsStateWithLifecycle()
    if (issue == null) { PanelLoading(strings.getString(R.string.ui_loading_issue)); return }
    if (readingEditor) ReadingEventEditor(vm, issues, readingEvents, fixedIssue = issue, onDismiss = { readingEditor = false })
    if (choosingSaga) SagaPickerDialog(vm, { vm.addIssueToSaga(it, issue); choosingSaga = false }, { choosingSaga = false })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val cover = rememberIssueCover(issue.image)
        ComicHero(issue.title.displayIssueTitle(strings), issue.image, listOfNotNull(issue.series.takeIf { it.isNotBlank() },
            issue.number.takeIf { it.isNotBlank() }?.let { "#$it" }, issue.volume?.let { "Vol. $it" }, issue.year?.toString()).joinToString(" · "), shared = cover)
        AnalyticsCard(strings.getString(R.string.ui_reading_status)) { StatusPicker(issue.status, showLabel = false) { vm.setStatus(issue, it) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CollectionChip(issue.isInPhysicalCollection) { vm.togglePhysical(issue) }
            if (issue.inLibrary) AddToFoldersButton(vm, FolderTarget(vm.universe, FolderKind.ISSUE, issue.id))
        }
        DetailedRatingCard(issue, shared = cover) { category, value -> vm.rate(issue, category, value) }
        AnalyticsCard(strings.getString(R.string.ui_comic_details)) {
            issue.publisher?.let { Text(strings.getString(R.string.ui_publisher, it), color = PanelPalette.muted) }
            Text(strings.getString(R.string.ui_source, issue.source.displayName(strings)), color = PanelPalette.muted,
                style = MaterialTheme.typography.bodySmall)
            issue.metronId?.let { CatalogSourceLink(it, isSeries = false, showLabel = false) }
            issue.description?.let { Text(it) }
        }
        OutlinedButton(onClick = { if (issue.queued) vm.unqueueIssue(issue) else vm.queueIssue(issue) }) { Text(if (issue.queued) strings.getString(R.string.ui_remove_from_reading_queue) else strings.getString(R.string.ui_add_to_reading_queue)) }
        OutlinedButton(onClick = { readingEditor = true }) { Text(strings.getString(R.string.ui_log_reading_or_rereading)) }
        Button(onClick = { choosingSaga = true }) { Text(strings.getString(R.string.ui_add_to_saga_97602)) }
        if (issue.inLibrary) OutlinedButton(onClick = { vm.remove(issue, onDone) }) { Text(strings.getString(R.string.ui_remove_from_library_a3c22), color = MaterialTheme.colorScheme.error) }
        else OutlinedButton(onClick = { vm.saveLocalIssue(issue) }) { Text(strings.getString(R.string.ui_save_to_library_b944d)) }
    }
}

@Composable internal fun RemoteIssueV2Screen(vm: PanelViewModel, id: Int, targetSaga: String, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    LaunchedEffect(id) { vm.openIssue(id) }
    val data by vm.selectedIssue.collectAsStateWithLifecycle()
    val busy by vm.issueBusy.collectAsStateWithLifecycle()
    val failure by vm.issueFailure.collectAsStateWithLifecycle()
    val issues by vm.allIssues.collectAsStateWithLifecycle()
    var choosingSaga by remember { mutableStateOf(false) }
    var readingIssue by remember { mutableStateOf<SavedIssue?>(null) }
    val readingEvents by vm.readingEvents.collectAsStateWithLifecycle()
    readingIssue?.let { local -> ReadingEventEditor(vm, issues, readingEvents, fixedIssue = local, onDismiss = { readingIssue = null }) }
    if (choosingSaga && data != null) SagaPickerDialog(vm, { vm.addRemoteIssueToSaga(it, data!!); choosingSaga = false }, { choosingSaga = false })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy && data == null) PanelLoading(strings.getString(R.string.ui_loading_issue))
        else if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failure != null) PanelNotice(failure.orEmpty())
        data?.let { issue ->
            val canonical = remember(issues, issue) {
                val links = issue.links.withKey(issue.id)
                val keys = links.keys()
                issues.find { it.metronId == issue.id } ?: issues.singleOrNull { saved ->
                    saved.catalogLinks().keys().any(keys::contains)
                }?.takeIf { it.catalogLinks().compatible(links) }
            }
            val cover = rememberIssueCover(canonical.displayedCover(issue))
            ComicHero(issue.officialTitle().displayIssueTitle(strings), canonical.displayedCover(issue), listOfNotNull(issue.series?.name,
                issue.number?.takeIf { it.isNotBlank() }?.let { "#$it" }).joinToString(" · "), shared = cover)
            if (canonical?.inLibrary != true) Button(onClick = { vm.saveCatalogIssue(issue, onDone) }, colors = panelActionColors()) { Text(strings.getString(R.string.ui_add_to_library_84540)) }
            else Text(strings.getString(R.string.ui_saved_in_library), color = PanelPalette.success)
            AnalyticsCard(strings.getString(R.string.ui_reading_status)) {
                StatusPicker(canonical?.status ?: ReadingStatus.WANT_TO_READ, showLabel = false) { vm.setRemoteStatus(issue, it) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CollectionChip(canonical?.isInPhysicalCollection == true) { vm.togglePhysical(issue) }
                if (canonical?.inLibrary == true) AddToFoldersButton(vm, FolderTarget(vm.universe, FolderKind.ISSUE, canonical.id))
            }
            DetailedRatingCard(canonical, issue, cover) { category, value -> vm.rateRemote(issue, category, value) }
            AnalyticsCard(strings.getString(R.string.ui_comic_details)) {
                issue.coverDate?.let { Text(strings.getString(R.string.ui_cover_date, it.displayDate(strings)), color = PanelPalette.muted) }
                issue.publisher?.let { Text(strings.getString(R.string.ui_publisher, it.name), color = PanelPalette.muted) }
                CatalogSourceLink(issue.id, isSeries = false)
                issue.desc?.let { Text(it) }
            }
            if (canonical == null) OutlinedButton(onClick = { vm.queueRemote(issue) }) { Text(strings.getString(R.string.ui_add_to_reading_queue)) }
            if (canonical != null) OutlinedButton(onClick = { if (canonical.queued) vm.unqueueIssue(canonical) else vm.queueIssue(canonical) }) { Text(if (canonical.queued) strings.getString(R.string.ui_remove_from_reading_queue) else strings.getString(R.string.ui_add_to_reading_queue)) }
            OutlinedButton(onClick = { vm.prepareReading(issue) { readingIssue = it } }) { Text(strings.getString(R.string.ui_log_reading_or_rereading)) }
            Button(onClick = { if (targetSaga.isBlank()) choosingSaga = true else vm.addRemoteIssueToSaga(targetSaga, issue) }) { Text(strings.getString(R.string.ui_add_to_saga_97602)) }
        }
    }
}

@Composable internal fun SeriesV2Screen(vm: PanelViewModel, id: Int, targetSaga: String, onIssue: (Int) -> Unit, onSavedIssue: (String) -> Unit) {
    val strings = LocalContext.current.resources
    LaunchedEffect(id) { vm.openSeries(id) }
    val remote by vm.selectedSeries.collectAsStateWithLifecycle()
    val loaded by vm.seriesIssues.collectAsStateWithLifecycle()
    val remoteIssues = if (remote?.id == id) loaded else emptyList()
    val hasNext by vm.issuesHasNext.collectAsStateWithLifecycle()
    val busy by vm.seriesBusy.collectAsStateWithLifecycle()
    val failure by vm.seriesFailure.collectAsStateWithLifecycle()
    val all by vm.allIssues.collectAsStateWithLifecycle()
    val physicalKeys = remember(all) {
        all.asSequence().filter { it.isInPhysicalCollection }.flatMap { it.catalogLinks().keys() }.toHashSet()
    }
    val savedSeries by vm.savedSeries.collectAsStateWithLifecycle()
    val saved = savedSeries.find { it.metronId == id } ?: savedSeries.singleOrNull { it.matchesCatalogId(id) }
    val dto = remote?.takeIf { it.id == id } ?: saved?.let { CatalogSeries(it.metronId, it.title, it.year, it.publisher?.let { name -> CatalogPublisher(name = name) }, it.issueCount, it.description) }
    val series = remember(saved, id) { saved ?: SavedSeries(metronId = id, title = "") }
    val navigation = remember(series, all, remoteIssues, dto?.issueCount, hasNext, busy, failure) {
        seriesNavigation(series, all, remoteIssues, dto?.issueCount ?: saved?.issueCount,
            hasNext && remote?.id == id && failure == null, remote?.id == id && !busy && !hasNext && failure == null)
    }
    LaunchedEffect(id, navigation.needsPage, busy, remoteIssues.size) {
        if (navigation.needsPage && !busy) vm.loadMoreIssues()
    }
    val localIssues = remember(navigation) { navigation.rows.mapNotNull { it.saved } }
    var choosingSaga by remember { mutableStateOf(false) }
    var membershipSaga by remember(id, targetSaga) { mutableStateOf(targetSaga.takeIf { it.isNotBlank() }) }
    if (choosingSaga) SagaPickerDialog(vm, { membershipSaga = it; choosingSaga = false }, { choosingSaga = false })
    val selectableIssues = remember(remoteIssues, localIssues) { (remoteIssues + localIssues.mapNotNull { item -> item.metronId?.let { externalId ->
        CatalogIssue(id = externalId, series = CatalogIssueSeries(id, item.series), number = item.number,
            issue = item.title, image = item.image, desc = item.description, links = item.catalogLinks())
    } }).distinctBy { it.id } }
    if (membershipSaga != null && dto != null) SeriesMembershipDialog(vm, membershipSaga!!, dto, selectableIssues,
        onDismiss = { membershipSaga = null })
    val title = dto?.series?.validTitle() ?: saved?.title.displaySeriesTitle(strings)
    val cover = saved?.image ?: dto?.image ?: remoteIssues.firstOrNull()?.image
    val state = rememberLazyListState()
    var jump by remember(id) { mutableIntStateOf(0) }
    var alignEnd by remember(id) { mutableStateOf(false) }
    var highlighted by remember(id) { mutableStateOf<String?>(null) }
    val next = navigation.next
    LaunchedEffect(id, jump, next?.key, navigation.nextIndex) {
        highlighted = null
        if (jump == 0 || next == null) return@LaunchedEffect
        try {
            // The series summary is the only lazy item before the issues.
            state.animateScrollToItem(1 + navigation.nextIndex)
            highlighted = next.key
            kotlinx.coroutines.delay(1800)
        } finally {
            highlighted = null
            jump = 0
        }
    }
    Column(Modifier.fillMaxSize()) {
        SeriesShortcut(navigation, busy) { alignEnd = true; if (jump == 0) jump = 1 }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val tail = (maxHeight - 108.dp).coerceAtLeast(16.dp)
            LazyColumn(
                Modifier.fillMaxSize(), state = state, verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp,
                    bottom = if (alignEnd && next != null) tail else 16.dp)
            ) {
                item(key = "summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EditorialPanel {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (cover != null) CoverArt(cover, title, Modifier.fillMaxWidth().height(164.dp),
                                    androidx.compose.ui.layout.ContentScale.Fit)
                                Text(title, style = MaterialTheme.typography.headlineMedium)
                                val metadata = listOfNotNull(dto?.publisher?.name, dto?.yearBegan?.let { strings.getString(R.string.ui_started, it) },
                                    (dto?.volume ?: saved?.volume)?.let { "Vol. $it" }).joinToString(" · ")
                                if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.labelLarge, color = PanelPalette.muted)
                                CatalogSourceLink(id, isSeries = true)
                                dto?.desc?.let { Text(it, maxLines = 4, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                        localIssues.firstOrNull { it.status != ReadingStatus.COMPLETED }?.let { issue ->
                            OutlinedButton(onClick = { onSavedIssue(issue.id) }) {
                                Text(strings.getString(R.string.ui_continue_issue, issue.number))
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (dto != null && saved?.inLibrary != true) Button(onClick = { vm.saveSeries(dto) }) { Text(strings.getString(R.string.ui_add_series_to_library)) }
                            if (saved?.inLibrary == true) AddToFoldersButton(vm, FolderTarget(vm.universe, FolderKind.SERIES, saved.id))
                            if (saved?.inLibrary == true) OutlinedButton(onClick = { vm.removeSeries(saved) {} }) { Text(strings.getString(R.string.ui_remove_series), color = MaterialTheme.colorScheme.error) }
                            if (dto != null) Button(onClick = { choosingSaga = true }) { Text(strings.getString(R.string.ui_add_to_saga_97602)) }
                        }
                        SectionHeading(strings.getString(R.string.ui_issues_30ce4))
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        failure?.let { PanelNotice(it) }
                    }
                }
                items(navigation.rows, key = { it.key }) { row ->
                    val border = if (highlighted == row.key)
                        Modifier.border(3.dp, PanelPalette.accent, MaterialTheme.shapes.medium) else Modifier
                    Box(border) {
                        val issue = row.saved
                        if (issue != null) {
                            IssueCard(issue.title, issue.series, row.number, issue.image, issue.status.label(),
                                issue.isInPhysicalCollection, { vm.togglePhysical(issue) }) { onSavedIssue(issue.id) }
                        } else {
                            val item = requireNotNull(row.catalog)
                            IssueCard(item.officialTitle().displayIssueTitle(strings), item.series?.name.orEmpty(),
                                row.number, item.image, strings.getString(R.string.ui_browse_issue),
                                item.id in physicalKeys || item.links.keys().any(physicalKeys::contains),
                                { vm.togglePhysical(item) }) { onIssue(item.id) }
                        }
                    }
                }
                if (hasNext) item { TextButton(onClick = vm::loadMoreIssues) { Text(strings.getString(R.string.ui_load_more_issues)) } }
                if (navigation.rows.isEmpty() && !busy) item { PanelNotice(strings.getString(R.string.ui_no_issues_available_yet)) }
            }
        }
    }
}

@Composable private fun SeriesShortcut(nav: SeriesNavigation, busy: Boolean, onJump: () -> Unit) {
    Surface(color = PanelPalette.surface, shadowElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(R.string.series_last_read to nav.last, R.string.series_next_unread to nav.next).forEach { (label, row) ->
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = PanelPalette.muted)
                        Text(row?.label ?: "—", style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val total = nav.total
                if (total != null) {
                    PanelProgress(nav.completed.toFloat() / total, Modifier.weight(1f))
                    Text("${nav.completed} / $total", style = MaterialTheme.typography.labelMedium)
                } else Text(stringResource(R.string.ui_issues_completed_total_unknown, nav.completed),
                    style = MaterialTheme.typography.labelMedium)
            }
            if (nav.finished) Text(stringResource(R.string.series_completed),
                style = MaterialTheme.typography.titleMedium, color = PanelPalette.success)
            else Button(onClick = onJump, enabled = nav.next != null && !busy,
                modifier = Modifier.fillMaxWidth(), colors = panelActionColors()) {
                Text(stringResource(R.string.series_go_next_unread))
            }
        }
    }
}

@Composable private fun SeriesMembershipDialog(vm: PanelViewModel, sagaId: String, series: CatalogSeries, loaded: List<CatalogIssue>, onDismiss: () -> Unit) {
    val strings = LocalContext.current.resources
    var mode by remember(sagaId, series.id) { mutableStateOf(MembershipMode.ALL) }
    val selected = remember(sagaId, series.id) { mutableStateListOf<Int>() }
    var rangeStart by remember(sagaId, series.id) { mutableStateOf("") }
    var rangeEnd by remember(sagaId, series.id) { mutableStateOf("") }
    val progress by vm.importProgress.collectAsStateWithLifecycle()
    AlertDialog(onDismissRequest = { if (progress == null) onDismiss() }, title = { Text(strings.getString(R.string.ui_add_to_saga, series.series ?: "series")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(mode == MembershipMode.ALL, onClick = { mode = MembershipMode.ALL }); Text(strings.getString(R.string.ui_all_available_issues)) }
            Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(mode == MembershipMode.SELECTED, onClick = { mode = MembershipMode.SELECTED }); Text(strings.getString(R.string.ui_select_specific_issues)) }
            Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(mode == MembershipMode.RANGE, onClick = { mode = MembershipMode.RANGE }); Text(strings.getString(R.string.ui_numeric_issue_range)) }
            if (mode == MembershipMode.SELECTED) {
                Text(strings.getString(R.string.ui_load_more_pages_on_the_series_screen_to_select_beyond_this_p), style = MaterialTheme.typography.bodySmall)
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    loaded.forEach { issue -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(issue.id in selected, onCheckedChange = { checked -> if (checked) selected.add(issue.id) else selected.remove(issue.id) })
                        Text(issue.officialTitle().displayIssueTitle(strings))
                    } }
                }
            }
            if (mode == MembershipMode.RANGE) {
                Text(strings.getString(R.string.ui_loads_all_series_pages_then_includes_numeric_issue_numbers_i), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(rangeStart, { rangeStart = it }, label = { Text(strings.getString(R.string.ui_from)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(rangeEnd, { rangeEnd = it }, label = { Text(strings.getString(R.string.ui_to)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
            }
            progress?.let { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
    }, confirmButton = {
        if (progress == null) TextButton(onClick = { vm.addSeriesToSaga(sagaId, series, mode,
            loaded.filter { it.id in selected }, rangeStart.toIntOrNull(), rangeEnd.toIntOrNull(), onDismiss) },
            enabled = mode == MembershipMode.ALL || (mode == MembershipMode.SELECTED && selected.isNotEmpty()) ||
                (mode == MembershipMode.RANGE && rangeStart.toIntOrNull() != null && rangeEnd.toIntOrNull() != null && rangeStart.toInt() <= rangeEnd.toInt())) { Text(strings.getString(R.string.ui_save_membership)) }
        else TextButton(onClick = vm::cancelImport) { Text(strings.getString(R.string.ui_cancel_import)) }
    }, dismissButton = { if (progress == null) TextButton(onClick = onDismiss) { Text(strings.getString(R.string.ui_close)) } })
}

@Composable internal fun SagasScreen(vm: PanelViewModel, onCreate: () -> Unit, onSaga: (String) -> Unit, onSettings: () -> Unit) {
    val strings = LocalContext.current.resources
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val entries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val issues by vm.issues.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PanelHeader(strings.getString(R.string.ui_my_sagas), strings.getString(R.string.ui_sagas_cc003, sagas.size), onSettings)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = onCreate, colors = panelActionColors()) { Text(strings.getString(R.string.ui_new_saga)) }
        }
        if (sagas.isEmpty()) PanelNotice(strings.getString(R.string.ui_create_a_saga_to_build_your_own_reading_journey), Modifier.padding(top = 12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 20.dp)) {
            items(sagas, key = { it.id }) { saga ->
                val progress = sagaProgress(entries.filter { it.sagaId == saga.id }, tracked, issues)
                val sagaEntries = entries.filter { it.sagaId == saga.id }
                Card(onClick = { onSaga(saga.id) }, shape = PanelShape.feature, colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), border = BorderStroke(1.dp, PanelPalette.border)) {
                    Box(Modifier.fillMaxWidth().heightIn(min = if (saga == sagas.firstOrNull()) 280.dp else 235.dp)) {
                        CoverArt(saga.cover, saga.name, Modifier.matchParentSize(), androidx.compose.ui.layout.ContentScale.Crop)
                        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                            0f to Color.Transparent, .30f to Color.Transparent, .47f to PanelPalette.scrim, 1f to PanelPalette.surface)))
                        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Spacer(Modifier.height(58.dp))
                            Column(Modifier.fillMaxWidth().background(PanelPalette.scrim, PanelShape.control).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(saga.name, style = MaterialTheme.typography.headlineSmall, color = PanelPalette.ink)
                                Text(strings.getString(R.string.ui_series_individual_issues, sagaEntries.count { it.type == SagaEntryType.SERIES }, sagaEntries.count { it.type == SagaEntryType.ISSUE }), color = PanelPalette.muted)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(strings.getString(R.string.ui_completed_68c27, progress.percent), style = MaterialTheme.typography.labelLarge,
                                        color = if (progress.percent == 100) PanelPalette.success else PanelPalette.ink)
                                    Text(strings.getString(R.string.ui_of_read, progress.completed, progress.total), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                                }
                                PanelProgress(progress.percent / 100f, Modifier.fillMaxWidth())
                            }
                            if (saga == sagas.firstOrNull() && progress.nextIssueId != null) Button(onClick = { onSaga(saga.id) },
                                colors = panelActionColors()) { Text(strings.getString(R.string.ui_continue_reading_a6378)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun SagaEditScreen(vm: PanelViewModel, sagaId: String?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val strings = LocalContext.current.resources
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val saga = sagas.find { it.id == sagaId }
    var name by remember(sagaId, saga?.name) { mutableStateOf(saga?.name.orEmpty()) }
    var description by remember(sagaId, saga?.description) { mutableStateOf(saga?.description.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && saga != null) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(strings.getString(R.string.ui_delete_saga)) }, text = { Text(strings.getString(R.string.ui_library_entries_reading_history_and_ratings_will_stay_intact)) },
        confirmButton = { TextButton(onClick = { vm.deleteSaga(saga, onBack); confirmDelete = false }) { Text(strings.getString(R.string.ui_delete_saga_e73d1)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(strings.getString(R.string.ui_cancel)) } })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (sagaId == null) strings.getString(R.string.ui_create_saga) else strings.getString(R.string.ui_edit_saga), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(name, { name = it }, label = { Text(strings.getString(R.string.ui_saga_name)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it }, label = { Text(strings.getString(R.string.ui_description)) }, modifier = Modifier.fillMaxWidth(), minLines = 3)
        Button(onClick = { if (saga == null) vm.createSaga(name, description, onSaved) else vm.renameSaga(saga, name, description) { onSaved(saga.id) } }, enabled = name.isNotBlank()) { Text(strings.getString(R.string.ui_save_saga)) }
        if (saga != null) TextButton(onClick = { confirmDelete = true }) { Text(strings.getString(R.string.ui_delete_saga_e73d1)) }
    }
}

@Composable internal fun SagaAddScreen(vm: PanelViewModel, sagaId: String, onSearch: () -> Unit, onSeries: (Int) -> Unit, onDone: () -> Unit) {
    val strings = LocalContext.current.resources
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    val issues by vm.issues.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(strings.getString(R.string.ui_add_content), style = MaterialTheme.typography.headlineMedium)
        Button(onClick = onSearch) { Text(strings.getString(R.string.ui_search_metron)) }
        Text(strings.getString(R.string.ui_saved_content), style = MaterialTheme.typography.titleLarge)
        if (series.none { it.inLibrary } && issues.none { it.inLibrary }) Text(strings.getString(R.string.ui_your_library_is_empty_search_metron_or_add_a_comic_manually))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(series.filter { it.inLibrary }, key = { "series-${it.id}" }) { item ->
                IssueCard(item.title, item.publisher.orEmpty(), item.year?.toString().orEmpty(), item.image, strings.getString(R.string.ui_choose_series_issues)) { onSeries(item.metronId) }
            }
            items(issues.filter { it.inLibrary }, key = { "issue-${it.id}" }) { item ->
                Card(shape = PanelShape.control) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.title, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.addIssueToSaga(sagaId, item, onDone) }) { Text(strings.getString(R.string.ui_add)) }
                    }
                }
            }
        }
    }
}

@Composable internal fun LegacySagaDetailScreen(
    vm: PanelViewModel, sagaId: String, onAdd: () -> Unit, onEdit: () -> Unit,
    onIssue: (String) -> Unit, onSeries: (Int) -> Unit
) {
    val strings = LocalContext.current.resources
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val allEntries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val issues by vm.issues.collectAsStateWithLifecycle()
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    val saga = sagas.find { it.id == sagaId }
    LaunchedEffect(sagaId) { vm.openSaga(sagaId) }
    val entries = allEntries.filter { it.sagaId == sagaId }.sortedBy { it.position }
    val progress = sagaProgress(entries, tracked, issues)
    val expanded = remember(sagaId) { mutableStateMapOf<String, Boolean>() }
    if (saga == null) { Text(strings.getString(R.string.ui_loading_saga)); return }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        saga.cover?.let { AsyncImage(it, strings.getString(R.string.ui_saga_cover), Modifier.height(140.dp).fillMaxWidth()) }
        Text(saga.name, style = MaterialTheme.typography.headlineMedium)
        if (saga.description.isNotBlank()) Text(saga.description)
        Text(strings.getString(R.string.ui_reading_progress_issues, progress.percent, progress.completed, progress.total))
        LinearProgressIndicator(progress = { progress.percent / 100f }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAdd) { Text(strings.getString(R.string.ui_add_content)) }
            OutlinedButton(onClick = onEdit) { Text(strings.getString(R.string.ui_edit_saga)) }
        }
        if (progress.total == 0) Text(strings.getString(R.string.ui_no_tracked_issues_yet_add_a_series_or_issue_to_begin))
        progress.nextIssueId?.let { id ->
            val next = issues.find { it.id == id }
            TextButton(onClick = { onIssue(id) }) { Text(strings.getString(R.string.ui_continue, next?.title ?: strings.getString(R.string.ui_next_issue))) }
        }
        Text(strings.getString(R.string.ui_reading_list), style = MaterialTheme.typography.titleLarge)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(entries, key = { it.id }) { entry ->
                val item = entry.issueId?.let { id -> issues.find { it.id == id } }
                val parent = entry.seriesId?.let { id -> series.find { it.id == id } }
                val members = tracked.filter { it.entryId == entry.id }.sortedBy { it.position }
                val memberIssues = members.mapNotNull { member -> issues.find { it.id == member.issueId } }
                val status = if (entry.type == SagaEntryType.ISSUE) item?.status?.label().orEmpty()
                    else if (members.isEmpty()) strings.getString(R.string.ui_no_issues_selected_644e2)
                    else if (memberIssues.size == members.size && memberIssues.all { it.status == ReadingStatus.COMPLETED }) strings.getString(R.string.ui_completed)
                    else if (memberIssues.any { it.status != ReadingStatus.WANT_TO_READ }) strings.getString(R.string.ui_in_progress) else strings.getString(R.string.ui_not_started)
                Card(shape = PanelShape.card) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${entry.position + 1}. ${parent?.title ?: item?.title ?: strings.getString(R.string.ui_unavailable_entry)}", style = MaterialTheme.typography.titleMedium)
                        Text(status, color = MaterialTheme.colorScheme.primary)
                        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { vm.moveSagaEntry(entry, -1) }, enabled = entry.position > 0) { Text(strings.getString(R.string.ui_move)) }
                            TextButton(onClick = { vm.moveSagaEntry(entry, 1) }, enabled = entry.position < entries.lastIndex) { Text(strings.getString(R.string.ui_move_99bf0)) }
                            TextButton(onClick = { vm.removeSagaEntry(entry) }) { Text(strings.getString(R.string.ui_remove)) }
                        }
                        val cover = parent?.image ?: item?.image
                        if (cover != null) TextButton(onClick = { vm.setSagaCover(saga, cover) }) { Text(strings.getString(R.string.ui_use_as_saga_cover_995c9)) }
                        if (entry.type == SagaEntryType.ISSUE && item != null) {
                            TextButton(onClick = { onIssue(item.id) }) { Text(strings.getString(R.string.ui_open_issue)) }
                            if (item.status != ReadingStatus.COMPLETED) TextButton(onClick = { vm.setStatus(item, ReadingStatus.COMPLETED) }) { Text(strings.getString(R.string.ui_mark_completed)) }
                        }
                        if (entry.type == SagaEntryType.SERIES) {
                            parent?.let { TextButton(onClick = { onSeries(it.metronId) }) { Text(strings.getString(R.string.ui_edit_selected_issues_238b1)) } }
                            TextButton(onClick = { expanded[entry.id] = expanded[entry.id] != true }) { Text(if (expanded[entry.id] == true) strings.getString(R.string.ui_collapse_issues) else strings.getString(R.string.ui_expand_issues_61c9f, members.size)) }
                            if (expanded[entry.id] == true) members.forEachIndexed { index, member ->
                                val issue = issues.find { it.id == member.issueId }
                                if (issue != null) Column(Modifier.padding(start = 12.dp)) {
                                    Text(issue.title)
                                    Text(issue.status.label(), color = MaterialTheme.colorScheme.primary)
                                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                                        TextButton(onClick = { onIssue(issue.id) }) { Text(strings.getString(R.string.ui_open)) }
                                        if (issue.status != ReadingStatus.COMPLETED) TextButton(onClick = { vm.setStatus(issue, ReadingStatus.COMPLETED) }) { Text(strings.getString(R.string.ui_complete)) }
                                        TextButton(onClick = { vm.moveTracked(member, -1) }, enabled = index > 0) { Text("â†‘") }
                                        TextButton(onClick = { vm.moveTracked(member, 1) }, enabled = index < members.lastIndex) { Text("â†“") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun CatalogSourceLink(key: Int, isSeries: Boolean, showLabel: Boolean = true) {
    val provider = ComicProvider.fromKey(key) ?: return
    val uri = LocalUriHandler.current
    val id = provider.externalId(key)
    val address = when (provider) {
        ComicProvider.METRON -> provider.website()
        ComicProvider.GCD -> "https://www.comics.org/${if (isSeries) "series" else "issue"}/$id/"
        ComicProvider.COMIC_VINE -> if (isSeries) "https://comicvine.gamespot.com/volume/4050-$id/"
            else "https://comicvine.gamespot.com/issue/4000-$id/"
    }
    if (showLabel) Text(stringResource(R.string.provider_source, provider.label), color = PanelPalette.muted,
        style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { uri.openUri(address) }) {
        Text(stringResource(if (provider == ComicProvider.METRON) R.string.provider_site else R.string.provider_record_link))
    }
}
