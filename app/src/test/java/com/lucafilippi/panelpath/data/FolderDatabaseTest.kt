package com.lucafilippi.panelpath.data

import com.google.gson.JsonParser
import java.io.StringWriter
import java.util.Locale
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
class FolderDatabaseTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val marvel = Universe.MARVEL
    private val dc = Universe.DC
    private val series = SavedSeries(id = "same", metronId = 22, title = "Éclipse", issueCount = 2)
    private val issue = SavedIssue(id = "same", metronId = 8, title = "Night", number = "1", metronSeriesId = 22,
        rating = 4, storyRating = 1, artworkRating = 2, coverRating = 5)
    private val run = FolderTarget(marvel, FolderKind.SERIES, series.id)
    private val book = FolderTarget(marvel, FolderKind.ISSUE, issue.id)
    private val other = book.copy(universe = dc)

    private fun open(prefix: String) = Universe.entries.associateWith { PanelDatabase.open(app, "$prefix-$it.db") }
    private suspend fun seed(storage: UniverseStorage) {
        storage.initialize()
        storage.database(marvel).sagas().insertSeries(series)
        storage.database(marvel).issues().insert(issue)
        storage.database(dc).issues().insert(issue.copy(publisher = "DC", title = "Dawn"))
        storage.database(marvel).issues().insert(SavedIssue(title = "Cached", inLibrary = false))
    }

    @Test fun membershipsStayIndependentAndOnlyOwnershipRemovalUnlinks() = runBlocking {
        val dbs = open("links")
        try {
            val storage = UniverseStorage(app, "test", dbs::getValue)
            seed(storage)
            val repo = storage.folders
            val db = dbs.getValue(marvel)
            val a = repo.saveName("  Midnight ")
            val b = repo.saveName("Favorite")
            val c = repo.saveName("Spider")
            assertEquals("Midnight", a.name)
            assertTrue(runCatching { repo.saveName(" MIDNIGHT ") }.isFailure)
            assertEquals(3, repo.library.first().unorganized.size)
            val all = mapOf(a.id to true, b.id to true, c.id to true)
            repo.change(setOf(run), all)
            assertEquals(setOf(other), repo.library.first().unorganized.map { it.target }.toSet())
            repeat(2) { repo.change(setOf(book), mapOf(a.id to true, b.id to true)) }
            repo.change(setOf(other), mapOf(a.id to true))
            assertEquals(6, repo.index.first().members.size)
            val targets = setOf(run, book, other)
            val before = repo.index.first().counts(targets)
            assertEquals(mapOf(a.id to 3, b.id to 2, c.id to 1), before)
            repo.change(targets, mapOf(c.id to true))
            assertEquals(2, repo.index.first().counts(targets)[b.id])
            assertTrue(runCatching { repo.change(targets, linkedMapOf(c.id to false, "missing" to true)) }.isFailure)
            assertEquals(3, repo.index.first().counts(targets)[c.id])
            repo.saveName("Álbum", c.id)
            assertEquals(c.id, repo.index.first().folders.alphabetical(Locale.US).first().id)
            repo.change(setOf(run), mapOf(a.id to false))
            assertEquals(setOf(book, other), repo.index.first().byFolder[a.id])
            assertTrue(run in repo.index.first().byFolder.getValue(b.id))
            repo.change(setOf(book), mapOf(b.id to false))
            assertEquals(setOf(run), repo.index.first().byFolder[b.id])

            val local = LibraryRepository(db.issues(), db)
            val fromFolder = repo.library.first().contents(a.id).single { it.target == book }.issue!!
            local.setStatus(fromFolder, ReadingStatus.COMPLETED)
            local.setRating(fromFolder, 3, RatingCategory.COVER)
            val updated = repo.library.first()
            assertEquals(1, updated.contents(b.id).single().completed)
            assertEquals(3, updated.contents(c.id).single { it.target == book }.issue!!.coverRating)
            assertEquals(5, updated.contents(a.id).single { it.target == other }.issue!!.coverRating)
            assertEquals(1, storage.reading.events.first().size)
            val rows = db.backup().issues()
            assertEquals(1, ratingStatistics(rows, listOf(series), db.backup().events()).ratedCovers)
            local.add(SavedIssue(id = "new", title = "Next", metronSeriesId = 22, number = "2"))
            assertEquals("new", seriesNavigation(series, db.backup().issues(), emptyList(), 2, false, true).next?.saved?.id)
            assertEquals(1, repo.library.first().contents(b.id).size)
            repo.delete(c.id)
            assertTrue(repo.index.first().members.none { it.folderId == c.id })
            assertEquals(3, local.get(issue.id)?.coverRating)
            repo.release(run) { SagaRepository(db).removeSeries(series) }
            assertFalse(run in repo.index.first().organized)
            assertTrue(book in repo.index.first().organized)
            repo.release(book) { local.remove(issue) }
            assertEquals(setOf(other), repo.index.first().organized)
            assertEquals(1, storage.reading.events.first().size)
            assertEquals(2, local.get(issue.id)?.artworkRating)
            local.save(issue)
            assertTrue(repo.library.first().unorganized.any { it.target == book })
        } finally { dbs.values.forEach { it.close() } }
    }

    @Test fun jsonRoundTripReopenMergeScopedAndLegacyBackups() = runBlocking {
        var dbs = open("before")
        try {
            var storage = UniverseStorage(app, "test", dbs::getValue)
            seed(storage)
            val folder = storage.folders.saveName("Situação 🌙")
            storage.folders.saveName("Empty")
            storage.folders.change(setOf(run, book, other), mapOf(folder.id to true))
            AppPreferences(app, dbs.getValue(marvel)).update { it.copy(foldersView = true) }
            fun json(data: UniverseBackup) = StringWriter().also { writeUniverseBackup(data, it) }.toString()
            val full = storage.backup()
            val text = json(full)
            assertFalse(text.contains("Unorganized"))
            val parsed = readUniverseBackup(text.byteInputStream())
            assertEquals(full, parsed)
            val dcOnly = storage.backup(dc)
            assertEquals(listOf(other), dcOnly.folders!!.members.map { it.target })
            dbs.values.forEach { it.close() }
            dbs = open("before")
            storage = UniverseStorage(app, "test", dbs::getValue)
            storage.initialize()
            assertTrue(dbs.getValue(marvel).backup().preferences()!!.foldersView)
            assertEquals(full.folders, storage.backup().folders)
            storage.folders.delete(folder.id)
            storage.import(parsed, true) {}
            assertEquals(full.folders, storage.backup().folders)
            storage.import(dcOnly, true) {}
            assertEquals(full.folders, storage.backup().folders)
            val old = JsonParser.parseString(text).asJsonObject.apply {
                addProperty("schemaVersion", 3)
                remove("folders")
                getAsJsonObject("preferences").remove("foldersView")
            }
            val v3 = readUniverseBackup(old.toString().byteInputStream())
            assertFalse(v3.preferences.foldersView)
            storage.import(v3, false) {}
            assertEquals(full.folders, storage.backup().folders)
            dbs.values.forEach { it.close() }
            dbs = open("after")
            storage = UniverseStorage(app, "test", dbs::getValue)
            storage.initialize()
            dbs.getValue(marvel).sagas().insertSeries(series.copy(id = "local-series"))
            dbs.getValue(marvel).issues().insert(issue.copy(id = "local-issue"))
            val existing = storage.folders.saveName("SITUAÇÃO 🌙")
            val backup = requireNotNull(parsed.folders)
            val missing = FolderMember(folder.id, book.copy(itemId = "missing"))
            val incoming = parsed.copy(folders = backup.copy(members = backup.members + missing + backup.members))
            repeat(2) { storage.import(incoming, false) {} }
            assertEquals(setOf(run.copy(itemId = "local-series"), book.copy(itemId = "local-issue"), other),
                storage.folders.index.first().byFolder[existing.id])
            assertEquals(2, storage.folders.index.first().folders.size)
            assertEquals(3, storage.folders.index.first().members.size)
        } finally { dbs.values.forEach { it.close() } }
    }
}
