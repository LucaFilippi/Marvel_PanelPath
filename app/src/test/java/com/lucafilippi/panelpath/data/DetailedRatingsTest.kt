package com.lucafilippi.panelpath.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.StringWriter
import org.junit.Assert.*
import org.junit.Test

class DetailedRatingsTest {
    private val first = SavedIssue(id = "a", title = "First", series = "Run", metronSeriesId = 42,
        year = 1980, coverRating = 5, artworkRating = 2, image = "cover-A", coverVariant = "A")
    private val second = first.copy(id = "b", title = "Second", coverRating = 3, artworkRating = 5)
    private val third = SavedIssue(id = "c", title = "Other", publisher = "DC", coverRating = 0)
    private val issues = listOf(first, second, third, SavedIssue(id = "d", title = "Unrated"))
    private val series = listOf(SavedSeries(metronId = 42, title = "Run", publisher = "Marvel"))
    private val events = listOf(
        ReadingEvent(issueId = "a", readDate = "2025-12-31"),
        ReadingEvent(issueId = "a", readDate = "2026-01-01", reread = true),
        ReadingEvent(issueId = "a", readDate = "2026-01-02", reread = true),
        ReadingEvent(issueId = "b", readMonth = "2026-02"),
        ReadingEvent(issueId = "c", readDate = "2025-12-31"),
        ReadingEvent(issueId = "d", readDate = "2026-01-01"))
    private val data = PanelBackup(appVersion = "2.6.0-beta", issues = issues, series = series, events = events,
        entries = emptyList(), sagas = emptyList(), tracked = emptyList(), goals = emptyList(), preferences = BackupPreferences())

    @Test fun wrappedUsesReadingYearAndCountsEachCoverOnce() {
        val stats = ratingStatistics(issues, series, events, 2026)
        assertEquals(2, stats.ratedCovers)
        assertEquals(1, stats.fiveStarCovers)
        assertEquals(4.0, stats.averageCoverRating)
        assertEquals(listOf(first, second), stats.topCovers)
        assertEquals(4.0, stats.topCoverSeries.single().average)
        assertEquals(mapOf("Marvel" to 4.0), stats.byPublisher)
        assertEquals(0.5, stats.averageDifference)
        assertEquals(first, stats.standoutCovers.single().issue)
        assertEquals(second, stats.standoutInteriors.single().issue)
        assertNull(stats.averages[RatingCategory.OVERALL])
        assertEquals(2.5, ratingStatistics(issues, series, events, 2025).averageCoverRating)
        assertNull(ratingStatistics(issues, series, events, 2024).averageCoverRating)
    }

    @Test fun allTimeIncludesUnreadAndZeroButSkipsMissingScores() {
        val stats = ratingStatistics(issues + first, series, emptyList())
        assertEquals(3, stats.ratedCovers)
        assertEquals(8.0 / 3, stats.averageCoverRating)
        assertEquals(0.0, stats.byPublisher["DC"])
        assertEquals(2, stats.comparisons.size)
        assertEquals("Run", stats.topCoverSeries.first().title)
        assertEquals(1, readingSnapshot(issues, series, emptyList(), emptyList(), emptyList(),
            category = RatingCategory.COVER).distribution[0])
    }

    @Test fun backupAndLegacyJsonPreserveEventsAndIndependentScores() {
        val json = StringWriter().also { writeBackup(data, it) }.toString()
        assertEquals(data, readBackup(json.byteInputStream()))
        val legacy = JsonParser.parseString(json).asJsonObject
        legacy.getAsJsonArray("issues").forEach { row ->
            listOf("storyRating", "artworkRating", "coverRating").forEach {
                row.asJsonObject.remove(it)
                row.asJsonObject.remove(it + "UpdatedAt")
            }
        }
        val restored = readBackup(legacy.toString().byteInputStream())
        assertTrue(restored.issues.none { it.hasRating })
        assertEquals(events, restored.events)
        assertEquals("A", restored.issues.first().coverVariant)
        assertThrows(IllegalArgumentException::class.java) {
            validateBackup(data.copy(issues = issues.map { it.copy(coverRating = 6) }))
        }
    }

    @Test fun mergeTakesEachNewerScoreAndRespectsExplicitClears() {
        val local = first.copy(rating = 1, storyRating = 4, storyRatingUpdatedAt = 9, coverRatingUpdatedAt = 8)
        val incoming = first.copy(storyRating = 3, storyRatingUpdatedAt = 5, artworkRating = 0,
            artworkRatingUpdatedAt = 4, coverRating = null, coverRatingUpdatedAt = 10)
        val merged = local.mergeRatings(incoming)
        assertEquals(listOf(1, 4, 0, null), RatingCategory.entries.map(merged::score))
        assertNull(merged.mergeRatings(local).coverRating)
        assertEquals(local, local.mergeRatings(SavedIssue(title = "old")))
    }

    @Test fun creditsStaySeparatedAndMetadataDoesNotReplaceSavedCover() {
        val remote = Gson().fromJson("""{"id":7,"credits":[{"name":"A","role":[{"name":"Cover Artist"}]},
            {"name":"B","role":[{"name":"Penciller"}]},{"name":"C","role":[{"name":"Artist"}]}]}""",
            MetronIssue::class.java).catalog()
        val saved = first.withMetadata(remote.copy(variant = "B", image = "cover-B"))
        assertEquals("A", saved.coverVariant)
        assertEquals("cover-A", saved.image)
        assertEquals(listOf(RatingCategory.INTERIOR, null), saved.credits!!.map { it.category() })
        assertEquals(listOf(RatingCategory.COVER, RatingCategory.INTERIOR, null), first.withMetadata(remote).credits!!.map { it.category() })
        assertEquals(5, first.mergeRatings(first.copy(coverVariant = "B", coverRating = 0, coverRatingUpdatedAt = 100)).coverRating)
    }
}
