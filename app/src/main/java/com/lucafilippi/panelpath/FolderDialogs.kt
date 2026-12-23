package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.triStateToggleable

@Composable internal fun FolderNameDialog(vm: PanelViewModel, folders: List<LibraryFolder>,
    current: LibraryFolder? = null, dismiss: () -> Unit, saved: (LibraryFolder) -> Unit) {
    val strings = LocalContext.current.resources
    var name by rememberSaveable(current?.id) { mutableStateOf(current?.name.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val error = when (folderNameError(name, folders, current?.id)) {
        FolderNameError.EMPTY -> R.string.folder_invalid
        FolderNameError.LONG -> R.string.folder_long
        FolderNameError.DUPLICATE -> R.string.folder_duplicate
        null -> if (failed) R.string.folder_error else null
    }
    AlertDialog(onDismissRequest = { if (!saving) dismiss() },
        icon = { Icon(Icons.Outlined.CreateNewFolder, null, tint = PanelPalette.accent) },
        title = { Text(strings.getString(if (current == null) R.string.folder_create else R.string.folder_rename)) },
        text = {
            OutlinedTextField(name, { name = it; failed = false }, singleLine = true, enabled = !saving,
                modifier = Modifier.fillMaxWidth(), shape = PanelShape.control,
                label = { Text(strings.getString(R.string.folder_name)) },
                isError = error != null && name.isNotEmpty(), supportingText = {
                    if (error != null && name.isNotEmpty()) Text(strings.getString(error))
                    else Text("${name.codePointCount(0, name.length)} / 60")
                })
        },
        confirmButton = {
            Button(enabled = error == null && !saving, colors = panelActionColors(), shape = PanelShape.control, onClick = {
                saving = true
                vm.folderAction(if (current == null) R.string.folder_created else R.string.folder_renamed) {
                    try {
                        saved(vm.folderStore.saveName(name, current?.id))
                    } catch (error: Exception) {
                        failed = true
                        throw error
                    } finally { saving = false }
                }
            }) { Text(strings.getString(if (current == null) R.string.folder_confirm else R.string.ui_save)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = dismiss) { Text(strings.getString(R.string.ui_cancel)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FolderSheet(vm: PanelViewModel, targets: Set<FolderTarget>, close: () -> Unit,
    onSaved: () -> Unit = {}) {
    val index by vm.folderIndex.collectAsStateWithLifecycle()
    val strings = LocalContext.current.resources
    val locale = strings.configuration.locales[0]
    val folders = remember(index, locale) { index?.folders?.alphabetical(locale).orEmpty() }
    val counts = remember(index, targets) { index?.counts(targets).orEmpty() }
    var creating by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val changes = remember(targets) { mutableStateMapOf<String, Boolean>() }
    if (creating) FolderNameDialog(vm, folders, dismiss = { creating = false }) {
        changes[it.id] = true
        creating = false
    }
    ModalBottomSheet(onDismissRequest = { if (!saving) close() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PanelPalette.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(strings.getString(R.string.folder_add), style = MaterialTheme.typography.headlineSmall)
            Text(if (targets.size > 1) strings.getString(R.string.folder_partial) else strings.getString(R.string.folder_choices),
                color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(folders, key = { it.id }) { folder ->
                    val count = counts[folder.id] ?: 0
                    val state = when (changes[folder.id]) {
                        true -> ToggleableState.On
                        false -> ToggleableState.Off
                        null -> when (count) {
                            0 -> ToggleableState.Off
                            targets.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }
                    }
                    Row(Modifier.fillMaxWidth().triStateToggleable(state, enabled = !saving, role = Role.Checkbox) {
                        // A third tap on a mixed folder restores its original partial membership.
                        if (state == ToggleableState.Off && count in 1 until targets.size) changes.remove(folder.id)
                        else changes[folder.id] = state != ToggleableState.On
                    }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        TriStateCheckbox(state, onClick = null)
                        Text(folder.name, Modifier.weight(1f).padding(start = 12.dp))
                    }
                }
            }
            TextButton(enabled = !saving && index != null, onClick = { creating = true }) {
                Text(strings.getString(R.string.folder_choose))
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = !saving, onClick = close) { Text(strings.getString(R.string.ui_cancel)) }
                Button(enabled = !saving && index != null && targets.isNotEmpty(),
                    colors = panelActionColors(), shape = PanelShape.control, onClick = {
                    saving = true
                    val pending = changes.toMap()
                    vm.folderAction(R.string.folder_updated) {
                        try {
                            vm.folderStore.change(targets, pending)
                            onSaved()
                            close()
                        } finally { saving = false }
                    }
                }) { Text(strings.getString(R.string.ui_save)) }
            }
        }
    }
}

@Composable internal fun AddToFoldersButton(vm: PanelViewModel, target: FolderTarget) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, shape = PanelShape.control) {
        Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.folder_add))
    }
    if (show) FolderSheet(vm, setOf(target), { show = false })
}

@Composable internal fun FolderSelectionBar(vm: PanelViewModel, selected: Set<FolderTarget>, visible: List<FolderTarget>,
    change: (Set<FolderTarget>) -> Unit, currentId: String? = null, adding: Boolean = false,
    extra: @Composable RowScope.() -> Unit = {}) {
    var sheet by remember { mutableStateOf(false) }
    if (sheet) FolderSheet(vm, selected, { sheet = false }, { change(emptySet()) })
    Column {
        Text(pluralStringResource(R.plurals.folder_selected, selected.size, selected.size),
            fontWeight = FontWeight.Bold, color = PanelPalette.accent)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!adding) {
                FilledTonalButton(enabled = selected.isNotEmpty(), onClick = { sheet = true }) {
                    Text(stringResource(R.string.folder_add))
                }
                if (currentId != null) TextButton(enabled = selected.isNotEmpty(), onClick = {
                    vm.folderAction(R.string.folder_removed) {
                        vm.folderStore.change(selected, mapOf(currentId to false))
                        change(emptySet())
                    }
                }) { Text(stringResource(R.string.folder_remove)) }
            }
            TextButton(onClick = { change(selected + visible) }) { Text(stringResource(R.string.folder_select_all)) }
            TextButton(onClick = { change(emptySet()) }) { Text(stringResource(R.string.folder_clear)) }
            extra()
        }
    }
}
