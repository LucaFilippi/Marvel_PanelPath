package com.lucafilippi.panelpath.data

import java.time.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class ReminderPolicyTest {
    private val now = ZonedDateTime.parse("2026-12-09T22:00:00-03:00[America/Sao_Paulo]")
    private fun read(daysAgo: Long, hour: Int, minute: Int): ReadingHabit {
        val at = now.minusDays(daysAgo).withHour(hour).withMinute(minute).toInstant()
        return ReadingHabit(at.toString(), at.toEpochMilli())
    }

    @Test fun habitRequiresThreeDistinctDaysAndAUniqueLeadingHour() {
        val evening = listOf(read(1, 20, 10), read(2, 20, 35), read(3, 20, 45))
        val other = listOf(read(1, 8, 5), read(2, 8, 15), read(3, 8, 20))
        assertNull(ReminderPolicy.habitualTime(List(9) { evening[0] } + evening[1], now))
        assertNull(ReminderPolicy.habitualTime(evening + other, now))
        assertEquals(LocalTime.of(20, 20),
            ReminderPolicy.habitualTime(evening + other.take(2) + read(30, 8, 5) + read(-1, 8, 5), now))
    }

    @Test fun samplesUseTheCurrentDeviceZoneAndNeverMoveAfterMidnightToThePriorDay() {
        val samples = (1L..3L).map { read(it, 0, 5) }
        assertEquals(LocalTime.MIDNIGHT, ReminderPolicy.habitualTime(samples, now))
        assertEquals(LocalTime.of(2, 50), ReminderPolicy.habitualTime(samples, now.withZoneSameInstant(ZoneOffset.UTC)))
    }

    @Test fun schedulesOnlyForAnUnfinishedDailyGoal() {
        val goal = ReadingGoal(name = "Read two", period = GoalPeriod.DAILY.name, target = 2)
        assertFalse(ReminderPolicy.hasUnmetGoal(emptyList(), 0))
        assertTrue(ReminderPolicy.hasUnmetGoal(listOf(goal), 1))
        assertFalse(ReminderPolicy.hasUnmetGoal(listOf(goal), 2))
        assertTrue(ReminderPolicy.hasUnmetGoal(listOf(goal, goal.copy(target = 3)), 2))
    }

    @Test fun delayedAlarmsRespectDateTimeZoneAndDeliveryWindow() {
        val planned = now.minusHours(1)
        assertTrue(ReminderPolicy.isDue(planned, now))
        assertFalse(ReminderPolicy.isDue(planned, now.minusHours(2)))
        assertFalse(ReminderPolicy.isDue(planned, now.plusHours(1)))
        assertFalse(ReminderPolicy.isDue(now.withHour(23), now.plusHours(2)))
        assertFalse(ReminderPolicy.isDue(planned, now.withZoneSameInstant(ZoneOffset.UTC)))
    }

    @Test fun limitsApplyAcrossTypesAndUniversesAndProtectAgainstClockRollback() {
        val instant = now.toInstant()
        assertTrue(ReminderPolicy.canSend(false, null, instant))
        assertFalse(ReminderPolicy.canSend(true, null, instant))
        assertFalse(ReminderPolicy.canSend(false, instant.minusSeconds(7199), instant))
        assertFalse(ReminderPolicy.canSend(false, instant.plusSeconds(1), instant))
        assertTrue(ReminderPolicy.canSend(false, instant.minusSeconds(7200), instant))
    }

    @Test fun eveningDrawStaysWithinRangeAndMessagesNeverRepeatImmediately() {
        val random = Random(19)
        val times = List(1000) { ReminderPolicy.eveningMinute(random) }
        assertTrue(times.all { it in 1125..1355 })
        assertTrue(times.distinct().size > 200)
        for (previous in 0..4) {
            val messages = List(100) { ReminderPolicy.messageIndex(previous, random) }.toSet()
            assertEquals((0..4).toSet() - previous, messages)
        }
    }
}
