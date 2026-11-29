package com.lucafilippi.panelpath.data

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ReadingMetricsTest {
    private val today = LocalDate.of(2026, 11, 29)
    private fun event(day: String?, issue: String = "one", id: String = java.util.UUID.randomUUID().toString(), time: String? = null, reread: Boolean = false) =
        ReadingEvent(id = id, issueId = issue, readDate = day, readTime = time, reread = reread)

    @Test fun separatesUniqueIssuesFromReadingVolumeAndIgnoresDuplicateIds() {
        val first = event("2026-11-28", id = "first")
        val all = listOf(first, first, event("2026-11-29", reread = true), event(null, issue = "unknown"))
        val result = calculateReadingMetrics(all, ReadingWindow(today.minusDays(1), today), today, true)
        assertEquals(3, result.total); assertEquals(2, result.unique); assertEquals(1, result.unknownDates)
        assertEquals(1.0, result.dailyAverage, 0.001)
    }

    @Test fun noFutureDaysInCurrentMonthAndZeroDaysRemainInDenominator() {
        val now = LocalDate.of(2026, 11, 3)
        val window = readingWindow(ReadingRange.MONTH, now, null)
        assertEquals(3L, window.days)
        val result = calculateReadingMetrics(listOf(event("2026-11-01")), window, now)
        assertEquals(1.0 / 3, result.dailyAverage, 0.0001)
        assertEquals(2L, result.inactiveDays); assertEquals(1, result.activeDays)
    }

    @Test(expected = IllegalArgumentException::class) fun futureWindowsAreRejected() {
        calculateReadingMetrics(emptyList(), ReadingWindow(today, today.plusDays(1)), today)
    }

    @Test fun yearAndLeapMonthBoundaries() {
        val leap = readingWindow(ReadingRange.PREVIOUS_MONTH, LocalDate.of(2024, 3, 10), null)
        assertEquals(29L, leap.days)
        val previous = readingWindow(ReadingRange.PREVIOUS_MONTH, LocalDate.of(2027, 1, 1), null)
        assertEquals(LocalDate.of(2026, 12, 1), previous.start)
        assertEquals(LocalDate.of(2026, 12, 31), previous.end)
        assertEquals(LocalDate.of(2025, 12, 29), weekStart(LocalDate.of(2026, 1, 1)))
    }

    @Test fun weeklyAndMonthlyBucketsRespectSelectedDates() {
        val window = ReadingWindow(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 2))
        val result = calculateReadingMetrics(listOf(event("2026-10-31"), event("2026-11-01"), event("2026-11-02")), window, today)
        assertEquals(listOf(1.0, 2.0), result.monthly.map { it.value })
        assertEquals(listOf(2.0, 1.0), result.weekly.map { it.value })
        assertEquals(3.0, result.cumulative.last().value, 0.001)
    }

    @Test fun movingAverageIncludesInactiveDaysAndUsesElapsedObservationDays() {
        val start = today.minusDays(9)
        val result = calculateReadingMetrics(listOf(event(start.toString())), ReadingWindow(start, today), today)
        assertEquals(1.0, result.moving7.first().value, 0.001)
        assertEquals(0.0, result.moving7.last().value, 0.001)
        assertEquals(0.1, result.moving30.last().value, 0.001)
    }

    @Test fun streakAllowsYesterdayUntilTodayEndsAndHandlesRereads() {
        val all = listOf(event("2026-11-26"), event("2026-11-27"), event("2026-11-28"), event("2026-11-28", reread = true))
        val result = calculateReadingMetrics(all, ReadingWindow(today.minusDays(5), today), today)
        assertEquals(3L, result.currentStreak!!.days)
        assertEquals(LocalDate.of(2026, 11, 26), result.currentStreak!!.start)
        val ended = calculateReadingMetrics(all.dropLast(2), ReadingWindow(today.minusDays(5), today), today)
        assertNull(ended.currentStreak)
    }

    @Test fun emptyDataDoesNotCreateDatesOrDivideByZero() {
        val result = calculateReadingMetrics(emptyList(), ReadingWindow(today, today), today)
        assertEquals(0, result.total); assertEquals(0.0, result.dailyAverage, 0.0)
        assertEquals(0.0, result.perActiveDay, 0.0); assertNull(result.comparison.percent)
        assertNull(forecastDate(3, 0.0, today)); assertEquals(today, forecastDate(0, 0.0, today))
    }

    @Test fun exactDatesAndOptionalTimesAreUsedOnlyWhenKnown() {
        val events = listOf(event("2026-11-29", time = "20:12:00"), event("2026-11-29"), event(null, time = "11:00"))
        val result = calculateReadingMetrics(events, ReadingWindow(today, today), today, true)
        assertEquals(mapOf(20 to 1), result.hours)
        assertEquals(2.0, result.weekdayAverages[DayOfWeek.SUNDAY]!!, 0.001)
    }

    @Test fun filtersUseCanonicalSeriesIdsAndMembership() {
        val issue = SavedIssue(id = "one", title = "Comic", metronSeriesId = 5, publisher = "Marvel")
        val event = event("2026-11-29", reread = true)
        assertTrue(ReadingSelection("metron:5", setOf("one"), "Marvel", true).matches(event, issue))
        assertFalse(ReadingSelection("metron:6").matches(event, issue))
        assertFalse(ReadingSelection(sagaIssueIds = emptySet()).matches(event, issue))
        assertFalse(ReadingSelection(reread = false).matches(event, issue))
    }

    @Test fun comparisonHasAbsoluteAndPercentageChangesAndZeroBaseIsAbsent() {
        val a = ReadingWindow(today, today)
        val events = listOf(event(today.toString()), event(today.toString()), event(today.minusDays(1).toString()))
        val comparison = compareReadings(events, a, a.previous())
        assertEquals(1, comparison.difference); assertEquals(100.0, comparison.percent!!, 0.001)
        assertNull(compareReadings(emptyList(), a, a.previous()).percent)
    }

    @Test fun goalsRenewOnCalendarBoundariesAndProjectSafely() {
        val goal = ReadingGoal(name = "Monthly", period = "MONTHLY", target = 10, createdDate = "2026-11-01")
        val progress = goalProgress(goal, listOf(event("2026-11-29"), event("2026-10-31")), today, 2.0)
        assertEquals(1, progress.completed); assertEquals(9, progress.remaining)
        assertEquals(2L, progress.daysLeft); assertEquals(4.5, progress.requiredDaily, 0.001)
        assertEquals(today.plusDays(5), progress.projectedDate)
        val lifetime = goal.copy(period = "LIFETIME")
        assertEquals(2, goalProgress(lifetime, listOf(event(null), event("2026-11-29")), today, 0.0).completed)
        assertEquals(Long.MAX_VALUE, goalProgress(lifetime, emptyList(), today, 0.0).daysLeft)
    }

    @Test fun forecastsUseChosenReferenceAndDoNotTreatMissingHistoryAsFutureActivity() {
        val all = listOf(event(today.toString()), event(today.minusDays(6).toString()), event(today.minusDays(20).toString()))
        val window = ReadingWindow(today.minusDays(29), today)
        assertEquals(2.0 / 7, readingPace(all, window, 7, today), 0.001)
        assertEquals(3.0 / 30, readingPace(all, window, 30, today), 0.001)
        assertEquals(0.0, readingPace(all, ReadingWindow(today.minusMonths(2), today.minusMonths(1)), 7, today), 0.0)
        assertNull(forecastDate(5, Double.NaN, today))
    }

    @Test fun legacyDashboardMonthlyActivityUsesAllReadingEvents() {
        val issue = SavedIssue(id = "one", title = "One", status = ReadingStatus.COMPLETED)
        val events = listOf(event("2026-11-01"), event("2026-11-29", reread = true), event(null))
        val result = readingSnapshot(listOf(issue), emptyList(), emptyList(), emptyList(), emptyList(), events)
        assertEquals(2, result.byMonth.single().count)
        assertEquals(1, result.missingCompletionDates)
    }

    @Test fun forecastTargetsIncludeManualSeriesAndDeduplicateLibraryMembership() {
        val first = SavedIssue(id = "first", title = "First", metronSeriesId = 8, number = "1", status = ReadingStatus.COMPLETED)
        val next = first.copy(id = "next", number = "2", status = ReadingStatus.WANT_TO_READ)
        val manual = SavedIssue(id = "manual", title = "Manual", series = "Local series")
        val series = listOf(SavedSeries(metronId = 8, title = "Catalog", issueCount = 3))
        val issues = listOf(first, next, next, manual)
        val targets = readingTargets(issues, series)
        assertEquals(2, targets.size)
        assertEquals(2, targets.single { it.key == "metron:8" }.remaining)
        assertFalse(targets.single { it.key != "metron:8" }.totalKnown)
        assertEquals(3, libraryPendingReadings(issues, series))
        assertEquals(1, libraryPendingReadings(issues, series, sagaIds = setOf("next")))
    }
}
