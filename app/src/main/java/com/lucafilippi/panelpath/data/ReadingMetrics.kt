package com.lucafilippi.panelpath.data

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil

data class ReadingWindow(val start: LocalDate, val end: LocalDate) {
    init { require(!end.isBefore(start)) }
    val days: Long get() = ChronoUnit.DAYS.between(start, end) + 1
    operator fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)
    fun previous() = ReadingWindow(start.minusDays(days), start.minusDays(1))
}
enum class ReadingRange(val label: String) {
    TODAY("Hoje"), SEVEN("Últimos 7 dias"), THIRTY("Últimos 30 dias"), MONTH("Este mês"),
    PREVIOUS_MONTH("Mês anterior"), NINETY("Últimos 90 dias"), YEAR("Este ano"), ALL("Todo o período"), CUSTOM("Personalizado")
}
fun readingWindow(range: ReadingRange, today: LocalDate, earliest: LocalDate?, custom: ReadingWindow? = null): ReadingWindow = when (range) {
    ReadingRange.TODAY -> ReadingWindow(today, today)
    ReadingRange.SEVEN -> ReadingWindow(today.minusDays(6), today)
    ReadingRange.THIRTY -> ReadingWindow(today.minusDays(29), today)
    ReadingRange.MONTH -> ReadingWindow(today.withDayOfMonth(1), today)
    ReadingRange.PREVIOUS_MONTH -> today.minusMonths(1).let { ReadingWindow(it.withDayOfMonth(1), it.withDayOfMonth(it.lengthOfMonth())) }
    ReadingRange.NINETY -> ReadingWindow(today.minusDays(89), today)
    ReadingRange.YEAR -> ReadingWindow(today.withDayOfYear(1), today)
    ReadingRange.ALL -> ReadingWindow(earliest?.coerceAtMost(today) ?: today, today)
    ReadingRange.CUSTOM -> custom ?: ReadingWindow(today, today)
}
fun ReadingEvent.date(): LocalDate? = readDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
fun seriesIdentity(issue: SavedIssue): String = issue.metronSeriesId?.let { "metron:$it" }
    ?: "local:${issue.series.ifBlank { issue.title }.searchKey()}:${issue.year ?: "?"}"

data class ReadingSelection(val seriesKey: String? = null, val sagaIssueIds: Set<String>? = null,
    val publisher: String? = null, val reread: Boolean? = null) {
    fun matches(event: ReadingEvent, issue: SavedIssue?): Boolean = issue != null &&
        (seriesKey == null || seriesIdentity(issue) == seriesKey) &&
        (sagaIssueIds == null || issue.id in sagaIssueIds) &&
        (publisher == null || issue.publisher == publisher) && (reread == null || event.reread == reread)
}
data class ReadingPoint(val date: LocalDate, val value: Double)
data class ReadingStreak(val start: LocalDate, val end: LocalDate) { val days: Long get() = ChronoUnit.DAYS.between(start, end) + 1 }
data class PeriodComparison(val current: Int, val previous: Int) {
    val difference get() = current - previous
    val percent: Double? get() = if (previous == 0) null else difference * 100.0 / previous
}
fun compareReadings(events: List<ReadingEvent>, a: ReadingWindow, b: ReadingWindow): PeriodComparison =
    PeriodComparison(events.count { it.date()?.let { date -> date in a } == true }, events.count { it.date()?.let { date -> date in b } == true })

data class ReadingMetrics(
    val events: List<ReadingEvent>, val window: ReadingWindow, val daily: List<ReadingPoint>,
    val weekly: List<ReadingPoint>, val monthly: List<ReadingPoint>, val yearly: List<ReadingPoint>,
    val cumulative: List<ReadingPoint>, val moving7: List<ReadingPoint>, val moving30: List<ReadingPoint>,
    val unique: Int, val unknownDates: Int, val activeDays: Int, val dailyAverage: Double,
    val weekdayAverages: Map<DayOfWeek, Double>, val hours: Map<Int, Int>, val streaks: List<ReadingStreak>,
    val currentStreak: ReadingStreak?, val comparison: PeriodComparison
) {
    val total get() = events.size
    val inactiveDays get() = (window.days - activeDays).coerceAtLeast(0)
    val weeklyAverage get() = dailyAverage * 7
    val monthlyAverage get() = dailyAverage * 30.4375
    val activePercent get() = activeDays * 100.0 / window.days
    val perActiveDay get() = if (activeDays == 0) 0.0 else daily.sumOf { it.value } / activeDays
    fun countIn(range: ReadingWindow) = daily.filter { it.date in range }.sumOf { it.value }.toInt()
}

internal fun readingStreaks(dates: List<LocalDate>, today: LocalDate): List<ReadingStreak> {
    val streaks = mutableListOf<ReadingStreak>()
    dates.filter { it <= today }.distinct().sorted().forEach { date ->
        val last = streaks.lastOrNull()
        if (last != null && last.end.plusDays(1) == date) streaks[streaks.lastIndex] = last.copy(end = date)
        else streaks += ReadingStreak(date, date)
    }
    return streaks
}

internal fun List<ReadingStreak>.current(today: LocalDate) = lastOrNull()?.takeIf { it.end == today || it.end == today.minusDays(1) }

fun calculateReadingMetrics(allEvents: List<ReadingEvent>, window: ReadingWindow, today: LocalDate = LocalDate.now(), includeUnknown: Boolean = false): ReadingMetrics {
    require(!window.end.isAfter(today)) { "O período não pode incluir dias futuros." }
    val source = allEvents.distinctBy { it.id }
    val included = source.filter { it.date()?.let { date -> date in window } ?: includeUnknown }
    val dated = source.mapNotNull { event -> event.date()?.takeIf { !it.isAfter(today) }?.let { it to event } }
    val counts = dated.groupingBy { it.first }.eachCount()
    val daily = generateSequence(window.start) { it.plusDays(1).takeIf { day -> day <= window.end } }
        .map { ReadingPoint(it, (counts[it] ?: 0).toDouble()) }.toList()
    fun aggregate(key: (LocalDate) -> LocalDate) = daily.groupBy { key(it.date) }.map { (date, values) -> ReadingPoint(date, values.sumOf { it.value }) }
    var accumulated = 0.0
    val cumulative = daily.map { accumulated += it.value; ReadingPoint(it.date, accumulated) }
    val prefix = DoubleArray(daily.size + 1)
    daily.forEachIndexed { index, point -> prefix[index + 1] = prefix[index] + point.value }
    fun moving(days: Int) = daily.mapIndexed { index, point ->
        val from = (index - days + 1).coerceAtLeast(0)
        ReadingPoint(point.date, (prefix[index + 1] - prefix[from]) / (index - from + 1))
    }
    val streaks = readingStreaks(daily.filter { it.value > 0 }.map { it.date }, today)
    val current = streaks.current(today)
    val weekday = DayOfWeek.values().associateWith { day -> daily.filter { it.date.dayOfWeek == day }.let { rows -> if (rows.isEmpty()) 0.0 else rows.sumOf { it.value } / rows.size } }
    val hours = included.filter { it.date() != null }.mapNotNull { event -> event.readTime?.let { runCatching { LocalTime.parse(it).hour }.getOrNull() } }.groupingBy { it }.eachCount().toSortedMap()
    val knownCount = daily.sumOf { it.value }
    return ReadingMetrics(included, window, daily, aggregate(::weekStart), aggregate { it.withDayOfMonth(1) }, aggregate { it.withDayOfYear(1) }, cumulative, moving(7), moving(30),
        included.map { it.issueId }.toSet().size, included.count { it.date() == null }, daily.count { it.value > 0 }, knownCount / window.days,
        weekday, hours, streaks, current, compareReadings(source, window, window.previous()))
}

data class GoalProgress(val goal: ReadingGoal, val window: ReadingWindow, val completed: Int, val remaining: Int,
    val daysLeft: Long, val requiredDaily: Double, val projectedDate: LocalDate?) {
    val percent get() = completed * 100.0 / goal.target
}
fun goalProgress(goal: ReadingGoal, events: List<ReadingEvent>, today: LocalDate, pace: Double): GoalProgress {
    val created = LocalDate.parse(goal.createdDate)
    val period = GoalPeriod.valueOf(goal.period)
    val window = when (period) {
        GoalPeriod.DAILY -> ReadingWindow(today, today)
        GoalPeriod.WEEKLY -> ReadingWindow(weekStart(today), weekStart(today).plusDays(6))
        GoalPeriod.MONTHLY -> ReadingWindow(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()))
        GoalPeriod.YEARLY -> ReadingWindow(today.withDayOfYear(1), today.withDayOfYear(today.lengthOfYear()))
        GoalPeriod.LIFETIME -> ReadingWindow(events.mapNotNull { it.date() }.minOrNull()?.coerceAtMost(created) ?: created, goal.deadline?.let(LocalDate::parse) ?: LocalDate.MAX)
    }
    val completed = if (period == GoalPeriod.LIFETIME) events.count { it.date()?.let { date -> date <= today && date in window } ?: true }
        else events.count { it.date()?.let { date -> date <= today && date in window } == true }
    val remaining = (goal.target - completed).coerceAtLeast(0)
    val days = if (window.end == LocalDate.MAX) Long.MAX_VALUE else (ChronoUnit.DAYS.between(today, window.end) + 1).coerceAtLeast(0)
    return GoalProgress(goal, window, completed, remaining, days,
        if (days == 0L || days == Long.MAX_VALUE) 0.0 else remaining.toDouble() / days, forecastDate(remaining, pace, today))
}
fun forecastDate(remaining: Int, pace: Double, today: LocalDate): LocalDate? {
    if (remaining <= 0) return today
    if (!pace.isFinite() || pace <= 0) return null
    val days = ceil(remaining / pace).toLong()
    return runCatching { today.plusDays(days) }.getOrNull()
}
fun readingPace(events: List<ReadingEvent>, window: ReadingWindow, referenceDays: Int, today: LocalDate): Double {
    val start = today.minusDays(referenceDays - 1L).coerceAtLeast(window.start)
    val end = today.coerceAtMost(window.end)
    if (start > end) return 0.0
    return events.count { it.date()?.let { date -> date >= start && date <= end } == true }.toDouble() / (ChronoUnit.DAYS.between(start, end) + 1)
}

data class ReadingTarget(val key: String, val name: String, val remaining: Int, val totalKnown: Boolean)

fun readingTargets(issues: List<SavedIssue>, series: List<SavedSeries>, seriesKey: String? = null,
    sagaIds: Set<String>? = null, publisher: String? = null): List<ReadingTarget> {
    val scoped = issues.distinctBy { it.id }.withCanonicalSeries(series).filter { (seriesKey == null || seriesIdentity(it) == seriesKey) &&
        (sagaIds == null || it.id in sagaIds) && (publisher == null || it.publisher == publisher) }
    val external = series.filter { (seriesKey == null || "metron:${it.metronId}" == seriesKey) &&
        (publisher == null || it.publisher == publisher || scoped.any { issue -> issue.metronSeriesId == it.metronId }) &&
        (sagaIds == null || scoped.any { issue -> issue.metronSeriesId == it.metronId }) }.map { parent ->
        val members = scoped.filter { it.metronSeriesId == parent.metronId }
        val count = parent.issueCount?.takeIf { sagaIds == null && (publisher == null || publisher == parent.publisher) }
        ReadingTarget("metron:${parent.metronId}", parent.title, ((count ?: members.size) - members.count { it.status == ReadingStatus.COMPLETED }).coerceAtLeast(0), count != null)
    }
    val represented = external.map { it.key }.toSet()
    val local = scoped.filter { seriesIdentity(it) !in represented }.groupBy(::seriesIdentity).map { (key, members) ->
        ReadingTarget(key, members.first().series.ifBlank { members.first().title }, members.count { it.status != ReadingStatus.COMPLETED }, false)
    }
    return (external + local).sortedBy { it.name }
}

fun libraryPendingReadings(issues: List<SavedIssue>, series: List<SavedSeries>, seriesKey: String? = null,
    sagaIds: Set<String>? = null, publisher: String? = null): Int {
    val scoped = issues.distinctBy { it.id }.withCanonicalSeries(series).filter { (seriesKey == null || seriesIdentity(it) == seriesKey) &&
        (sagaIds == null || it.id in sagaIds) && (publisher == null || it.publisher == publisher) }
    val parents = series.filter { it.inLibrary && (seriesKey == null || "metron:${it.metronId}" == seriesKey) && (publisher == null || it.publisher == publisher) }
    val parentIds = parents.map { it.metronId }.toSet()
    val known = scoped.count { it.status != ReadingStatus.COMPLETED && (it.inLibrary || it.metronSeriesId in parentIds) }
    val undiscovered = if (sagaIds != null) 0 else parents.sumOf { parent ->
        ((parent.issueCount ?: scoped.count { it.metronSeriesId == parent.metronId }) - scoped.count { it.metronSeriesId == parent.metronId }).coerceAtLeast(0)
    }
    return known + undiscovered
}
