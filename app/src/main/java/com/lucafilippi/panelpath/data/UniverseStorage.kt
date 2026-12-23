package com.lucafilippi.panelpath.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class UniverseStorage(
    private val context: Context,
    private val version: String,
    private val databases: (Universe) -> PanelDatabase = { PanelDatabase.get(context, it) },
    private val legacyName: String = PanelDatabase.LEGACY_NAME,
    stateDirectory: File = context.filesDir
) {
    private val initialized = AtomicFile(File(stateDirectory, "universe-storage-initialized"))
    private val pending = AtomicFile(File(stateDirectory, "pending-universe-import.json"))

    fun database(universe: Universe) = databases(universe)

    val reading = GlobalReading(::database)
    val folders by lazy { FolderRepository(::database, operations) }

    private fun repository(universe: Universe) = BackupRepository(database(universe), version)

    suspend fun initialize() = withContext(Dispatchers.IO) {
        operations.withLock {
            if (!initialized.baseFile.exists()) migrateLegacy()
            if (pending.baseFile.exists()) {
                val (data, replace) = pending.openRead().use { input ->
                    val mode = input.read()
                    check(mode == 0 || mode == 1)
                    readUniverseBackup(input) to (mode == 1)
                }
                applyImport(data, replace)
                pending.delete()
            }
            folders.prune()
            consolidateGoals()
        }
    }

    // Like profile preferences, shared goals live in the first database. Commit the
    // destination before clearing legacy rows, so an interrupted copy can be retried.
    private suspend fun consolidateGoals(expected: GlobalGoals? = null, keep: Set<GoalChoice> = emptySet()) {
        val marvel = database(Universe.MARVEL)
        val dc = database(Universe.DC)
        val legacy = dc.backup().goals()
        if (legacy.isEmpty()) return
        val copied = marvel.withTransaction {
            val state = globalGoals(marvel.backup().goals(), legacy)
            if (state.conflicts.isNotEmpty() && (expected == null ||
                    expected.choices.toSet() != state.choices.toSet())) return@withTransaction false
            marvel.backup().clearGoals()
            marvel.backup().putGoals(state.selected(keep))
            true
        }
        if (copied) dc.backup().clearGoals()
    }

    suspend fun chooseGoals(expected: GlobalGoals, keep: Set<GoalChoice>) = operations.withLock {
        consolidateGoals(expected, keep)
    }

    private suspend fun migrateLegacy() {
        if (context.getDatabasePath(legacyName).exists()) {
            val legacy = PanelDatabase.open(context, legacyName)
            val rows = try {
                AppPreferences(context, legacy).initialize()
                BackupRepository(legacy, version).snapshot()
            } finally {
                legacy.close()
            }
            val partitions = rows.partitionLegacy()
            Universe.entries.forEach { universe ->
                repository(universe).replace(partitions.getValue(universe).copy(
                    preferences = rows.preferences
                ), restorePreferences = universe == Universe.MARVEL)
            }
        }
        initialized.write { it.write(1) }
    }

    suspend fun backup(scope: Universe? = null): UniverseBackup = operations.withLock {
        snapshot(scope?.let(::listOf) ?: Universe.entries)
    }

    private suspend fun snapshot(universes: List<Universe>): UniverseBackup {
        val shared = database(Universe.MARVEL).backup().preferences() ?: BackupPreferences()
        val canonical = database(Universe.DC).backup().goals().isEmpty()
        val goals = database(Universe.MARVEL).backup().goals()
        return UniverseBackup(schemaVersion = 4, appVersion = version, preferences = shared, globalGoals = canonical,
            folders = folders.snapshot(universes),
            universes = universes.associateWith {
                val rows = repository(it).snapshot()
                rows.copy(preferences = BackupPreferences(),
                    goals = if (canonical && universes.size == 1) goals else rows.goals)
            })
    }

    suspend fun import(data: UniverseBackup, replace: Boolean, safetyCopy: (UniverseBackup) -> Unit) {
        validateUniverseBackup(data)
        operations.withLock {
            check(!pending.baseFile.exists()) { "Restart PanelPath to finish the pending import." }
            withContext(NonCancellable) {
                var prepared = false
                var dcCommitted = false
                try {
                    applyImport(data, replace, beforeWrite = {
                        if (replace) safetyCopy(snapshot(data.universes.keys.toList()))
                        if (Universe.DC in data.universes) {
                            pending.write { output ->
                                output.write(if (replace) 1 else 0)
                                val writer = output.bufferedWriter(Charsets.UTF_8)
                                writeUniverseBackup(data, writer)
                                writer.flush()
                            }
                            prepared = true
                        }
                    }, afterDcCommit = { dcCommitted = true })
                    if (prepared) pending.delete()
                    consolidateGoals()
                } catch (failure: Throwable) {
                    if (prepared && !dcCommitted) pending.delete()
                    throw failure
                }
            }
        }
    }

    private suspend fun applyImport(
        data: UniverseBackup,
        replace: Boolean,
        beforeWrite: suspend () -> Unit = {},
        afterDcCommit: () -> Unit = {}
    ) {
        val marvel = database(Universe.MARVEL)
        val dc = database(Universe.DC)
        suspend fun importRows() {
            beforeWrite()
            data.universes.forEach { (universe, rows) ->
                val repository = repository(universe)
                val scoped = data.universes.size == 1
                val sharedDc = scoped && data.globalGoals && universe == Universe.DC
                val local = when {
                    sharedDc -> rows.copy(goals = emptyList())
                    scoped && !data.globalGoals && universe == Universe.MARVEL && replace ->
                        rows.copy(goals = (rows.goals + marvel.backup().goals()).distinctBy { it.id })
                    else -> rows
                }
                if (replace) repository.replace(local, restorePreferences = false)
                else repository.import(local, replace = false)
                if (sharedDc) {
                    if (replace) marvel.backup().clearGoals()
                    val existing = marvel.backup().goals().map { it.id }.toSet()
                    marvel.backup().putGoals(rows.goals.filter { it.id !in existing })
                }
            }
            folders.restore(data, replace)
            val prefs = marvel.backup().preferences()
            if (replace || prefs?.profileId == null && data.preferences.profileId != null) {
                marvel.backup().putPreferences(data.preferences)
            }
        }
        marvel.withTransaction {
            if (Universe.DC in data.universes) {
                dc.withTransaction { importRows() }
                afterDcCommit()
            } else importRows()
        }
    }

    private inline fun AtomicFile.write(block: (java.io.FileOutputStream) -> Unit) {
        val output = startWrite()
        try {
            block(output)
            finishWrite(output)
        } catch (failure: Throwable) {
            failWrite(output)
            throw failure
        }
    }

    private companion object {
        val operations = Mutex()
    }
}
