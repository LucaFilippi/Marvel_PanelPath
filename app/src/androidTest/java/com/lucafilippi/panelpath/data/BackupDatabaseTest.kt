package com.lucafilippi.panelpath.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.io.StringWriter
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class BackupDatabaseTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private inline fun <T> withDatabase(block: (PanelDatabase) -> T): T {
        val db = Room.inMemoryDatabaseBuilder(context, PanelDatabase::class.java).build()
        return try { block(db) } finally { db.close() }
    }

    @Test fun restoresAllEntitiesAndAnalyticsIntoCleanDatabaseAndMergesWithoutDuplicates() = runBlocking {
        withDatabase { source -> withDatabase { target ->
            val issue = SavedIssue(id = "canonical", metronId = 8, metronSeriesId = 9, title = "Edição", rating = 0,
                storyRating = 1, artworkRating = 2, coverRating = 5, coverVariant = "A", image = "cover-A",
                credits = listOf(CreatorCredit("Author", "Cover Artist")))
            val series = SavedSeries(id = "series", metronId = 9, title = "Série", favorite = true, volume = 4)
            val saga = Saga(id = "saga", name = "Saga", cover = "custom")
            val entry = SagaEntry(id = "entry", sagaId = saga.id, type = SagaEntryType.SERIES, seriesId = series.id, position = 0)
            val membership = SagaTrackedIssue(id = "track", entryId = entry.id, issueId = issue.id, position = 0)
            source.backup().putIssues(listOf(issue))
            source.backup().putSeries(listOf(series))
            source.backup().putSagas(listOf(saga))
            source.backup().putEntries(listOf(entry))
            source.backup().putTracked(listOf(membership))
            val log = ReadingLogRepository(source)
            log.record(issue.id, LocalDate.now().minusDays(2), null)
            log.record(issue.id, LocalDate.now().minusDays(1), null)
            source.backup().putGoals(listOf(ReadingGoal(name = "Goal", period = "MONTHLY", target = 12)))
            source.backup().putPreferences(BackupPreferences(profileId = "reader", profileName = "Name", profileCreated = 100, libraryTab = 2))
            val original = BackupRepository(source, "0.5.1").snapshot()
            val parsed = readBackup(StringWriter().also { writeBackup(original, it) }.toString().byteInputStream())
            val targetRepo = BackupRepository(target, "0.5.1")
            targetRepo.import(parsed, true) { assertTrue(it.issues.isEmpty()) }
            assertEquals(original, targetRepo.snapshot().copy(exportedAt = original.exportedAt))
            assertEquals(2, target.readings().observeEvents().first().size)
            targetRepo.import(parsed, false)
            assertEquals(original.issues, targetRepo.snapshot().issues)
            assertEquals(2, targetRepo.snapshot().events.size)
            assertEquals(1, targetRepo.snapshot().tracked.size)

            withDatabase { existing ->
                existing.backup().putIssues(listOf(issue.copy(id = "local-issue", title = "Local title", coverRating = null, storyRating = 3)))
                existing.backup().putSeries(listOf(series.copy(id = "local-series", favorite = false)))
                val repo = BackupRepository(existing, "0.5.1")
                repeat(2) { repo.import(parsed, false) }
                val merged = repo.snapshot()
                assertEquals("local-issue", merged.issues.single().id)
                assertEquals("local-issue", merged.tracked.single().issueId)
                assertEquals("local-series", merged.entries.single().seriesId)
                assertEquals("Local title", merged.issues.single().title)
                assertTrue(merged.series.single().favorite)
                val metrics = calculateReadingMetrics(merged.events, ReadingWindow(LocalDate.now().minusDays(2), LocalDate.now()))
                assertEquals(2, metrics.total)
                assertEquals(1, metrics.unique)
                assertEquals(1, sagaProgress(merged.entries, merged.tracked, merged.issues).completed)
                assertEquals(0, merged.issues.single().rating)
                assertEquals(5, merged.issues.single().coverRating)
                assertEquals(3, merged.issues.single().storyRating)
            }
        } }
    }

    @Test fun failedSafetyCopyPreservesCurrentDataAndSuccessfulRestoreReceivesTheOldSnapshot() = runBlocking {
        withDatabase { db ->
            val repo = BackupRepository(db, "0.5.1")
            val empty = repo.snapshot()
            db.backup().putIssues(listOf(SavedIssue(id = "keep", title = "Keep")))
            try {
                repo.import(empty, true) { throw IOException("disk full") }
                fail("Restore must abort if the safety copy cannot be written")
            } catch (_: IOException) { }
            assertEquals("keep", repo.snapshot().issues.single().id)
            var safety: PanelBackup? = null
            repo.import(empty, true) { safety = it }
            assertEquals("keep", safety!!.issues.single().id)
            assertTrue(repo.snapshot().issues.isEmpty())
        }
    }

    @Test fun repairFixesPersistedPlaceholdersWithoutChangingPersonalDataAndStopsWhenOffline() = runBlocking {
        withDatabase { db ->
            val issue = SavedIssue(id = "issue", metronId = 42, title = "Issue #42", series = "Series #2392", rating = 5)
            val series = SavedSeries(metronId = 2392, title = "Series #2392", image = "cover", favorite = true)
            db.backup().putIssues(listOf(issue))
            db.backup().putSeries(listOf(series))
            ReadingLogRepository(db).record(issue.id, LocalDate.now().minusDays(1), null)
            val before = db.issues().byId(issue.id)!!
            var calls = 0
            val repair = MetadataRepair(db, { id ->
                calls++; ApiResult.Success(CatalogSeries(id, "Official series", 1999, volume = 3))
            }, { id ->
                calls++; ApiResult.Success(CatalogIssue(id, CatalogIssueSeries(2392, "Official series", volume = 3),
                    "7", "Official issue", coverDate = "1999-05-01"))
            })
            var result: MetadataProgress? = null
            repeat(2) { repair.run(false) { result = it } }
            assertEquals(2, calls)
            assertFalse(result!!.running)
            assertEquals("Official series", db.backup().series().single().title)
            assertTrue(db.backup().series().single().favorite)
            val after = db.issues().byId(issue.id)!!
            assertEquals("Official issue", after.title)
            assertEquals("1999-05-01", after.publicationDate)
            assertEquals(before.completedAt, after.completedAt)
            assertEquals(before.rating, after.rating)
            db.backup().putSeries(listOf(SavedSeries(metronId = 1000, title = "Series #1000")))
            MetadataRepair(db, { ApiResult.Failure("Offline", true) }, { error("Should stop after offline failure") }).run(false) { result = it }
            assertEquals("Offline", result!!.warning)
            assertEquals("Series #1000", db.backup().series().single { it.metronId == 1000 }.title)
        }
    }
}
