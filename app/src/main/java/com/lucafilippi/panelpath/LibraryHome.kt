@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*

internal data class LibraryOptions(
    val tab: Int = 0, val physical: Boolean = false, val folderId: String? = null,
    val status: LibraryFilter = LibraryFilter.ALL, val sort: LibrarySort = LibrarySort.TITLE_ASC
) {
    val showsSeries get() = !physical && tab <= 1
}

private val views = listOf(R.string.ui_all, R.string.ui_series, R.string.ui_issues_30ce4, R.string.ui_completed)

@Composable internal fun LibraryToolbar(
    summary: String, queued: Int, options: LibraryOptions, folders: List<LibraryFolder>,
    change: (LibraryOptions) -> Unit, query: String, search: (String) -> Unit,
    onHistory: () -> Unit, onQueue: () -> Unit, onSelect: (() -> Unit)?
) {
    val strings = LocalContext.current.resources
    var menu by remember { mutableStateOf(false) }
    var filters by remember { mutableStateOf(false) }
    var requestFocus by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val folder = folders.find { it.id == options.folderId }
    val byStatus = options.showsSeries && options.status != LibraryFilter.ALL
    val bySort = options.showsSeries && options.sort != LibrarySort.TITLE_ASC
    val filtered = options.physical || options.tab != 0 || folder != null || byStatus || bySort
    if (filters) LibraryFilters(options, folders, { filters = false }) {
        change(it)
        filters = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(strings.getString(R.string.ui_my_library), style = MaterialTheme.typography.titleLarge, color = PanelPalette.ink)
                Text(summary, color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { searching = !searching; requestFocus = searching; if (!searching) search("") }) {
                Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search,
                    strings.getString(if (searching) R.string.ui_clear_search else R.string.library_search), tint = PanelPalette.ink)
            }
            IconButton(onClick = { filters = true }) {
                Icon(Icons.Outlined.Tune, strings.getString(R.string.library_filters),
                    tint = if (filtered) PanelPalette.accent else PanelPalette.ink)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreVert, strings.getString(R.string.library_options), tint = PanelPalette.ink)
                }
                DropdownMenu(menu, { menu = false }, containerColor = PanelPalette.raised) {
                    DropdownMenuItem(text = { Text(strings.getString(R.string.ui_reading_history)) },
                        leadingIcon = { Icon(Icons.Outlined.History, null) },
                        onClick = { menu = false; onHistory() })
                    DropdownMenuItem(text = { Text(strings.getString(R.string.ui_reading_queue_36266, queued)) },
                        leadingIcon = { Icon(Icons.Outlined.Queue, null) },
                        onClick = { menu = false; onQueue() })
                    if (onSelect != null) DropdownMenuItem(text = { Text(strings.getString(R.string.folder_pick)) },
                        leadingIcon = { Icon(Icons.Outlined.CheckBox, null) },
                        onClick = { menu = false; onSelect() })
                }
            }
        }
        if (searching) {
            val focus = remember { FocusRequester() }
            OutlinedTextField(query, search, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(strings.getString(R.string.library_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { search("") }) {
                        Icon(Icons.Outlined.Close, strings.getString(R.string.ui_clear))
                    }
                }, singleLine = true, shape = PanelShape.control, colors = panelSearchColors())
            if (requestFocus) LaunchedEffect(Unit) { focus.requestFocus(); requestFocus = false }
        }
        if (filtered) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (options.physical) ActiveFilter(strings.getString(R.string.physical_collection)) {
                change(options.copy(physical = false))
            } else if (options.tab != 0) ActiveFilter(strings.getString(views[options.tab])) {
                change(options.copy(tab = 0))
            }
            if (folder != null) ActiveFilter(folder.name) { change(options.copy(folderId = null)) }
            if (byStatus) ActiveFilter(options.status.displayName(strings)) { change(options.copy(status = LibraryFilter.ALL)) }
            if (bySort) ActiveFilter(options.sort.displayName(strings)) { change(options.copy(sort = LibrarySort.TITLE_ASC)) }
        }
    }
}

@Composable private fun ActiveFilter(label: String, clear: () -> Unit) {
    val strings = LocalContext.current.resources
    InputChip(selected = true, onClick = clear, shape = PanelShape.control,
        label = { Text(label, Modifier.widthIn(max = 190.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { Icon(Icons.Outlined.Close, strings.getString(R.string.library_remove, label), Modifier.size(16.dp)) })
}

@Composable private fun LibraryFilters(
    initial: LibraryOptions, folders: List<LibraryFolder>, dismiss: () -> Unit, apply: (LibraryOptions) -> Unit
) {
    val strings = LocalContext.current.resources
    var draft by remember { mutableStateOf(initial) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PanelPalette.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(strings.getString(R.string.library_filters), style = MaterialTheme.typography.headlineSmall)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.getString(R.string.library_show), style = MaterialTheme.typography.titleSmall, color = PanelPalette.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    views.forEachIndexed { index, label ->
                        FilterChip(!draft.physical && draft.tab == index,
                            onClick = { draft = draft.copy(tab = index, physical = false) },
                            label = { Text(strings.getString(label)) })
                    }
                    FilterChip(draft.physical, onClick = { draft = draft.copy(physical = !draft.physical) },
                        leadingIcon = { CollectionIcon(draft.physical) },
                        label = { Text(strings.getString(R.string.physical_collection)) })
                }
                if (folders.isNotEmpty()) AnalyticsChoice(strings.getString(R.string.folder_filter),
                    folders.find { it.id == draft.folderId }, listOf(null) + folders,
                    { it?.name ?: strings.getString(R.string.folder_any) }) { draft = draft.copy(folderId = it?.id) }
                if (draft.showsSeries) {
                    HorizontalDivider(color = PanelPalette.border)
                    Text(strings.getString(R.string.library_series_status), style = MaterialTheme.typography.titleSmall, color = PanelPalette.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LibraryFilter.entries.forEach { status ->
                            FilterChip(draft.status == status, onClick = { draft = draft.copy(status = status) },
                                label = { Text(status.displayName(strings)) })
                        }
                    }
                    AnalyticsChoice(strings.getString(R.string.library_sort), draft.sort, LibrarySort.entries,
                        { it.displayName(strings) }) { draft = draft.copy(sort = it) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { draft = LibraryOptions() }, modifier = Modifier.weight(1f)) {
                    Text(strings.getString(R.string.ui_clear_filters))
                }
                Button(onClick = { apply(draft) }, Modifier.weight(1f), shape = PanelShape.control,
                    colors = panelActionColors()) { Text(strings.getString(R.string.library_apply)) }
            }
        }
    }
}

@Composable internal fun ContinueShelf(
    rows: List<SeriesReadingProgress>, saga: Saga?, progress: SagaProgress?,
    onIssue: (String) -> Unit, onSaga: (String) -> Unit
) {
    val strings = LocalContext.current.resources
    val next = progress?.nextIssueId
    val hasSaga = saga != null && next != null
    val count = minOf(4, rows.size) + if (hasSaga) 1 else 0
    if (count == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(strings.getString(R.string.ui_continue_reading), style = MaterialTheme.typography.titleSmall,
            color = PanelPalette.muted)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = if (count == 1) maxWidth.coerceAtMost(440.dp)
                else (maxWidth - 30.dp).coerceIn(minOf(268.dp, maxWidth), 340.dp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(rows.take(4), key = { it.series.id }) { row ->
                    val issue = row.nextIssue ?: return@items
                    ResumeCard(Modifier.width(width), row.series.image, row.series.title,
                        strings.getString(R.string.ui_next, issue.number.ifBlank { "?" }),
                        strings.getString(R.string.ui_of_issues_read, row.completed, row.series.issueCount ?: "?"),
                        row.series.issueCount?.takeIf { it > 0 }?.let { row.completed.toFloat() / it },
                        open = { onIssue(issue.id) })
                }
                if (saga != null && progress != null && next != null) item {
                    ResumeCard(Modifier.width(width), saga.cover, saga.name, strings.getString(R.string.ui_saga),
                        strings.getString(R.string.ui_of_issues, progress.completed, progress.total), progress.percent / 100f,
                        open = { onSaga(saga.id) }, resume = { onIssue(next) })
                }
            }
        }
    }
}

@Composable private fun ResumeCard(
    modifier: Modifier, image: String?, title: String, subtitle: String, detail: String, fraction: Float?,
    open: () -> Unit, resume: (() -> Unit)? = null
) {
    val strings = LocalContext.current.resources
    Card(onClick = open, modifier = modifier, shape = PanelShape.card,
        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(PanelPalette.editorial, PanelPalette.surface)))
            .padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverArt(image, title, Modifier.size(58.dp, 86.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = PanelPalette.accent)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
                if (fraction != null) PanelProgress(fraction, Modifier.fillMaxWidth(), PanelPalette.accent)
            }
            if (resume == null) Icon(Icons.Outlined.ChevronRight, null, tint = PanelPalette.accent)
            else FilledTonalIconButton(onClick = resume) {
                Icon(Icons.Outlined.PlayArrow, strings.getString(R.string.ui_continue_2e026), tint = PanelPalette.accent)
            }
        }
    }
}

// A printed spine and halftone corners keep manual entries recognizable without a cover download.
@Composable internal fun LibraryCover(url: String?, title: String) {
    val frame = Modifier.fillMaxWidth().aspectRatio(.68f)
    if (!url.isNullOrBlank()) {
        CoverArt(url, title, frame)
        return
    }
    val palette = PanelPalette
    Box(frame.clip(PanelShape.cover).background(Brush.linearGradient(listOf(palette.editorial, palette.raised, palette.background))),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val step = 7.dp.toPx()
            val columns = (size.width / step).toInt()
            val rows = (size.height / step).toInt()
            for (x in 0..columns) {
                val strength = x.toFloat() / columns.coerceAtLeast(1)
                for (y in 0..(rows * .3f * strength).toInt()) {
                    val radius = (strength - y / (rows.coerceAtLeast(1) * .3f)) * 2.dp.toPx()
                    if (radius < .5f) continue
                    val point = Offset(x * step, y * step)
                    drawCircle(palette.accent.copy(alpha = .38f), radius, point)
                    drawCircle(palette.accent.copy(alpha = .18f), radius, Offset(size.width, size.height) - point)
                }
            }
            val spine = 8.dp.toPx()
            drawLine(palette.background.copy(alpha = .45f), Offset(spine, 0f), Offset(spine, size.height), 2.dp.toPx())
        }
        val label = title.trim().take(1).uppercase()
        if (label.isBlank()) Icon(Icons.Outlined.Book, null, tint = palette.accent)
        else Text(label, color = palette.accent, fontSize = 52.sp, fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic, maxLines = 1)
    }
}
