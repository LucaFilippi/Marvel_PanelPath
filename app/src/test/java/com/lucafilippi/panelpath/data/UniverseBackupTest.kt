package com.lucafilippi.panelpath.data

import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter

class UniverseBackupTest {
    private val marvel = SavedIssue(id = "marvel", title = "Legacy", rating = 4, storyRating = 0, artworkRating = 2, coverRating = 5)
    private val dc = SavedIssue(id = "dc", title = "Legacy", publisher = "Vertigo")
    private val saga = Saga(id = "saga", name = "Mixed")
    private val dcEntry = SagaEntry(id = "dc-entry", sagaId = saga.id, type = SagaEntryType.ISSUE,
        issueId = dc.id, position = 1)
    private val marvelEntry = SagaEntry(id = "marvel-entry", sagaId = saga.id, type = SagaEntryType.ISSUE,
        issueId = marvel.id, position = 0)
    private val legacy = PanelBackup(appVersion = "1.0.1-beta", issues = listOf(marvel, dc),
        series = emptyList(), sagas = listOf(saga), entries = listOf(marvelEntry, dcEntry), tracked = emptyList(),
        events = listOf(ReadingEvent(issueId = dc.id), ReadingEvent(issueId = marvel.id)),
        goals = listOf(ReadingGoal(name = "Marvel goal", period = "DAILY", target = 2)),
        preferences = BackupPreferences(profileId = "reader", profileName = "Reader", profileCreated = 1))

    @Test fun legacyFormatsSplitExplicitDcAndPreserveHistoryAndSagaMembership() {
        listOf(1, 2).forEach { version ->
            val json = StringWriter().also { writeBackup(legacy.copy(schemaVersion = version), it) }
            val data = readUniverseBackup(json.toString().byteInputStream())
            assertEquals(legacy.preferences, data.preferences)
            val marvelRows = data.universes.getValue(Universe.MARVEL)
            assertEquals(listOf(marvel), marvelRows.issues)
            assertEquals(listOf(marvelEntry), marvelRows.entries)
            assertEquals(legacy.goals, marvelRows.goals)
            val dcRows = data.universes.getValue(Universe.DC)
            assertEquals(listOf(dc), dcRows.issues)
            assertEquals(listOf(dcEntry), dcRows.entries)
            assertEquals(listOf(saga), dcRows.sagas)
            assertEquals(listOf(dc.id), dcRows.events.map { it.issueId })
            assertTrue(dcRows.goals.isEmpty())
        }
    }

    @Test fun versionThreePreservesScopeAndRejectsConflictingPublishers() {
        val data = UniverseBackup(appVersion = "2.0.0-beta", preferences = legacy.preferences,
            universes = legacy.partitionLegacy())
        fun roundTrip(input: UniverseBackup): UniverseBackup {
            val json = StringWriter().also { writeUniverseBackup(input, it) }.toString()
            return readUniverseBackup(json.byteInputStream())
        }
        assertEquals(data, roundTrip(data))
        val dcOnly = data.copy(universes = data.universes.filterKeys { it == Universe.DC })
        assertEquals(dcOnly, roundTrip(dcOnly))
        val conflicting = dcOnly.copy(universes = mapOf(Universe.MARVEL to dcOnly.universes.getValue(Universe.DC)))
        assertThrows(IllegalArgumentException::class.java) { roundTrip(conflicting) }
    }

    @Test fun catalogueRequiresPublisherMetadataAndRejectsConflictingCrossovers() {
        val dcPublisher = CatalogPublisher(10, "DC Comics")
        val marvelPublisher = CatalogPublisher(31, "Marvel")
        val issue = CatalogIssue(id = 42, issue = "Batman")
        assertFalse(issue.belongsTo(Universe.DC))
        assertTrue(issue.copy(publisher = dcPublisher).belongsTo(Universe.DC))
        assertFalse(issue.copy(publisher = marvelPublisher).belongsTo(Universe.DC))
        assertFalse(issue.copy(publisher = dcPublisher, series = CatalogIssueSeries(publisher = marvelPublisher))
            .belongsTo(Universe.DC))
    }
}
