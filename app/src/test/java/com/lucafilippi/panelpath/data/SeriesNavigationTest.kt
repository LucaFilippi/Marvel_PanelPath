package com.lucafilippi.panelpath.data

import org.junit.Assert.*
import org.junit.Test

class SeriesNavigationTest {
    private val series = SavedSeries(metronId = 1963, title = "Amazing Spider-Man")
    private fun issue(n: Int, read: Boolean = false) = SavedIssue(
        title = "Book $n", metronSeriesId = series.metronId, metronId = n, number = "$n",
        status = if (read) ReadingStatus.COMPLETED else ReadingStatus.WANT_TO_READ,
        completedAt = if (read) n.toLong() else null
    )
    private fun page(range: IntRange) = range.map { CatalogIssue(it, CatalogIssueSeries(1963), "$it") }
    private fun nav(local: List<SavedIssue>, remote: List<CatalogIssue> = emptyList(), more: Boolean = false) =
        seriesNavigation(series, local, remote, null, more, !more)

    @Test fun followsLatestReadingAndWrapsToGaps() {
        val last = issue(119, true)
        val rows = listOf(issue(121, true).copy(completedAt = 1), last, issue(118), issue(120))
        val result = nav(rows)
        assertEquals("#119", result.last?.label)
        assertEquals("#120", result.next?.label)
        assertEquals("#118", nav(rows + issue(122, true)).next?.label)
        assertEquals("#119", nav(listOf(issue(118, true), issue(119))).next?.label)
    }

    @Test fun datesOverrideNumberResetsAndKeepSpecials() {
        val names = listOf("119", "119.5", "Annual", "1")
        val remote = page(1..4).mapIndexed { i, it -> it.copy(number = names[i], coverDate = "2025-0${i+1}-01") }
        val result = nav(listOf(issue(2, true).copy(number = "119.5")), remote.reversed())
        assertEquals(names, result.rows.map { it.number })
        assertEquals("#Annual", result.next?.label)
        assertEquals(names, nav(emptyList(), remote.map { it.copy(coverDate = null) }).rows.map { it.number })
    }

    @Test fun handlesDecimalAndSuffixWithoutDates() {
        val rows = listOf("120", "119.5", "119", "119A", "119.25").mapIndexed { i, number ->
            issue(i + 1).copy(number = number)
        }
        assertEquals(listOf("119", "119A", "119.25", "119.5", "120"), nav(rows).rows.map { it.number })
    }

    @Test fun waitsForPageContainingSuccessorAndIgnoresRelaunch() {
        val saved = listOf(issue(119, true), issue(200), issue(120, true).copy(metronSeriesId = 2018))
        assertTrue(nav(saved, page(1..30), true).needsPage)
        assertTrue(nav(saved, page(1..119), true).needsPage)
        val result = nav(saved, page(1..150), true)
        assertEquals("#120", result.next?.label)
        assertEquals(151, result.rows.size)
        assertEquals(1, result.completed)
    }

    @Test fun noFalseCompletionOrDuplicateAcrossCatalogs() {
        val read = issue(1, true).copy(gcdId = 44)
        val remote = listOf(CatalogIssue(ComicProvider.GCD.key(44), number = "1"))
        assertFalse(seriesNavigation(series, listOf(read), remote, 2, false, false).finished)
        assertFalse(nav(emptyList()).finished)
        assertEquals(1, nav(listOf(read), remote).rows.size)
        assertTrue(nav(listOf(read), remote).finished)
        assertEquals("#1", nav(emptyList(), remote).next?.label)
    }

    @Test fun largeSeriesUsesOneRowPerIssue() {
        val rows = nav((1..1999).map { issue(it, true) }, page(1..2000))
        assertEquals(1999, rows.nextIndex)
        assertEquals("#2000", rows.next?.label)
        assertEquals(2000, rows.total)
    }
}
