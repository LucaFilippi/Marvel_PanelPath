package com.lucafilippi.panelpath.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

enum class BackupExport(val filename: String, val mime: String, val universe: Universe? = null) {
    FULL("PanelPath-backup.json", "application/json"),
    MARVEL("PanelPath-Marvel-backup.json", "application/json", Universe.MARVEL),
    DC("PanelPath-DC-backup.json", "application/json", Universe.DC),
    READINGS("PanelPath-reading-data.csv", "text/csv"),
    STATISTICS("PanelPath-reading-statistics.csv", "text/csv")
}

internal class BackupFiles(
    private val context: Context,
    private val storage: UniverseStorage,
    private val universe: Universe
) {
    private val state = context.getSharedPreferences("backup_operations", Context.MODE_PRIVATE)
    private val safety = AtomicFile(File(context.filesDir, "before-restore.json"))
    fun lastSuccess(): String? = state.getString("lastSuccess", null)
    fun hasSafetyCopy() = safety.baseFile.exists()

    suspend fun export(kind: BackupExport, destination: Uri) = withContext(Dispatchers.IO) {
        val json = kind.mime == "application/json"
        val data = storage.backup(if (kind == BackupExport.READINGS) universe else kind.universe)
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val exportDirectory = File(directory, java.util.UUID.randomUUID().toString()).apply { mkdirs() }
        val file = File(exportDirectory, kind.filename)
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            when (kind) {
                BackupExport.FULL, BackupExport.MARVEL, BackupExport.DC -> writeUniverseBackup(data, writer)
                BackupExport.READINGS -> writeReadingCsv(data.universes.getValue(universe), writer)
                BackupExport.STATISTICS -> writeStatisticsCsv(data.universes.getValue(universe), writer, data.universes.values.flatMap { it.events })
            }
        }
        val output = checkNotNull(context.contentResolver.openOutputStream(destination, "wt")) { "Cannot open the destination." }
        output.use { target -> file.inputStream().use { it.copyTo(target) } }
        if (json) state.edit().putString("lastSuccess", Instant.now().toString()).apply()
        file
    }

    suspend fun read(uri: Uri): UniverseBackup = withContext(Dispatchers.IO) {
        checkNotNull(context.contentResolver.openInputStream(uri)) { "Cannot open the backup." }.use(::readUniverseBackup)
    }

    suspend fun readSafetyCopy(): UniverseBackup = withContext(Dispatchers.IO) { safety.openRead().use(::readUniverseBackup) }

    suspend fun import(data: UniverseBackup, replace: Boolean) = withContext(Dispatchers.IO) {
        storage.import(data, replace) { snapshot ->
            val output = safety.startWrite()
            try {
                val writer = output.bufferedWriter(Charsets.UTF_8)
                writeUniverseBackup(snapshot, writer)
                writer.flush()
                safety.finishWrite(output)
            } catch (failure: Throwable) {
                safety.failWrite(output)
                throw failure
            }
        }
    }
}
