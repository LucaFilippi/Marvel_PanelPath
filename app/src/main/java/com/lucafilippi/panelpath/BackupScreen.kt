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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable internal fun BackupScreen(vm: PanelViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = vm.backupFiles
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var lastSuccess by remember { mutableStateOf(files.lastSuccess()) }
    var hasSafety by remember { mutableStateOf(files.hasSafetyCopy()) }
    var share by remember { mutableStateOf<Pair<File, String>?>(null) }
    var pending by remember { mutableStateOf<PanelBackup?>(null) }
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
            } catch (ex: Exception) {
                message = if (ex is IllegalArgumentException && !ex.message.isNullOrBlank()) "$fallback ${ex.message}" else fallback
            } finally {
                hasSafety = files.hasSafetyCopy()
                busy = false
            }
        }
    }
    fun save(kind: BackupExport, uri: android.net.Uri?) {
        if (uri == null) return
        perform("Export failed. Check storage and try again.") {
            share = files.export(kind, uri) to kind.mime
            lastSuccess = files.lastSuccess()
            message = "Export saved."
        }
    }
    val full = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.FULL.mime)) { save(BackupExport.FULL, it) }
    val readings = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.READINGS.mime)) { save(BackupExport.READINGS, it) }
    val statistics = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupExport.STATISTICS.mime)) { save(BackupExport.STATISTICS, it) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform("Could not read a compatible PanelPath backup.") { pending = files.read(uri) }
    }
    fun import(data: PanelBackup, replace: Boolean) = perform("Import failed. The previous data was preserved.") {
        files.import(data, replace)
        pending = null
        confirmRestore = false
        message = if (replace) "Backup restored. A safety copy is available below." else "Backup merged."
        vm.repairMetadata(false)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text("Data & Backup", style = MaterialTheme.typography.headlineLarge)
        }
        AnalyticsCard("Export") {
            Text("Backups contain your personal reading data and preferences. Metron credentials are excluded.")
            FilledTonalButton(enabled = !busy, onClick = { full.launch(BackupExport.FULL.filename) }) {
                Icon(Icons.Outlined.FileDownload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Export Full Backup (JSON)")
            }
            OutlinedButton(enabled = !busy, onClick = { readings.launch(BackupExport.READINGS.filename) }) { Text("Export Reading Data (CSV)") }
            OutlinedButton(enabled = !busy, onClick = { statistics.launch(BackupExport.STATISTICS.filename) }) { Text("Export Reading Statistics (CSV)") }
            val date = lastSuccess?.let {
                Instant.parse(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
            }
            Text("Last Successful Backup: ${date ?: "Never"}", color = PanelPalette.muted)
            share?.let { (file, mime) ->
                TextButton(enabled = !busy, onClick = {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)
                    val intent = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    intent.clipData = ClipData.newRawUri(file.name, uri)
                    context.startActivity(Intent.createChooser(intent, "Share PanelPath export"))
                }) { Text("Share ${file.name}") }
            }
        }
        AnalyticsCard("Import") {
            Button(enabled = !busy, onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                colors = panelActionColors()) {
                Icon(Icons.Outlined.FileUpload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Import Backup")
            }
            if (hasSafety) TextButton(enabled = !busy, onClick = {
                perform("Could not open the safety copy.") { pending = files.readSafetyCopy() }
            }) { Text("Open Pre-Restore Safety Copy") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(it, color = PanelPalette.muted) }
    }
    pending?.let { data ->
        if (confirmRestore) AlertDialog(onDismissRequest = { if (!busy) confirmRestore = false }, title = { Text("Replace local data?") },
            text = { Text("PanelPath will save a local safety copy before replacing the library, history, sagas and preferences.\n\n${data.summary()}") },
            confirmButton = { TextButton(enabled = !busy, onClick = { import(data, true) }) { Text("Restore Backup", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirmRestore = false }) { Text("Back") } })
        else AlertDialog(onDismissRequest = { if (!busy) pending = null }, title = { Text("PanelPath backup") },
            text = { Text("${data.summary()}\nExported ${data.exportedAt}\n\nMerge keeps existing records when their IDs match. Restore replaces local reading data.") },
            confirmButton = { TextButton(enabled = !busy, onClick = { import(data, false) }) { Text("Merge Data") } },
            dismissButton = { Row {
                TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel") }
                TextButton(enabled = !busy, onClick = { confirmRestore = true }) { Text("Restore Backup") }
            } })
    }
    if (busy && pending != null) AlertDialog(onDismissRequest = {}, title = { Text("Importing backup") },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) }, confirmButton = {})
}
