package com.lucafilippi.panelpath.data

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter

class BackupFormatsTest {
    private fun backup(issues: List<SavedIssue> = emptyList()) = PanelBackup(appVersion = "0.5.1", issues = issues,
        series = emptyList(), sagas = emptyList(), entries = emptyList(), tracked = emptyList(), events = emptyList(),
        goals = emptyList(), preferences = BackupPreferences())

    @Test fun metronListAndDetailNamesAndIssueTitlesAreMapped() {
        val gson = Gson()
        val list = gson.fromJson("""{"id":2392,"series":"A comic series","volume":2,"year_began":1998}""", MetronSeries::class.java).catalog()
        val detail = gson.fromJson("""{"id":2392,"name":"A comic series","volume":2,"year_began":1998}""", MetronSeries::class.java).catalog()
        assertEquals(list, detail)
        val issue = gson.fromJson("""{"id":42,"title":"The Beginning","name":["First story"],"series":{"id":2392,"name":"A comic series","volume":2}}""", MetronIssue::class.java).catalog()
        assertEquals("The Beginning", issue.officialTitle())
        assertEquals(2, issue.series?.volume)
        assertEquals("A comic series", SavedSeries(metronId = 2392, title = "A comic series")
            .withMetadata(CatalogSeries(2392, "Series #2392")).title)
        assertEquals("Issue title unavailable", "Issue #42".issueLabel())
    }

    @Test fun emptyAndLargeBackupsRoundTripWithoutLostFields() {
        listOf(backup(), backup(List(10_000) { SavedIssue(id = "issue-$it", title = "Edição $it") })).forEach { data ->
            val json = StringWriter().also { writeBackup(data, it) }.toString()
            assertEquals(data, readBackup(json.byteInputStream()))
        }
    }

    @Test fun invalidStructureOrReferencesAreRejected() {
        val valid = StringWriter().also { writeBackup(backup(), it) }.toString()
        listOf("{}", valid.replace("\"schemaVersion\":2", "\"schemaVersion\":3"), valid.replace("\"issues\":[]", "\"issues\":[{}]")).forEach {
            assertThrows(Exception::class.java) { readBackup(it.byteInputStream()) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateBackup(backup().copy(events = listOf(ReadingEvent(issueId = "missing"))))
        }
    }

    @Test fun csvIncludesRereadsDateVolumeFavoriteAndNumericStatistics() {
        val issue = SavedIssue(id = "issue", title = "=1+1", metronId = 3, metronSeriesId = 4, number = "5",
            publicationDate = "2000-01-02", status = ReadingStatus.COMPLETED, rating = 0)
        val data = backup(listOf(issue)).copy(series = listOf(SavedSeries(metronId = 4, title = "Época", volume = 2, favorite = true, issueCount = 1)),
            events = listOf(ReadingEvent(issueId = issue.id, readDate = "2024-01-01"), ReadingEvent(issueId = issue.id, readDate = "2024-01-01", reread = true)))
        val csv = StringWriter().also { writeReadingCsv(data, it) }.toString()
        assertTrue(csv.contains("'=1+1"))
        assertTrue(csv.contains("\"Época\",\"2\",\"5\",\"2000-01-02\""))
        assertEquals(3, csv.lineSequence().count { it.isNotBlank() })
        val stats = StringWriter().also { writeStatisticsCsv(data, it) }.toString()
        assertTrue(stats.contains("\"week_start_monday\",\"2024-01-01\",\"\",\"2\""))
        assertTrue(stats.contains("\"completed_series\",\"2024-01-01\",\"Época\",\"1\""))
    }
}
