package com.lucafilippi.panelpath.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

enum class BackupExport(val filename: String, val mime: String) {
    FULL("PanelPath-backup.json", "application/json"),
    READINGS("PanelPath-reading-data.csv", "text/csv"),
    STATISTICS("PanelPath-reading-statistics.csv", "text/csv")
}

class BackupFiles(private val context: Context, private val repository: BackupRepository) {
    private val state = context.getSharedPreferences("backup_operations", Context.MODE_PRIVATE)
    private val safety = AtomicFile(File(context.filesDir, "before-restore.json"))
    fun lastSuccess(): String? = state.getString("lastSuccess", null)
    fun hasSafetyCopy() = safety.baseFile.exists()

    suspend fun export(kind: BackupExport, destination: Uri) = withContext(Dispatchers.IO) {
        val data = repository.snapshot()
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(directory, kind.filename)
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            when (kind) {
                BackupExport.FULL -> writeBackup(data, writer)
                BackupExport.READINGS -> writeReadingCsv(data, writer)
                BackupExport.STATISTICS -> writeStatisticsCsv(data, writer)
            }
        }
        val output = checkNotNull(context.contentResolver.openOutputStream(destination, "wt")) { "Cannot open the destination." }
        output.use { target -> file.inputStream().use { it.copyTo(target) } }
        if (kind == BackupExport.FULL) state.edit().putString("lastSuccess", Instant.now().toString()).apply()
        file
    }

    suspend fun read(uri: Uri): PanelBackup = withContext(Dispatchers.IO) {
        checkNotNull(context.contentResolver.openInputStream(uri)) { "Cannot open the backup." }.use(::readBackup)
    }

    suspend fun readSafetyCopy(): PanelBackup = withContext(Dispatchers.IO) { safety.openRead().use(::readBackup) }

    suspend fun import(data: PanelBackup, replace: Boolean) = withContext(Dispatchers.IO) {
        repository.import(data, replace) { snapshot ->
            val output = safety.startWrite()
            try {
                val writer = output.bufferedWriter(Charsets.UTF_8)
                writeBackup(snapshot, writer)
                writer.flush()
                safety.finishWrite(output)
            } catch (failure: Throwable) {
                safety.failWrite(output)
                throw failure
            }
        }
    }
}
