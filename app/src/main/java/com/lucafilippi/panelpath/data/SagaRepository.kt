package com.lucafilippi.panelpath.data

import androidx.room.withTransaction

class SagaRepository(private val db: PanelDatabase) {
    private val dao = db.sagas()
    private val library = LibraryRepository(db.issues(), db)
    val series = dao.observeSeries()
    val sagas = dao.observeSagas()
    val entries = dao.observeEntries()
    val tracked = dao.observeTracked()

    suspend fun saveSeries(dto: CatalogSeries, cover: String? = null): SavedSeries =
        db.withTransaction { persistSeries(dto, cover, inLibrary = true) }

    suspend fun ensureSeries(dto: CatalogSeries, cover: String? = null): SavedSeries =
        db.withTransaction { persistSeries(dto, cover, inLibrary = false) }

    private suspend fun persistSeries(dto: CatalogSeries, cover: String?, inLibrary: Boolean): SavedSeries {
        val links = dto.links.withKey(dto.id)
        val matches = findSeries(links)
        val existing = matches.firstOrNull { it.metronId == dto.id }
            ?: matches.singleOrNull()?.takeIf { it.catalogLinks().compatible(links) }
        if (existing != null) return updateSeries(existing, dto, cover, inLibrary, matches.size == 1)
        val inserted = dto.toSavedSeries(cover, inLibrary)
            .addCatalogLinks(if (matches.isEmpty()) links else CatalogLinks().withKey(dto.id))
        dao.insertSeries(inserted)
        return inserted
    }

    private suspend fun findSeries(links: CatalogLinks): List<SavedSeries> {
        val keys = links.keys()
        return dao.seriesByCatalogLinks(keys, links.metron, links.gcd, links.comicVine)
            .filter { saved -> saved.catalogLinks().keys().any(keys::contains) }
    }

    private suspend fun updateSeries(existing: SavedSeries, dto: CatalogSeries, cover: String?,
        inLibrary: Boolean, canLink: Boolean): SavedSeries {
        val links = dto.links.withKey(dto.id)
        val sameOrigin = existing.metronId == dto.id
        val enriched = if (sameOrigin) existing.withMetadata(dto) else existing
        val safeLinks = if (canLink && existing.catalogLinks().compatible(links)) links else CatalogLinks()
        val updated = enriched.addCatalogLinks(safeLinks).copy(
            inLibrary = existing.inLibrary || inLibrary,
            image = existing.image ?: if (sameOrigin) dto.image ?: cover else null
        )
        dao.updateSeries(updated)
        return updated
    }

    suspend fun removeSeries(series: SavedSeries) = dao.updateSeries(series.copy(inLibrary = false))
    suspend fun fillSeriesMetadata(dto: CatalogSeries) = db.withTransaction {
        val links = dto.links.withKey(dto.id)
        val matches = findSeries(links)
        val existing = matches.firstOrNull { it.metronId == dto.id }
            ?: matches.singleOrNull()?.takeIf { it.catalogLinks().compatible(links) }
        if (existing != null) updateSeries(existing, dto, null, inLibrary = false, canLink = matches.size == 1)
    }
    suspend fun fillSeriesCover(metronId: Int, image: String?) = dao.fillSeriesCover(metronId, image)
    suspend fun createSaga(name: String, description: String): Saga {
        require(name.isNotBlank())
        return Saga(name = name.trim(), description = description.trim()).also { dao.insertSaga(it) }
    }
    suspend fun renameSaga(saga: Saga, name: String, description: String) {
        require(name.isNotBlank())
        dao.updateSaga(saga.copy(name = name.trim(), description = description.trim(), updatedAt = System.currentTimeMillis()))
    }
    suspend fun deleteSaga(saga: Saga) = dao.deleteSaga(saga)
    suspend fun setCover(saga: Saga, cover: String?) = dao.updateSaga(saga.copy(cover = cover, updatedAt = System.currentTimeMillis()))
    suspend fun recordIssueActivity(issueId: String) = dao.touchSagasForIssue(issueId, System.currentTimeMillis())
    suspend fun openSaga(sagaId: String) = dao.touchSaga(sagaId, System.currentTimeMillis())

    suspend fun addIssue(sagaId: String, issue: SavedIssue): Boolean = db.withTransaction {
        val entries = dao.entriesFor(sagaId)
        val existingIds = entries.flatMap { entry ->
            if (entry.type == SagaEntryType.ISSUE) listOfNotNull(entry.issueId)
            else dao.trackedFor(entry.id).map { it.issueId }
        }
        if (issue.id in existingIds) return@withTransaction false
        if (issue.collectionOnly) db.issues().includeInReadingCatalog(issue.id)
        dao.insertEntry(SagaEntry(sagaId = sagaId, type = SagaEntryType.ISSUE,
            issueId = issue.id, position = entries.size))
        touch(sagaId, issue.image)
        true
    }

    suspend fun addRemoteIssue(sagaId: String, dto: CatalogIssue): Boolean {
        val issue = library.ensureRemote(dto)
        return addIssue(sagaId, issue)
    }

    suspend fun addSeries(sagaId: String, dto: CatalogSeries, selectedIssues: List<CatalogIssue>): SagaEntry = db.withTransaction {
        val series = persistSeries(dto, selectedIssues.firstOrNull()?.image, inLibrary = false)
        val entries = dao.entriesFor(sagaId)
        val entry = entries.firstOrNull { it.seriesId == series.id } ?: SagaEntry(sagaId = sagaId,
            type = SagaEntryType.SERIES, seriesId = series.id, position = entries.size).also { dao.insertEntry(it) }
        dao.clearTracked(entry.id)
        selectedIssues.distinctBy { it.id }.forEachIndexed { index, remote ->
            val canonical = library.ensureRemote(remote)
            if (canonical.collectionOnly) db.issues().includeInReadingCatalog(canonical.id)
            dao.insertTracked(SagaTrackedIssue(entryId = entry.id, issueId = canonical.id, position = index))
        }
        touch(sagaId, selectedIssues.firstOrNull()?.image)
        entry
    }

    suspend fun updateSeriesMembership(entry: SagaEntry, selectedIssues: List<CatalogIssue>) = db.withTransaction {
        require(entry.type == SagaEntryType.SERIES)
        dao.clearTracked(entry.id)
        selectedIssues.distinctBy { it.id }.forEachIndexed { index, remote ->
            val canonical = library.ensureRemote(remote)
            if (canonical.collectionOnly) db.issues().includeInReadingCatalog(canonical.id)
            dao.insertTracked(SagaTrackedIssue(entryId = entry.id, issueId = canonical.id, position = index))
        }
        touch(entry.sagaId, selectedIssues.firstOrNull()?.image)
    }

    suspend fun removeEntry(entry: SagaEntry) = db.withTransaction {
        dao.deleteEntry(entry)
        dao.entriesFor(entry.sagaId).forEachIndexed { index, item -> dao.updateEntry(item.copy(position = index)) }
        touch(entry.sagaId)
    }

    suspend fun moveEntry(entry: SagaEntry, direction: Int) = db.withTransaction {
        val ordered = dao.entriesFor(entry.sagaId)
        val index = ordered.indexOfFirst { it.id == entry.id }
        val next = index + direction
        if (index < 0 || next !in ordered.indices) return@withTransaction
        val reordered = ordered.toMutableList().apply { add(next, removeAt(index)) }
        reordered.forEachIndexed { position, item -> dao.updateEntry(item.copy(position = position)) }
        touch(entry.sagaId)
    }

    suspend fun moveTracked(item: SagaTrackedIssue, direction: Int) = db.withTransaction {
        val ordered = dao.trackedFor(item.entryId)
        val index = ordered.indexOfFirst { it.id == item.id }
        val next = index + direction
        if (index < 0 || next !in ordered.indices) return@withTransaction
        val reordered = ordered.toMutableList().apply { add(next, removeAt(index)) }
        reordered.forEachIndexed { position, tracked -> dao.updateTracked(tracked.copy(position = position)) }
        dao.entryById(item.entryId)?.let { touch(it.sagaId) }
    }

    private suspend fun touch(sagaId: String, cover: String? = null) {
        dao.sagaById(sagaId)?.let { saga ->
            dao.updateSaga(saga.copy(cover = saga.cover ?: cover, updatedAt = System.currentTimeMillis()))
        }
    }
}

private fun CatalogSeries.toSavedSeries(cover: String?, inLibrary: Boolean) = SavedSeries(
    metronId = id, title = series.validTitle().orEmpty(), publisher = publisher?.name,
    year = yearBegan, image = image ?: cover, description = desc, issueCount = issueCount, inLibrary = inLibrary, volume = volume
)
