package com.lucafilippi.panelpath.data

import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter

class CatalogDataTest {
    @Test fun catalogKeysKeepLegacyIdsAndSeparateOverlappingProviderIds() {
        val keys = ComicProvider.entries.map { it.key(123) }
        assertEquals(123, keys.first())
        assertEquals(3, keys.distinct().size)
        keys.zip(ComicProvider.entries).forEach { (key, provider) ->
            assertEquals(provider, ComicProvider.fromKey(key))
            assertEquals(123, provider.externalId(key))
        }
    }

    @Test fun fallsBackInOrderAfterAuthenticationAndRateFailuresAndStopsAfterSuccess() = runBlocking {
        val attempted = mutableListOf<ComicProvider>()
        val result = searchInOrder(ComicProvider.entries, { true }) {
            attempted.add(it)
            when (it) {
                ComicProvider.METRON -> ApiResult.Failure("credentials", reason = ProviderError.AUTHENTICATION)
                ComicProvider.GCD -> ApiResult.Failure("limit", reason = ProviderError.RATE_LIMIT)
                ComicProvider.COMIC_VINE -> ApiResult.Success(listOf("issue"))
            }
        }
        assertEquals(ComicProvider.entries, attempted)
        assertEquals(ComicProvider.COMIC_VINE, result?.provider)
        assertEquals(ComicProvider.METRON, result?.switchedFrom)
    }

    @Test fun unconfiguredProvidersAreSkippedAndEmptyResultsDoNotFanOut() = runBlocking {
        val attempted = mutableListOf<ComicProvider>()
        val result = searchInOrder(ComicProvider.entries, { it != ComicProvider.METRON }) {
            attempted.add(it)
            ApiResult.Success(emptyList<CatalogIssue>())
        }
        assertEquals(listOf(ComicProvider.GCD), attempted)
        assertEquals(ApiResult.Success(emptyList<CatalogIssue>()), result?.result)
        assertNull(searchInOrder<CatalogIssue>(ComicProvider.entries, { false }) { error("Unexpected call") })
    }

    @Test fun reportsAllProvidersUnavailableWithoutRepeatingAnAttempt() = runBlocking {
        val attempts = mutableListOf<ComicProvider>()
        val failure = ApiResult.Failure("offline", true)
        val outcome = searchInOrder(ComicProvider.entries + ComicProvider.GCD, { true }) {
            attempts.add(it)
            failure
        }
        assertEquals(ComicProvider.entries, attempts)
        assertEquals(failure, outcome?.result)
    }

    @Test fun requestBudgetsRespectBothWindowsAndRetryAfter() {
        val budget = RequestBudget(listOf(Quota(2, 60_000), Quota(3, 86_400_000)))
        budget.record(100)
        budget.record(200)
        assertEquals(60_100L, budget.waitUntil(300))
        assertNull(budget.waitUntil(60_200))
        budget.record(60_200)
        assertEquals(86_400_100L, budget.waitUntil(70_000))
        assertEquals(6_000L, retryTime("5", 1_000))
        assertEquals(60_000L, retryTime("Thu, 01 Jan 1970 00:01:00 GMT", 1_000))
    }

    @Test fun gcdCatalogUsesApprovedPublishersAndToleratesMissingMetadata() {
        fun row(src: String) = JsonParser.parseString(src).asJsonObject
        val series = row("""{
            "api_url":"https://www.comics.org/api/series/1570/",
            "name":"The Amazing Spider-Man","year_began":1963,
            "publisher":"https://www.comics.org/api/publisher/78/",
            "active_issues":["https://www.comics.org/api/issue/17568/"],
            "issue_descriptors":["1"]
        }""")
        val parent = requireNotNull(gcdSeries(series))
        val issue = gcdIssuePreviews(series, parent).single()
        assertEquals("1", issue.number)
        assertEquals(1963, issue.series?.yearBegan)
        assertNull(issue.image)
        val dc = gcdSeries(series.deepCopy().apply {
            addProperty("publisher", "https://www.comics.org/api/publisher/54/")
        })
        assertEquals(Universe.DC, publisherUniverse(dc?.publisher?.name))
        assertNull(gcdSeries(series.deepCopy().apply {
            addProperty("publisher", "https://www.comics.org/api/publisher/999999/")
        }))
        val dcVolume = vineSeries(row("""{"id":10,"name":"Batman","publisher":{"id":10,"name":"DC Comics"}}"""))
        assertEquals(Universe.DC, publisherUniverse(dcVolume?.publisher?.name))
        assertNull(gcdExternalId("https://other.example/api/issue/17568/", "issue"))
        assertEquals("Amazing Spider-Man" to "1", splitIssueQuery("Amazing Spider-Man #1"))
    }

    @Test fun multProviderBackupRoundTripsAndOldFormatRemainsReadable() {
        fun backup(issue: SavedIssue) = PanelBackup(appVersion = "1.0.1-beta", issues = listOf(issue),
            series = emptyList(), sagas = emptyList(), entries = emptyList(), tracked = emptyList(),
            events = emptyList(), goals = emptyList(), preferences = BackupPreferences())
        fun roundTrip(data: PanelBackup): PanelBackup {
            val written = StringWriter().also { writeBackup(data, it) }.toString()
            assertFalse(written.contains("credentials"))
            return readBackup(written.byteInputStream())
        }
        val multi = backup(SavedIssue(title = "Issue", source = SourceType.GCD, metronId = ComicProvider.GCD.key(7),
            linkedMetronId = 123, gcdId = 7, comicVineId = 909, seriesStartYear = 1963, coverVariant = "Cover B"))
        assertEquals(multi, roundTrip(multi))
        val old = backup(SavedIssue(title = "Old", source = SourceType.METRON, metronId = 123)).copy(schemaVersion = 1)
        assertEquals(old, roundTrip(old))
    }
}
