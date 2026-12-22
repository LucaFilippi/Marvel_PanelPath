package com.lucafilippi.panelpath.data

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class FolderRepository(private val database: (Universe) -> PanelDatabase, private val operations: Mutex) {
    private val shared = database(Universe.MARVEL)
    private val dao = shared.folders()

    val index = combine(dao.observeFolders(), dao.observeMembers(), ::FolderIndex)
        .distinctUntilChanged().flowOn(Dispatchers.Default)

    private fun owned(home: Universe) = with(database(home).folders()) {
        combine(series(), issues(), completed()) { series, issues, counts ->
            folderItems(home, series, issues, counts)
        }.distinctUntilChanged()
    }

    val library = combine(index, owned(Universe.MARVEL), owned(Universe.DC)) { folders, marvel, dc ->
        FolderLibrary(folders, marvel + dc)
    }.flowOn(Dispatchers.Default)

    suspend fun saveName(input: String, id: String? = null): LibraryFolder = operations.withLock {
        shared.withTransaction {
            val rows = dao.folders()
            require(folderNameError(input, rows, id) == null)
            val name = input.trim()
            if (id == null) LibraryFolder(name = name).also { dao.create(it) }
            else rows.single { it.id == id }.copy(name = name, normalizedName = folderNameKey(name),
                updatedAt = System.currentTimeMillis()).also { dao.update(it) }
        }
    }

    suspend fun delete(id: String) = operations.withLock { dao.delete(id) }

    private suspend fun ownedIds(home: Universe, kind: FolderKind): List<OwnedId> {
        val local = database(home).folders()
        return if (kind == FolderKind.SERIES) local.seriesIds() else local.issueIds()
    }

    private suspend fun validTargets(targets: Collection<FolderTarget>): Set<FolderTarget> {
        val result = hashSetOf<FolderTarget>()
        targets.groupBy { it.universe to it.kind }.forEach { (key, rows) ->
            val ids = ownedIds(key.first, key.second).mapTo(hashSetOf()) { it.id }
            rows.filterTo(result) { it.itemId in ids }
        }
        return result
    }

    // Missing entries in changes mean "leave as is", including partially checked folders.
    suspend fun change(targets: Set<FolderTarget>, changes: Map<String, Boolean>) = operations.withLock {
        if (targets.isEmpty() || changes.isEmpty()) return@withLock
        val valid = validTargets(targets)
        require(valid.size == targets.size)
        shared.withTransaction {
            val existing = dao.folders().mapTo(hashSetOf()) { it.id }
            val now = System.currentTimeMillis()
            changes.forEach { (id, add) ->
                require(id in existing)
                val links = valid.map { FolderMember(id, it) }
                if (add) dao.add(links) else dao.remove(links)
                dao.touch(id, now)
            }
        }
    }

    // Only library ownership changes call this. Removing a queue or saga entry must not unlink it.
    suspend fun release(target: FolderTarget, removeOwnership: suspend () -> Unit) = operations.withLock {
        shared.withTransaction {
            removeOwnership()
            dao.unlink(target.universe, target.kind, target.itemId)
        }
    }

    // Called under UniverseStorage's import lock, also after recovery from an interrupted write.
    suspend fun prune() {
        val links = dao.members()
        if (links.isEmpty()) return
        val owned = validTargets(links.map { it.target }.distinct())
        dao.remove(links.filterNot { it.target in owned })
    }

    suspend fun snapshot(scope: List<Universe>): FolderBackup = shared.withTransaction {
        val all = dao.members()
        val members = all.filter { it.target.universe in scope }
        val included = members.mapTo(hashSetOf()) { it.folderId }
        val nonEmpty = all.mapTo(hashSetOf()) { it.folderId }
        FolderBackup(dao.folders().filter { it.id in included || it.id !in nonEmpty }, members)
    }

    suspend fun restore(data: UniverseBackup, replace: Boolean) {
        val backup = data.folders
        if (replace && backup != null) {
            if (data.universes.size == Universe.entries.size) dao.clear()
            else data.universes.keys.forEach { dao.clearScope(it) }
        }
        if (backup == null) {
            if (replace) prune()
            return
        }
        val existing = dao.folders()
        val byId = existing.associateBy { it.id }.toMutableMap()
        val byName = existing.associateBy { it.normalizedName }.toMutableMap()
        val folderIds = backup.folders.associate { row ->
            val local = byId[row.id] ?: byName[row.normalizedName] ?: row.also {
                dao.create(it)
                byId[it.id] = it
                byName[it.normalizedName] = it
            }
            row.id to local.id
        }
        // BackupRepository merges by provider-scoped catalog key, falling back to local UUID.
        // Resolve after it has written the canonical rows, once per kind and universe.
        val remap = mutableMapOf<FolderTarget, FolderTarget>()
        data.universes.forEach { (home, partition) ->
            FolderKind.entries.forEach { kind ->
                val local = ownedIds(home, kind)
                val ids = local.mapTo(hashSetOf()) { it.id }
                val catalog = local.mapNotNull { row -> row.metronId?.let { it to row.id } }.toMap()
                val incoming = if (kind == FolderKind.SERIES) partition.series.filter { it.inLibrary }.map { OwnedId(it.id, it.metronId) }
                    else partition.issues.filter { it.inLibrary }.map { OwnedId(it.id, it.metronId) }
                incoming.forEach { row ->
                    val id = catalog[row.metronId] ?: row.id.takeIf { it in ids }
                    if (id != null) remap[FolderTarget(home, kind, row.id)] = FolderTarget(home, kind, id)
                }
            }
        }
        dao.add(backup.members.mapNotNull { link ->
            val id = folderIds[link.folderId] ?: return@mapNotNull null
            remap[link.target]?.let { FolderMember(id, it) }
        }.distinct())
    }
}

internal data class FolderBackup(val folders: List<LibraryFolder>, val members: List<FolderMember>)
