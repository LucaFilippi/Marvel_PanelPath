package com.lucafilippi.panelpath.data

import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

// IDs are unique within a Room file. Qualify only the in-memory analytics projection.
internal fun Universe.readingKey(id: String) = "$name:$id"
internal fun String.readingUniverse() = Universe.valueOf(substringBefore(':'))
internal fun String.localReadingId() = substringAfter(':')

internal fun globalEvents(marvel: List<ReadingEvent>, dc: List<ReadingEvent>): List<ReadingEvent> {
    fun scoped(home: Universe, events: List<ReadingEvent>) = events.map {
        it.copy(id = home.readingKey(it.id), issueId = home.readingKey(it.issueId))
    }
    return scoped(Universe.MARVEL, marvel) + scoped(Universe.DC, dc)
}

internal data class GoalChoice(val home: Universe, val goal: ReadingGoal)

internal data class GlobalGoals(val choices: List<GoalChoice>, val conflicts: Set<String>) {
    val active = choices.filter { it.goal.period !in conflicts }.map { it.goal }

    fun selected(keep: Set<GoalChoice>): List<ReadingGoal> {
        val ids = mutableSetOf<String>()
        return choices.filter { it.goal.period !in conflicts || it in keep }.map { (home, goal) ->
            var id = goal.id
            while (!ids.add(id)) id = UUID.nameUUIDFromBytes(home.readingKey(id).toByteArray()).toString()
            goal.copy(id = id)
        }
    }
}

internal fun globalGoals(marvel: List<ReadingGoal>, dc: List<ReadingGoal>): GlobalGoals {
    fun ReadingGoal.config() = copy(id = "", createdDate = "")
    val choices = marvel.map { GoalChoice(Universe.MARVEL, it) }.toMutableList()
    val conflicts = mutableSetOf<String>()
    val unmatched = marvel.toMutableList()
    for (goal in dc) {
        val match = unmatched.firstOrNull { it.config() == goal.config() }
        if (match != null) {
            unmatched.remove(match)
            continue
        }
        choices += GoalChoice(Universe.DC, goal)
        if (marvel.any { it.period == goal.period }) conflicts += goal.period
    }
    for (goal in unmatched) {
        if (dc.any { it.period == goal.period }) conflicts += goal.period
    }
    return GlobalGoals(choices, conflicts)
}

internal class GlobalReading(private val database: (Universe) -> PanelDatabase) {
    private val marvel get() = database(Universe.MARVEL).readings()
    private val dc get() = database(Universe.DC).readings()
    val events get() = combine(marvel.observeEvents(), dc.observeEvents(), ::globalEvents)
    val goals get() = combine(marvel.observeGoals(), dc.observeGoals(), ::globalGoals)
    val historyIssues get() = combine(
        marvel.observeHistoryIssues(), dc.observeHistoryIssues()
    ) { m, d ->
        m.associateBy { Universe.MARVEL.readingKey(it.id) } + d.associateBy { Universe.DC.readingKey(it.id) }
    }

    private val goalLog by lazy { ReadingLogRepository(database(Universe.MARVEL)) }
    suspend fun saveGoal(goal: ReadingGoal) = goalLog.saveGoal(goal)
    suspend fun deleteGoal(id: String) = goalLog.deleteGoal(id)

    suspend fun dailyGoals(day: String) = globalGoals(
        database(Universe.MARVEL).backup().goals(), database(Universe.DC).backup().goals()
    ).active.filter {
        it.enabled && it.period == GoalPeriod.DAILY.name && it.createdDate <= day &&
            (it.deadline == null || it.deadline >= day)
    }
    suspend fun countOn(day: String) = marvel.countOn(day) + dc.countOn(day)
    suspend fun recentHabits(since: Long) = marvel.recentHabits(since) + dc.recentHabits(since)

    suspend fun edit(key: String, date: LocalDate, time: LocalTime?) =
        ReadingLogRepository(database(key.readingUniverse())).edit(key.localReadingId(), date, time)
    suspend fun delete(key: String) =
        ReadingLogRepository(database(key.readingUniverse())).delete(key.localReadingId())
}
