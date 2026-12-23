package com.lucafilippi.panelpath.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LibraryRepositoryTest {
    private class FakeDao : IssueDao {
        val state = MutableStateFlow<List<SavedIssue>>(emptyList())
        override suspend fun queuedIssues() = state.value.filter { it.queued }.sortedBy { it.queuePosition }
        override fun observeAll(): Flow<List<SavedIssue>> = state
        override suspend fun byId(id: String) = state.value.find { it.id == id }
        override suspend fun savedCatalogIssues(ids: List<Int>) = state.value.filter { it.metronId in ids }
        override suspend fun byMetronId(id: Int) = state.value.find { it.metronId == id }
        override suspend fun byCatalogLinks(keys: List<Int>, metron: Int?, gcd: Int?, comicVine: Int?) =
            state.value.filter { row -> row.catalogLinks().keys().any(keys::contains) }
        override suspend fun insert(issue: SavedIssue): Long {
            if (issue.metronId != null && byMetronId(issue.metronId) != null) return -1
            state.value += issue
            return state.value.size.toLong()
        }
        override suspend fun update(issue: SavedIssue) { state.value = state.value.map { if (it.id == issue.id) issue else it } }
        override suspend fun delete(issue: SavedIssue) { state.value = state.value.filterNot { it.id == issue.id } }
        override suspend fun togglePhysicalCollection(id: String) {
            val row = byId(id) ?: return
            update(row.copy(isInPhysicalCollection = !row.isInPhysicalCollection))
        }
        override suspend fun includeInReadingCatalog(id: String) {
            byId(id)?.let { update(it.copy(collectionOnly = false)) }
        }
        override suspend fun setInLibrary(id: String, saved: Boolean, now: Long) { state.value = state.value.map { if (it.id == id) it.copy(inLibrary = saved, modifiedAt = now) else it } }
        override suspend fun setQueued(id: String, queued: Boolean, position: Int, now: Long) { state.value = state.value.map { if (it.id == id) it.copy(queued = queued, queuePosition = position, modifiedAt = now) else it } }
        override suspend fun setQueuePosition(id: String, position: Int) { state.value = state.value.map { if (it.id == id) it.copy(queuePosition = position) else it } }
        override suspend fun complete(id: String, now: Long) { state.value = state.value.map { if (it.id == id) it.withStatus(ReadingStatus.COMPLETED, now) else it } }
        override suspend fun setUncompleted(id: String, status: ReadingStatus, now: Long) { state.value = state.value.map { if (it.id == id) it.withStatus(status, now) else it } }
        override suspend fun setRating(id: String, rating: Int?, ratedAt: Long?, now: Long) { state.value = state.value.map { if (it.id == id) it.copy(rating = rating, ratingUpdatedAt = ratedAt, modifiedAt = now) else it } }
        override suspend fun setStoryRating(id: String, score: Int?, now: Long) {
            update(requireNotNull(byId(id)).copy(storyRating = score, storyRatingUpdatedAt = now, modifiedAt = now))
        }
        override suspend fun setArtworkRating(id: String, score: Int?, now: Long) {
            update(requireNotNull(byId(id)).copy(artworkRating = score, artworkRatingUpdatedAt = now, modifiedAt = now))
        }
        override suspend fun setCoverRating(id: String, score: Int?, now: Long) {
            update(requireNotNull(byId(id)).copy(coverRating = score, coverRatingUpdatedAt = now, modifiedAt = now))
        }
        override suspend fun fillRemoteMetadata(id: String, seriesId: Int?, image: String?, description: String?) { state.value = state.value.map { if (it.id == id) it.copy(metronSeriesId = it.metronSeriesId ?: seriesId, image = it.image ?: image, description = it.description ?: description) else it } }
    }

    @Test fun manualIssueNeedsNoMetronId() = runBlocking {
        val dao = FakeDao(); val repo = LibraryRepository(dao)
        repo.add(SavedIssue(title = "A comic"))
        assertEquals(SourceType.MANUAL, dao.state.value.single().source)
        assertNull(dao.state.value.single().metronId)
    }

    @Test fun duplicateMetronIssueIsIgnored() = runBlocking {
        val dao = FakeDao(); val repo = LibraryRepository(dao)
        repo.add(SavedIssue(source = SourceType.METRON, metronId = 42, title = "First"))
        assertEquals(-1L, repo.add(SavedIssue(source = SourceType.METRON, metronId = 42, title = "Duplicate")))
        assertEquals(1, dao.state.value.size)
    }

    @Test fun explicitCrossIdsReuseTheSameReadingRecord() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val gcdKey = ComicProvider.GCD.key(42)
        val first = repo.ensureRemote(CatalogIssue(gcdKey, issue = "First printing"), true)
        repo.setRating(first, 4)
        val linked = repo.ensureRemote(CatalogIssue(91, issue = "Other source", links = CatalogLinks(gcd = 42)), true)
        assertEquals(first.id, linked.id)
        assertEquals(SourceType.GCD, linked.source)
        assertEquals(4, linked.rating)
        assertEquals(CatalogLinks(metron = 91, gcd = 42), linked.catalogLinks())
        assertEquals(1, dao.state.value.size)
    }

    @Test fun sameTitleAndIssueNumberFromDifferentRunsStaySeparate() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val marvel = CatalogPublisher(name = "Marvel")
        val older = CatalogIssue(10, CatalogIssueSeries(11, "Amazing Spider-Man (1963)", marvel, yearBegan = 1963),
            "1", coverDate = "1963-03")
        val newer = CatalogIssue(ComicProvider.GCD.key(10),
            CatalogIssueSeries(ComicProvider.GCD.key(11), "Amazing Spider-Man", marvel, yearBegan = 1999),
            "1", coverDate = "1999-01")
        val original = repo.ensureRemote(older, true)
        assertFalse(original.looksLike(newer))
        assertNotEquals(original.id, repo.ensureRemote(newer, true).id)
        assertEquals(2, dao.state.value.size)
    }

    @Test fun completionDateIsSetAndCleared() {
        val issue = SavedIssue(title = "Test")
        val completed = issue.withStatus(ReadingStatus.COMPLETED, 1234L)
        assertEquals(1234L, completed.completedAt)
        assertEquals(1234L, completed.withStatus(ReadingStatus.COMPLETED, 2345L).completedAt)
        assertNull(completed.withStatus(ReadingStatus.READING, 3456L).completedAt)
    }

    @Test fun zeroStarsDiffersFromNoRatingAndClearingRestoresNull() = runBlocking {
        val dao = FakeDao(); val repo = LibraryRepository(dao)
        val issue = SavedIssue(title = "Rated")
        repo.add(issue)
        assertNull(dao.state.value.single().rating)
        repo.setRating(issue, 0)
        assertEquals(0, dao.state.value.single().rating)
        repo.setRating(issue, 5)
        assertEquals(5, dao.state.value.single().rating)
        repo.setRating(issue, null)
        assertNull(dao.state.value.single().rating)
    }

    @Test fun removingIssueFromLibraryKeepsReadingHistoryAndRating() = runBlocking {
        val dao = FakeDao(); val repo = LibraryRepository(dao)
        val issue = SavedIssue(title = "History", status = ReadingStatus.COMPLETED, rating = 4)
        repo.add(issue)
        repo.remove(issue)
        val retained = dao.state.value.single()
        assertFalse(retained.inLibrary)
        assertEquals(ReadingStatus.COMPLETED, retained.status)
        assertEquals(4, retained.rating)
    }

    @Test fun queueIsIdempotentAndCompletionRemovesIssue() = runBlocking {
        val dao = FakeDao(); val repo = LibraryRepository(dao)
        val issue = SavedIssue(id = "queued", title = "Queued")
        repo.add(issue); repo.queue(issue); repo.queue(issue)
        assertTrue(dao.state.value.single().queued)
        assertEquals(1, dao.state.value.size)
        repo.setStatus(issue, ReadingStatus.COMPLETED)
        assertFalse(dao.state.value.single().queued)
        assertEquals(ReadingStatus.COMPLETED, dao.state.value.single().status)
    }
}
