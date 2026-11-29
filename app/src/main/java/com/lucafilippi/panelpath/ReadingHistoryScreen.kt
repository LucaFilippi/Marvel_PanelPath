package com.lucafilippi.panelpath

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable internal fun ReadingHistoryScreen(vm: PanelViewModel, onIssue: (String) -> Unit, onSettings: () -> Unit) {
    ReadingAnalyticsScreen(vm, onIssue, onSettings, initialTab = 1)
}

@Composable internal fun IssueQuickActions(vm: PanelViewModel, issue: SavedIssue, onIssue: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { menu = true }) { Text("Issue actions") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(if (issue.status == ReadingStatus.COMPLETED) "Mark Unread" else "Mark Read") }, onClick = { menu = false; vm.setStatus(issue, if (issue.status == ReadingStatus.COMPLETED) ReadingStatus.WANT_TO_READ else ReadingStatus.COMPLETED) })
            DropdownMenuItem(text = { Text(if (issue.queued) "Remove from Queue" else "Add to Queue") }, enabled = issue.queued || issue.status != ReadingStatus.COMPLETED, onClick = { menu = false; if (issue.queued) vm.unqueueIssue(issue) else vm.queueIssue(issue) })
            DropdownMenuItem(text = { Text("Open Details") }, onClick = { menu = false; onIssue(issue.id) })
        }
    }
}
