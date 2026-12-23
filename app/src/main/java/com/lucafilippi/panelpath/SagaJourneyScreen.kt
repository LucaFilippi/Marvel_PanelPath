package com.lucafilippi.panelpath

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*

@Composable internal fun SagaDetailScreen(
    vm: PanelViewModel, sagaId: String, onAdd: () -> Unit, onEdit: () -> Unit,
    onIssue: (String) -> Unit, onSeries: (Int) -> Unit, onDeleted: () -> Unit
) {
    val strings = LocalContext.current.resources
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val allEntries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val issues by vm.issues.collectAsStateWithLifecycle()
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    val saga = sagas.find { it.id == sagaId }
    val entries = remember(allEntries, sagaId) { allEntries.filter { it.sagaId == sagaId }.sortedBy { it.position } }
    val issueById = remember(issues) { issues.associateBy { it.id } }
    val seriesById = remember(series) { series.associateBy { it.id } }
    val trackedByEntry = remember(tracked) { tracked.groupBy { it.entryId }.mapValues { it.value.sortedBy { row -> row.position } } }
    val progress = remember(entries, tracked, issues) { sagaProgress(entries, tracked, issues) }
    val expanded = remember(sagaId) { mutableStateMapOf<String, Boolean>() }
    var menu by remember { mutableStateOf(false) }
    var chooseCover by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(sagaId) { vm.openSaga(sagaId) }
    if (saga == null) { PanelLoading(strings.getString(R.string.ui_loading_saga)); return }
    val next = progress.nextIssueId?.let(issueById::get)
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text(strings.getString(R.string.ui_delete_saga)) },
        text = { Text(strings.getString(R.string.ui_this_removes_the_saga_and_its_reading_list_library_issues_st)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteSaga(saga, onDeleted) }) { Text(strings.getString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(strings.getString(R.string.ui_cancel)) } })
    if (chooseCover) AlertDialog(onDismissRequest = { chooseCover = false }, title = { Text(strings.getString(R.string.ui_choose_saga_cover)) },
        text = { Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            entries.forEach { entry ->
                val parent = entry.seriesId?.let(seriesById::get)
                val issue = entry.issueId?.let(issueById::get)
                val cover = parent?.image ?: issue?.image
                if (cover != null) TextButton(onClick = { vm.setSagaCover(saga, cover); chooseCover = false }) {
                    Text(parent?.title ?: issue?.title ?: strings.getString(R.string.ui_issue), maxLines = 1)
                }
            }
        } }, confirmButton = { TextButton(onClick = { chooseCover = false }) { Text(strings.getString(R.string.ui_done)) } })
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 16.dp, bottom = 22.dp)) {
        item {
            EditorialPanel {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        CoverArt(saga.cover, saga.name, Modifier.size(96.dp, 132.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(saga.name, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (saga.description.isNotBlank()) Text(saga.description, color = PanelPalette.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text(strings.getString(R.string.ui_series_issues_29547, entries.count { it.type == SagaEntryType.SERIES }, progress.total), color = PanelPalette.muted)
                            Text(strings.getString(R.string.ui_read_437df, progress.completed, progress.percent),
                                color = if (progress.percent == 100) PanelPalette.success else PanelPalette.accent,
                                style = MaterialTheme.typography.labelLarge)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, strings.getString(R.string.ui_saga_actions)) }
                            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_edit_saga)) }, onClick = { menu = false; onEdit() })
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_change_cover)) }, onClick = { menu = false; chooseCover = true })
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_add_content)) }, onClick = { menu = false; onAdd() })
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_delete_saga_e73d1)) }, onClick = { menu = false; confirmDelete = true })
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PanelProgress(progress.percent / 100f, Modifier.fillMaxWidth(),
                        tint = if (progress.percent == 100) PanelPalette.success else PanelPalette.brand)
                }
            }
        }
        item {
            Card(onClick = { next?.let { onIssue(it.id) } ?: if (progress.total == 0) onAdd() else Unit },
                colors = CardDefaults.cardColors(containerColor = PanelPalette.raised), shape = PanelShape.card) {
                Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                    val parent = next?.metronSeriesId?.let { id -> series.find { it.metronId == id } }
                    CoverArt(parent?.image ?: next?.image, next?.title ?: saga.name, Modifier.size(55.dp, 70.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(when { progress.total == 0 -> strings.getString(R.string.ui_start_your_saga); next == null -> strings.getString(R.string.ui_saga_completed); progress.completed == 0 -> strings.getString(R.string.ui_start_reading); else -> strings.getString(R.string.ui_continue_reading) }, color = PanelPalette.accent, fontWeight = FontWeight.Bold)
                        Text(next?.let { it.series.ifBlank { it.title } } ?: if (progress.total == 0) strings.getString(R.string.ui_add_a_series_or_issue) else strings.getString(R.string.ui_every_selected_issue_is_complete), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        next?.let { issue ->
                            val matching = entries.firstOrNull { entry -> trackedByEntry[entry.id]?.any { it.issueId == issue.id } == true }
                            val members = matching?.let { trackedByEntry[it.id] }.orEmpty()
                            Text(strings.getString(R.string.ui_issue_in_series, issue.number.ifBlank { "?" }, members.count { issueById[it.issueId]?.status == ReadingStatus.COMPLETED }, members.size), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (next != null) Text(strings.getString(R.string.ui_open_c6d75), color = PanelPalette.accent)
                }
            }
        }
        item { Text(strings.getString(R.string.ui_reading_list), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        items(entries, key = { it.id }) { entry ->
            val parent = entry.seriesId?.let(seriesById::get)
            val single = entry.issueId?.let(issueById::get)
            val members = trackedByEntry[entry.id].orEmpty()
            val completed = if (single != null) listOf(single).count { it.status == ReadingStatus.COMPLETED } else members.count { issueById[it.issueId]?.status == ReadingStatus.COMPLETED }
            val total = if (single != null) 1 else members.size
            var actions by remember(entry.id) { mutableStateOf(false) }
            Card(colors = CardDefaults.cardColors(containerColor = PanelPalette.surface), border = BorderStroke(1.dp, PanelPalette.border)) {
                Column {
                    Row(Modifier.fillMaxWidth().clickable { expanded[entry.id] = expanded[entry.id] != true }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CoverArt(parent?.image ?: single?.image, parent?.title ?: single?.title ?: strings.getString(R.string.ui_issue), Modifier.size(54.dp, 70.dp))
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(parent?.title?.displaySeriesTitle(strings) ?: single?.title?.displayIssueTitle(strings) ?: strings.getString(R.string.ui_unavailable_entry), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(strings.getString(R.string.ui_issues_read_baf59, parent?.year ?: single?.year ?: "", completed, total), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                            PanelProgress(if (total == 0) 0f else completed.toFloat() / total, Modifier.fillMaxWidth().padding(top = 6.dp))
                        }
                        if (total > 0 && completed == total) Text("âœ“", color = PanelPalette.success)
                        Icon(if (expanded[entry.id] == true) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, strings.getString(R.string.ui_expand_issues))
                        Box {
                            IconButton(onClick = { actions = true }) { Icon(Icons.Outlined.MoreVert, strings.getString(R.string.ui_entry_actions)) }
                            DropdownMenu(actions, onDismissRequest = { actions = false }) {
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_move_up)) }, enabled = entry.position > 0, onClick = { actions = false; vm.moveSagaEntry(entry, -1) })
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_move_down)) }, enabled = entry.position < entries.lastIndex, onClick = { actions = false; vm.moveSagaEntry(entry, 1) })
                                if (parent != null) DropdownMenuItem(text = { Text(strings.getString(R.string.ui_edit_selected_issues)) }, onClick = { actions = false; onSeries(parent.metronId) })
                                if ((parent?.image ?: single?.image) != null) DropdownMenuItem(text = { Text(strings.getString(R.string.ui_use_as_saga_cover)) }, onClick = { actions = false; vm.setSagaCover(saga, parent?.image ?: single?.image) })
                                DropdownMenuItem(text = { Text(strings.getString(R.string.ui_remove_from_saga)) }, onClick = { actions = false; vm.removeSagaEntry(entry) })
                            }
                        }
                    }
                    AnimatedVisibility(expanded[entry.id] == true) {
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            val rows = if (single != null) listOf(single) else members.mapNotNull { issueById[it.issueId] }
                            val palette = PanelPalette
                            rows.forEach { issue ->
                                val read = issue.status == ReadingStatus.COMPLETED
                                Row(Modifier.fillMaxWidth().drawBehind {
                                    val center = 7.dp.toPx()
                                    drawLine(palette.track, Offset(center, 0f), Offset(center, size.height), 1.dp.toPx())
                                    drawCircle(if (read) palette.success else palette.muted, 3.dp.toPx(),
                                        Offset(center, size.height / 2))
                                }.padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("#${issue.number.ifBlank { "?" }} ${issue.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val scores = RatingCategory.entries.mapNotNull { key ->
                                            issue.score(key)?.let { "${key.label(strings)} $it ★" }
                                        }
                                        Text((listOf(issue.status.label()) + scores).joinToString(" · "),
                                            color = if (read) PanelPalette.success else PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                    TextButton(onClick = { vm.setStatus(issue, if (issue.status == ReadingStatus.COMPLETED) ReadingStatus.WANT_TO_READ else ReadingStatus.COMPLETED) }) { Text(if (issue.status == ReadingStatus.COMPLETED) strings.getString(R.string.ui_unread) else strings.getString(R.string.ui_read_852b4)) }
                                    TextButton(onClick = { onIssue(issue.id) }) { Text(strings.getString(R.string.ui_open)) }
                                }
                            }
                            if (rows.isEmpty()) Text(strings.getString(R.string.ui_no_issues_selected), color = PanelPalette.muted)
                        }
                    }
                }
            }
        }
    }
}
