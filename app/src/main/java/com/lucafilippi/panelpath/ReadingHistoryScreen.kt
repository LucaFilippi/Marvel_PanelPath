package com.lucafilippi.panelpath

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable internal fun ReadingHistoryScreen(vm: PanelViewModel, onIssue: (String) -> Unit, onSettings: () -> Unit) {
    ReadingAnalyticsScreen(vm, onIssue, onSettings, initialTab = 1)
}

@Composable internal fun IssueQuickActions(vm: PanelViewModel, issue: SavedIssue, onIssue: (String) -> Unit,
    folders: () -> Unit, select: () -> Unit) {
    val strings = LocalContext.current.resources
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Outlined.MoreVert, strings.getString(R.string.ui_issue_actions), tint = PanelPalette.muted)
        }
        DropdownMenu(menu, { menu = false }, containerColor = PanelPalette.raised) {
            DropdownMenuItem(
                text = { Text(strings.getString(R.string.in_collection),
                    color = if (issue.isInPhysicalCollection) PanelPalette.accent else PanelPalette.ink) },
                leadingIcon = { CollectionIcon(issue.isInPhysicalCollection) },
                modifier = Modifier.semantics { selected = issue.isInPhysicalCollection },
                onClick = { menu = false; vm.togglePhysical(issue) }
            )
            if (issue.inLibrary) DropdownMenuItem(text = { Text(strings.getString(R.string.folder_add)) },
                onClick = { menu = false; folders() })
            if (issue.inLibrary) DropdownMenuItem(text = { Text(strings.getString(R.string.folder_pick)) },
                onClick = { menu = false; select() })
            DropdownMenuItem(text = { Text(if (issue.status == ReadingStatus.COMPLETED) strings.getString(R.string.ui_mark_unread) else strings.getString(R.string.ui_mark_read)) }, onClick = { menu = false; vm.setStatus(issue, if (issue.status == ReadingStatus.COMPLETED) ReadingStatus.WANT_TO_READ else ReadingStatus.COMPLETED) })
            DropdownMenuItem(text = { Text(if (issue.queued) strings.getString(R.string.ui_remove_from_queue) else strings.getString(R.string.ui_add_to_queue)) }, enabled = issue.queued || issue.status != ReadingStatus.COMPLETED, onClick = { menu = false; if (issue.queued) vm.unqueueIssue(issue) else vm.queueIssue(issue) })
            DropdownMenuItem(text = { Text(strings.getString(R.string.ui_open_details)) }, onClick = { menu = false; onIssue(issue.id) })
        }
    }
}
