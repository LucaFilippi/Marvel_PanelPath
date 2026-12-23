package com.lucafilippi.panelpath.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class GlobalReadingTest {
    private val today = LocalDate.of(2026, 5, 15)
    private val goal = ReadingGoal(id = "same", name = "Read", period = "DAILY", target = 5, createdDate = "2026-01-01")
    private fun readings(vararg offsets: Int) = offsets.mapIndexed { i, days ->
        ReadingEvent(id = "legacy:$i", issueId = "book:$i", readDate = today.minusDays(days.toLong()).toString())
    }

    @Test fun sharedCountsAndGoalsPreserveCollidingLocalIds() {
        val marvel = readings(0, 0)
        val dc = readings(0, 0, 0)
        val window = ReadingWindow(today, today)
        assertEquals(2, calculateReadingMetrics(globalEvents(marvel, emptyList()), window, today).total)
        assertEquals(3, calculateReadingMetrics(globalEvents(emptyList(), dc), window, today).total)
        val all = globalEvents(marvel, dc)
        val metrics = calculateReadingMetrics(all, window, today)
        assertEquals(5, metrics.unique)
        assertEquals(5, metrics.total)
        assertEquals("legacy:0", all.last { it.issueId.localReadingId() == "book:0" }.id.localReadingId())
        for (period in GoalPeriod.entries) {
            val progress = goalProgress(goal.copy(period = period.name), all, today, 1.0)
            assertEquals(5, progress.completed)
            assertEquals(100.0, progress.percent, 0.0)
        }
        assertFalse(ReminderPolicy.hasUnmetGoal(listOf(goal), metrics.total))
    }

    @Test fun alternatingAndDcOnlyDaysContinueTheSameStreak() {
        val events = globalEvents(readings(5, 3), readings(4, 2, 1, 0, 0))
        val result = calculateReadingMetrics(events, ReadingWindow(today.minusDays(30), today), today)
        assertEquals(6L, result.currentStreak?.days)
        assertEquals(6L, result.streaks.maxOf { it.days })
        assertEquals(6, result.activeDays)
    }

    @Test fun migrationUnifiesIdenticalGoalsAndKeepsDistinctChoices() {
        assertEquals(listOf(goal), globalGoals(emptyList(), listOf(goal)).active)
        assertEquals(listOf(goal), globalGoals(listOf(goal), listOf(goal.copy(id = "other"))).active)
        val weekly = goal.copy(id = "weekly", period = "WEEKLY")
        val state = globalGoals(listOf(goal), listOf(weekly, goal.copy(target = 8)))
        assertEquals(setOf("DAILY"), state.conflicts)
        assertEquals(listOf(weekly), state.active)
        assertEquals(3, state.selected(state.choices.toSet()).distinctBy { it.id }.size)
        assertEquals(setOf(5, 8), state.selected(state.choices.filter { it.home == Universe.DC }.toSet()).map { it.target }.toSet())
    }
}
