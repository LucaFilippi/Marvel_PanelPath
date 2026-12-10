package com.lucafilippi.panelpath.data

import java.time.*
import kotlin.random.Random

internal enum class ReminderKind { SMART, EVENING }

internal object ReminderPolicy {
    val spacing: Duration = Duration.ofHours(2)
    val deliveryWindow: Duration = Duration.ofMinutes(90)

    fun hasUnmetGoal(goals: List<ReadingGoal>, completed: Int) = goals.any { completed < it.target }

    fun eveningMinute(random: Random = Random.Default) = random.nextInt(18 * 60 + 45, 22 * 60 + 36)

    fun habitualTime(samples: List<ReadingHabit>, now: ZonedDateTime): LocalTime? {
        val start = now.toLocalDate().minusDays(29)
        val instantsByHour = samples.asSequence()
            .map { Instant.ofEpochMilli(it.recordedAt).atZone(now.zone) }
            .filter { it.toLocalDate() >= start && !it.isAfter(now) }
            .groupBy { it.hour }
        // Count distinct days so completing several issues together does not outweigh a habit.
        val daysByHour = instantsByHour.mapValues { (_, times) -> times.map { it.toLocalDate() }.toSet().size }
        val ranked = daysByHour.entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        if (best.value < 3 || (ranked.getOrNull(1)?.value ?: 0) == best.value) return null
        val minutes = instantsByHour.getValue(best.key).groupBy { it.toLocalDate() }.values
            .map { day -> day.map { it.minute }.sorted().let { it[it.size / 2] } }.sorted()
        return LocalTime.of(best.key, minutes[minutes.size / 2]).minusMinutes(15)
            .let { if (best.key == 0 && it.hour == 23) LocalTime.MIDNIGHT else it }
    }

    fun canSend(alreadySent: Boolean, lastSent: Instant?, now: Instant): Boolean =
        !alreadySent && (lastSent == null || Duration.between(lastSent, now) >= spacing)

    fun isDue(scheduled: ZonedDateTime, now: ZonedDateTime) =
        scheduled.zone == now.zone && scheduled.toLocalDate() == now.toLocalDate() &&
            !now.isBefore(scheduled) && Duration.between(scheduled, now) <= deliveryWindow

    fun messageIndex(previous: Int, random: Random = Random.Default): Int {
        if (previous !in 0..4) return random.nextInt(5)
        return random.nextInt(4).let { if (it >= previous) it + 1 else it }
    }
}
