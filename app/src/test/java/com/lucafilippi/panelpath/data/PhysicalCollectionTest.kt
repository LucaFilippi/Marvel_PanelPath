package com.lucafilippi.panelpath.data

import androidx.room.Room
import com.google.gson.JsonParser
import java.io.StringWriter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class PhysicalCollectionTest {
    private val remote = CatalogIssue(87, CatalogIssueSeries(11, "Night"), "1", "First",
        links = CatalogLinks(gcd = 99))
    private val parent = SavedSeries(metronId = 11, title = "Night", favorite = true)
    private fun checkStorage(block: suspend (UniverseStorage, PanelDatabase, LibraryRepository) -> Unit) = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val dbs = Universe.entries.associateWith { Room.inMemoryDatabaseBuilder(app, PanelDatabase::class.java).build() }
        try {
            val db = dbs.getValue(Universe.MARVEL)
            block(UniverseStorage(app, "test", dbs::getValue), db, LibraryRepository(db.issues(), db))
        } finally { dbs.values.forEach { it.close() } }
    }

    @Test fun togglingOnlyChangesOwnershipEvenBetweenAnActionAndUndo() = checkStorage { storage, db, library ->
        db.sagas().insertSeries(parent)
        val issue = library.ensureRemote(remote, true)
        val sagas = SagaRepository(db)
        val saga = sagas.createSaga("Night", "")
        sagas.addIssue(saga.id, issue)
        val folder = storage.folders.saveName("Home")
        storage.folders.change(setOf(FolderTarget(Universe.MARVEL, FolderKind.ISSUE, issue.id)), mapOf(folder.id to true))
        val log = ReadingLogRepository(db)
        library.queue(issue)
        RatingCategory.entries.forEachIndexed { index, key -> library.setRating(issue, index + 1, key) }
        val undo = log.applyIssueAction(listOf(issue.id), "Read")
        val before = storage.backup()
        val original = before.universes.getValue(Universe.MARVEL)
        val row = original.issues.single()
        assertFalse(row.isInPhysicalCollection)
        assertEquals(1, original.events.size)
        library.togglePhysicalCollection(issue.id)
        val after = storage.backup()
        val marked = after.universes.getValue(Universe.MARVEL)
        assertEquals(original.copy(issues = listOf(row.copy(isInPhysicalCollection = true)),
            exportedAt = marked.exportedAt), marked)
        assertEquals(before.folders, after.folders)
        assertEquals(sagaProgress(original.entries, original.tracked, original.issues),
            sagaProgress(marked.entries, marked.tracked, marked.issues))
        assertEquals(original.events, marked.events)
        assertEquals(1, ratingStatistics(marked.issues, marked.series, marked.events).ratedCovers)
        log.undo(undo)
        val current = library.get(issue.id)!!
        assertTrue(current.queued)
        assertTrue(current.isInPhysicalCollection)
        assertEquals(ReadingStatus.WANT_TO_READ, current.status)
        library.setRating(issue, 5, RatingCategory.COVER)
        library.setStatus(issue, ReadingStatus.READING)
        library.togglePhysicalCollection(issue.id)
        assertEquals(5, library.get(issue.id)!!.coverRating)
        assertFalse(library.get(issue.id)!!.isInPhysicalCollection)
        assertEquals(ReadingStatus.READING, library.get(issue.id)!!.status)
    }

    @Test fun catalogOnlyDoesNotChangeNextUnreadAndRefreshRetainsTheSameCopy() = checkStorage { storage, db, library ->
        db.sagas().insertSeries(parent)
        val next = library.ensureRemote(remote.copy(id = 88, number = "2", links = CatalogLinks()), true)
        val rows = db.backup().issues()
        val nav = seriesNavigation(parent, rows, emptyList(), 2, false, true)
        val snapshot = readingSnapshot(rows, listOf(parent), emptyList(), emptyList(), emptyList())
        library.togglePhysicalCollection(remote)
        val all = db.backup().issues()
        val owned = all.single { it.isInPhysicalCollection }
        assertFalse(owned.inLibrary)
        assertTrue(owned.collectionOnly)
        assertEquals(nav, seriesNavigation(parent, all, emptyList(), 2, false, true))
        assertEquals(next.id, seriesReadingProgress(parent, all).nextIssue?.id)
        assertEquals(snapshot, readingSnapshot(all, listOf(parent), emptyList(), emptyList(), emptyList()))
        assertTrue(storage.reading.events.first().isEmpty())
        assertTrue(storage.folders.library.first().items.none { it.issue?.id == owned.id })
        library.refreshSavedIssues(listOf(remote.copy(issue = "Revised")))
        assertEquals("Revised", library.get(owned.id)!!.title)
        assertTrue(library.get(owned.id)!!.isInPhysicalCollection)
        assertTrue(library.get(owned.id)!!.collectionOnly)
        library.togglePhysicalCollection(remote.copy(id = ComicProvider.GCD.key(99)))
        assertFalse(library.get(owned.id)!!.isInPhysicalCollection)
        library.togglePhysicalCollection(remote)
        val saved = library.ensureRemote(remote, true)
        assertEquals(owned.id, saved.id)
        assertFalse(saved.collectionOnly)
        library.remove(saved)
        assertTrue(library.get(saved.id)!!.isInPhysicalCollection)
        assertEquals(2, db.backup().issues().size)
    }

    @Test fun jsonRoundTripLegacyMergeAndRestoreKeepUniversesIndependent() = checkStorage { storage, db, library ->
        val issue = library.ensureRemote(remote, true)
        val dc = storage.database(Universe.DC)
        dc.issues().insert(issue.copy(publisher = "DC"))
        library.togglePhysicalCollection(issue.id)
        val physicalOnly = remote.copy(id = 101, number = "3", links = CatalogLinks())
        library.togglePhysicalCollection(physicalOnly)
        val full = storage.backup()
        val json = StringWriter().also { writeUniverseBackup(full, it) }.toString()
        val parsed = readUniverseBackup(json.byteInputStream())
        assertEquals(full, parsed)
        library.togglePhysicalCollection(issue.id)
        storage.import(parsed, true) {}
        assertEquals(2, db.backup().issues().count { it.isInPhysicalCollection })
        assertFalse(dc.issues().byId(issue.id)!!.isInPhysicalCollection)
        val old = JsonParser.parseString(json).asJsonObject
        old.getAsJsonObject("universes").entrySet().forEach { (_, partition) ->
            partition.asJsonObject.getAsJsonArray("issues").forEach {
                it.asJsonObject.remove("isInPhysicalCollection")
                it.asJsonObject.remove("collectionOnly")
            }
        }
        val legacy = readUniverseBackup(old.toString().byteInputStream())
        assertTrue(legacy.universes.values.flatMap { it.issues }.none { it.isInPhysicalCollection })
        storage.import(legacy, false) {}
        assertTrue(library.get(issue.id)!!.isInPhysicalCollection)
        storage.import(legacy, true) {}
        assertFalse(library.get(issue.id)!!.isInPhysicalCollection)
        storage.import(parsed, false) {}
        assertTrue(library.get(issue.id)!!.isInPhysicalCollection)
        assertEquals(2, db.backup().issues().size)
    }
}
