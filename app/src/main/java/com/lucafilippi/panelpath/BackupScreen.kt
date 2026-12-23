package com.lucafilippi.panelpath

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

@Composable internal fun BackupScreen(vm: PanelViewModel, onBack: () -> Unit) {
    val strings = LocalContext.current.resources
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = vm.backupFiles
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var lastSuccess by remember { mutableStateOf(files.lastSuccess()) }
    var hasSafety by remember { mutableStateOf(files.hasSafetyCopy()) }
    var share by remember { mutableStateOf<Pair<File, String>?>(null) }
    var pending by remember { mutableStateOf<UniverseBackup?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }

    fun perform(fallback: String, operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                vm.initializeBackupPreferences()
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = fallback
            } finally {
                hasSafety = files.hasSafetyCopy()
                busy = false
            }
        }
    }
    fun save(kind: BackupExport, uri: android.net.Uri?) {
        if (uri == null) return
        perform(strings.getString(R.string.ui_export_failed_check_storage_and_try_again)) {
            share = files.export(kind, uri) to kind.mime
            lastSuccess = files.lastSuccess()
            message = strings.getString(R.string.ui_export_saved)
        }
    }
    val full = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.FULL.mime)) { save(BackupExport.FULL, it) }
    val marvel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.MARVEL.mime)) { save(BackupExport.MARVEL, it) }
    val dc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.DC.mime)) { save(BackupExport.DC, it) }
    val readings = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.READINGS.mime)) { save(BackupExport.READINGS, it) }
    val statistics = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.STATISTICS.mime)) { save(BackupExport.STATISTICS, it) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform(strings.getString(R.string.ui_could_not_read_a_compatible_panelpath_backup)) { pending = files.read(uri) }
    }
    fun import(data: UniverseBackup, replace: Boolean) = perform(strings.getString(R.string.ui_import_failed_the_previous_data_was_preserved)) {
        files.import(data, replace)
        pending = null
        confirmRestore = false
        message = if (replace) strings.getString(R.string.ui_backup_restored_a_safety_copy_is_available_below) else strings.getString(R.string.ui_backup_merged)
        vm.repairMetadata(false)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, strings.getString(R.string.ui_back)) }
            Text(strings.getString(R.string.ui_data_backup), style = MaterialTheme.typography.headlineLarge)
        }
        AnalyticsCard(strings.getString(R.string.ui_export)) {
            Text(strings.getString(R.string.ui_backups_contain_your_personal_reading_data_and_preferences_m))
            FilledTonalButton(enabled = !busy, onClick = { full.launch(BackupExport.FULL.filename) }) {
                Icon(Icons.Outlined.FileDownload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.getString(R.string.ui_export_full_backup_json))
            }
            OutlinedButton(enabled = !busy, onClick = { marvel.launch(BackupExport.MARVEL.filename) }) {
                Text(strings.getString(R.string.export_universe_backup, Universe.MARVEL.label))
            }
            OutlinedButton(enabled = !busy, onClick = { dc.launch(BackupExport.DC.filename) }) {
                Text(strings.getString(R.string.export_universe_backup, Universe.DC.label))
            }
            OutlinedButton(enabled = !busy, onClick = { readings.launch(BackupExport.READINGS.filename) }) { Text(strings.getString(R.string.ui_export_reading_data_csv)) }
            OutlinedButton(enabled = !busy, onClick = { statistics.launch(BackupExport.STATISTICS.filename) }) { Text(strings.getString(R.string.ui_export_reading_statistics_csv)) }
            val date = lastSuccess?.let { backupDate(it, strings) }
            Text(strings.getString(R.string.ui_last_successful_backup, date ?: strings.getString(R.string.ui_never)), color = PanelPalette.muted)
            share?.let { (file, mime) ->
                TextButton(enabled = !busy, onClick = {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
                    val intent = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    intent.clipData = ClipData.newRawUri(file.name, uri)
                    context.startActivity(Intent.createChooser(intent, strings.getString(R.string.ui_share_panelpath_export)))
                }) { Text(strings.getString(R.string.ui_share, file.name)) }
            }
        }
        AnalyticsCard(strings.getString(R.string.ui_import)) {
            Button(enabled = !busy, onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                colors = panelActionColors()) {
                Icon(Icons.Outlined.FileUpload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.getString(R.string.ui_import_backup))
            }
            if (hasSafety) TextButton(enabled = !busy, onClick = {
                perform(strings.getString(R.string.ui_could_not_open_the_safety_copy)) { pending = files.readSafetyCopy() }
            }) { Text(strings.getString(R.string.ui_open_pre_restore_safety_copy)) }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(it, color = PanelPalette.muted) }
    }
    pending?.let { data ->
        val summary = data.universes.keys.joinToString { it.label } + "\n" +
            data.summaryRows().displaySummary(strings) + data.folders?.let {
                "\n" + strings.getQuantityString(R.plurals.folder_count, it.folders.size, it.folders.size)
            }.orEmpty()
        if (confirmRestore) AlertDialog(onDismissRequest = { if (!busy) confirmRestore = false }, title = { Text(strings.getString(R.string.ui_replace_local_data)) },
            text = { Text(strings.getString(R.string.ui_panelpath_will_save_a_local_safety_copy_before_replacing_the, summary)) },
            confirmButton = { TextButton(enabled = !busy, onClick = { import(data, true) }) { Text(strings.getString(R.string.ui_restore_backup), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirmRestore = false }) { Text(strings.getString(R.string.ui_back)) } })
        else AlertDialog(onDismissRequest = { if (!busy) pending = null }, title = { Text(strings.getString(R.string.ui_panelpath_backup)) },
            text = { Text(strings.getString(R.string.ui_nexported_n_nmerge_keeps_existing_records_when_their_ids_mat, summary, backupDate(data.exportedAt, strings) ?: data.exportedAt)) },
            confirmButton = { TextButton(enabled = !busy, onClick = { import(data, false) }) { Text(strings.getString(R.string.ui_merge_data)) } },
            dismissButton = { Row {
                TextButton(enabled = !busy, onClick = { pending = null }) { Text(strings.getString(R.string.ui_cancel)) }
                TextButton(enabled = !busy, onClick = { confirmRestore = true }) { Text(strings.getString(R.string.ui_restore_backup)) }
            } })
    }
    if (busy && pending != null) AlertDialog(onDismissRequest = {}, title = { Text(strings.getString(R.string.ui_importing_backup)) },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) }, confirmButton = {})
}
