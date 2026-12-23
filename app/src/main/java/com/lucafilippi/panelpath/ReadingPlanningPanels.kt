@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*
import java.time.*
import java.time.temporal.ChronoUnit

@Composable internal fun ReadingPeriodComparison(events: List<ReadingEvent>, window: ReadingWindow, today: LocalDate) {
    val strings = LocalContext.current.resources
    var aStart by rememberSaveable { mutableStateOf(window.start.toString()) }
    var aEnd by rememberSaveable { mutableStateOf(window.end.toString()) }
    var bStart by rememberSaveable { mutableStateOf(window.previous().start.toString()) }
    var bEnd by rememberSaveable { mutableStateOf(window.previous().end.toString()) }
    var custom by rememberSaveable { mutableStateOf(false) }
    val a = if (custom) runCatching { ReadingWindow(LocalDate.parse(aStart), LocalDate.parse(aEnd)).also { require(it.end <= today) } }.getOrNull() else window
    val b = if (custom) runCatching { ReadingWindow(LocalDate.parse(bStart), LocalDate.parse(bEnd)).also { require(it.end <= today) } }.getOrNull() else window.previous()
    AnalyticsCard(strings.getString(R.string.ui_compare_periods)) {
        Text(strings.getString(R.string.ui_both_periods_use_the_same_series_saga_publisher_and_type_fil), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!custom, { custom = false }, label = { Text(strings.getString(R.string.ui_previous_equivalent_period)) })
            FilterChip(custom, { custom = true }, label = { Text(strings.getString(R.string.ui_two_custom_ranges)) })
        }
        if (custom) {
            OutlinedTextField(aStart, { aStart = it }, label = { Text(strings.getString(R.string.ui_a_start_yyyy_mm_dd)) }, singleLine = true)
            OutlinedTextField(aEnd, { aEnd = it }, label = { Text(strings.getString(R.string.ui_a_end_yyyy_mm_dd)) }, singleLine = true)
            OutlinedTextField(bStart, { bStart = it }, label = { Text(strings.getString(R.string.ui_b_start_yyyy_mm_dd)) }, singleLine = true)
            OutlinedTextField(bEnd, { bEnd = it }, label = { Text(strings.getString(R.string.ui_b_end_yyyy_mm_dd)) }, singleLine = true)
        }
        if (a == null || b == null) Text(strings.getString(R.string.ui_check_the_ranges_use_valid_dates_in_order_up_to_today), color = MaterialTheme.colorScheme.error)
        else {
            val comparison = compareReadings(events, a, b)
            AnalyticsMetrics(listOf(
                "A · ${a.start.displayDate(strings)} — ${a.end.displayDate(strings)}" to "${comparison.current}",
                "B · ${b.start.displayDate(strings)} — ${b.end.displayDate(strings)}" to "${comparison.previous}"
            ))
            Text(strings.getString(R.string.ui_difference_2b44d, comparison.difference, comparison.percent?.let { "${it.display(strings)}%" } ?: strings.getString(R.string.ui_no_percentage_baseline_b_0)))
            val paceA = comparison.current.toDouble() / a.days
            val paceB = comparison.previous.toDouble() / b.days
            Text(strings.getString(R.string.ui_pace_day_vs_day, paceA.display(strings), paceB.display(strings), if (paceB == 0.0) strings.getString(R.string.ui_no_percentage_baseline) else "${((paceA - paceB) * 100 / paceB).display(strings)}%"))
        }
    }
}

@Composable internal fun ReadingRankings(data: ReadingMetrics, issues: Map<String, SavedIssue>, series: List<SavedSeries>, all: List<ReadingEvent>) {
    val strings = LocalContext.current.resources
    AnalyticsCard(strings.getString(R.string.ui_personal_rankings)) {
        var mode by rememberSaveable { mutableIntStateOf(0) }
        val modes = listOf(R.string.ui_series, R.string.ui_days_aa798, R.string.ui_weeks,
            R.string.ui_months, R.string.ui_years, R.string.ui_completed_series)
        AnalyticsChoice(strings.getString(R.string.ui_rankings), mode, modes.indices.toList(),
            { strings.getString(modes[it]) }) { mode = it }
        val rows: List<Pair<String, Int>> = when (mode) {
            0 -> data.events.filter { it.issueId in issues }.groupBy { event -> issues[event.issueId]?.let(::seriesIdentity) ?: event.issueId }.values.map { group ->
                val issue = issues[group.first().issueId]
                "${issue?.series?.ifBlank { issue.title } ?: strings.getString(R.string.ui_series_74f19)}${series.find { it.metronId == issue?.metronSeriesId }?.year?.let { " ($it)" }.orEmpty()}" to group.size
            }
            5 -> {
                val firstDates = all.filter { !it.reread }.groupBy { it.issueId }.mapValues { (_, events) -> events.mapNotNull { it.date() }.minOrNull() }
                series.mapNotNull { parent ->
                    val known = issues.filterValues { it.metronSeriesId == parent.metronId }.keys
                    if (parent.issueCount == null || parent.issueCount <= 0 || known.size != parent.issueCount || known.any { firstDates[it] == null }) null
                    else known.mapNotNull { firstDates[it] }.maxOrNull()?.takeIf { it in data.window }?.let { date -> "${parent.title} · ${date.displayDate(strings)}" to 1 }
                }
            }
            else -> (when (mode) { 1 -> data.daily; 2 -> data.weekly; 3 -> data.monthly; else -> data.yearly }).filter { it.value > 0 }.map { it.date.displayDate(strings) to it.value.toInt() }
        }
        if (rows.isEmpty()) Text(strings.getString(R.string.ui_too_few_entries_for_this_ranking))
        rows.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).take(10).forEachIndexed { index, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${index + 1}.", color = PanelPalette.muted, style = MaterialTheme.typography.labelLarge)
                Text(row.first, Modifier.weight(1f))
                Text(row.second.toString(), style = MaterialTheme.typography.labelLarge)
            }
            HorizontalDivider(color = PanelPalette.border)
        }
        if (mode == 5) Text(strings.getString(R.string.ui_requires_a_complete_known_catalog_and_first_read_dates_for_a), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable internal fun ReadingGoalsPanel(vm: PanelViewModel, goals: List<ReadingGoal>, events: List<ReadingEvent>, today: LocalDate) {
    val strings = LocalContext.current.resources
    var editing by remember { mutableStateOf<ReadingGoal?>(null) }
    var creating by remember { mutableStateOf(false) }
    val pace = readingPace(events, ReadingWindow(today.minusDays(29), today), 30, today)
    if (creating || editing != null) {
        val initial = editing
        var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
        var period by remember(initial) { mutableStateOf(initial?.period ?: GoalPeriod.MONTHLY.name) }
        var target by remember(initial) { mutableStateOf(initial?.target?.toString() ?: "") }
        var deadline by remember(initial) { mutableStateOf(initial?.deadline ?: "") }
        val parsed = deadline.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val valid = name.isNotBlank() && (target.toIntOrNull() ?: 0) > 0 && (period != GoalPeriod.LIFETIME.name || deadline.isBlank() || (parsed != null && parsed >= today))
        AlertDialog(onDismissRequest = { creating = false; editing = null }, title = { Text(if (initial == null) strings.getString(R.string.ui_new_goal) else strings.getString(R.string.ui_edit_goal)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text(strings.getString(R.string.ui_name)) })
                AnalyticsChoice(strings.getString(R.string.ui_type), period, GoalPeriod.values().map { it.name }, { goalPeriodLabel(it, strings) }) { period = it }
                OutlinedTextField(target, { target = it }, label = { Text(strings.getString(R.string.ui_reading_target)) }, singleLine = true)
                if (period == GoalPeriod.LIFETIME.name) OutlinedTextField(deadline, { deadline = it }, label = { Text(strings.getString(R.string.ui_optional_deadline_yyyy_mm_dd)) })
                Text(strings.getString(R.string.ui_daily_weekly_monthly_and_yearly_goals_reset_each_period_life), style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(enabled = valid, onClick = {
            val goal = (initial ?: ReadingGoal(name = name.trim(), period = period, target = target.toInt())).copy(name = name.trim(), period = period, target = target.toInt(), deadline = if (period == GoalPeriod.LIFETIME.name) deadline.takeIf { it.isNotBlank() } else null)
            vm.saveReadingGoal(goal) { creating = false; editing = null }
        }) { Text(strings.getString(R.string.ui_save)) } }, dismissButton = { TextButton(onClick = { creating = false; editing = null }) { Text(strings.getString(R.string.ui_cancel)) } })
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { creating = true }) { Text(strings.getString(R.string.ui_new_goal_4e0eb)) }
        if (goals.isEmpty()) Text(strings.getString(R.string.ui_set_a_goal_to_track_your_progress))
        goals.forEach { goal ->
            val progress = goalProgress(goal, events, today, pace)
            AnalyticsCard("${goal.name} · ${goalPeriodLabel(goal.period, strings)}${if (!goal.enabled) strings.getString(R.string.ui_disabled) else ""}") {
                if (goal.enabled) {
                    Text("${progress.percent.display(strings)}%", style = metricType,
                        color = if (progress.remaining == 0) PanelPalette.success else PanelPalette.ink)
                    Text(strings.getString(R.string.ui_remaining_b3bfd, progress.completed, goal.target, progress.remaining), color = PanelPalette.muted)
                    PanelProgress((progress.percent / 100).toFloat(), Modifier.fillMaxWidth())
                    Text(if (progress.daysLeft == Long.MAX_VALUE) strings.getString(R.string.ui_no_deadline) else strings.getString(R.string.ui_days_left_readings_day_needed, progress.daysLeft, progress.requiredDaily.display(strings)))
                    Text(strings.getString(R.string.ui_estimated_completion_d9818, progress.projectedDate?.displayDate(strings) ?: strings.getString(R.string.ui_not_enough_reading_activity_to_estimate)))
                    if (progress.projectedDate != null && progress.projectedDate > progress.window.end) Text(strings.getString(R.string.ui_at_your_current_pace_completion_would_fall_after_the_deadlin), color = PanelPalette.accent)
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { editing = goal }) { Text(strings.getString(R.string.ui_edit)) }
                    TextButton(onClick = { vm.saveReadingGoal(goal.copy(enabled = !goal.enabled)) }) { Text(if (goal.enabled) strings.getString(R.string.ui_disable) else strings.getString(R.string.ui_enable)) }
                    TextButton(onClick = { vm.deleteReadingGoal(goal.id) }) { Text(strings.getString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        Text(strings.getString(R.string.ui_goal_progress_follows_all_selected_global_filters), style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
    }
}


@Composable internal fun ReadingForecast(data: ReadingMetrics, today: LocalDate, issues: List<SavedIssue>, series: List<SavedSeries>, sagas: List<Saga>,
    entries: List<SagaEntry>, tracked: List<SagaTrackedIssue>, seriesKey: String?, sagaIds: Set<String>?, publisher: String?) {
    val strings = LocalContext.current.resources
    var reference by rememberSaveable { mutableIntStateOf(30) }
    var simulation by rememberSaveable { mutableStateOf("") }
    var selectedSeries by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSaga by rememberSaveable { mutableStateOf<String?>(null) }
    val pace = readingPace(data.events, data.window, reference, today)
    val simulated = simulation.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 && it <= 1_000_000 }
    val effective = simulated ?: pace
    val eligible = issues.filter { (seriesKey == null || seriesIdentity(it) == seriesKey) && (sagaIds == null || it.id in sagaIds) && (publisher == null || it.publisher == publisher) }
    val targets = readingTargets(issues, series, seriesKey, sagaIds, publisher)
    val eligibleSagas = sagas.filter { saga -> sagaOrderedIssueIds(entries.filter { it.sagaId == saga.id }, tracked).any { id -> eligible.any { it.id == id } } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnalyticsCard(strings.getString(R.string.ui_reading_forecast)) {
            AnalyticsChoice(strings.getString(R.string.ui_reference_period), reference, listOf(7, 30, 90), { strings.getString(R.string.ui_days_9dd6a, it) }) { reference = it }
            Text(strings.getString(R.string.ui_readings_day, pace.display(strings)), style = MaterialTheme.typography.headlineSmall)
            Text(strings.getString(R.string.ui_pace_uses_the_global_filter_older_periods_that_do_not_overla),
                color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(simulation, { simulation = it }, label = { Text(strings.getString(R.string.ui_simulate_readings_per_day)) }, modifier = Modifier.fillMaxWidth(), isError = simulation.isNotBlank() && simulated == null, singleLine = true)
            Text(strings.getString(R.string.ui_forecasts_are_estimates_the_observed_pace_includes_rereads_a), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            if (effective <= 0) Text(strings.getString(R.string.ui_log_recent_readings_or_enter_a_pace_to_run_a_simulation))
            val monthCount = data.events.count { it.date()?.let { date -> date.year == today.year && date.month == today.month } == true }
            val yearCount = data.events.count { it.date()?.year == today.year }
            Text(strings.getString(R.string.ui_by_month_end_readings_this_month, (monthCount + effective * (today.lengthOfMonth() - today.dayOfMonth)).display(strings)))
            Text(strings.getString(R.string.ui_by_year_end_readings_this_year, (yearCount + effective * (today.lengthOfYear() - today.dayOfYear)).display(strings)))
            listOf(30, 90, 365).forEach { days -> Text(strings.getString(R.string.ui_next_days_readings, days, (effective * days).display(strings))) }
        }
        AnalyticsCard(strings.getString(R.string.ui_estimated_completion)) {
            AnalyticsChoice(strings.getString(R.string.ui_series_74f19), selectedSeries, listOf(null) + targets.map { it.key }, { key -> targets.find { it.key == key }?.name ?: strings.getString(R.string.ui_select) }) { selectedSeries = it }
            targets.find { it.key == selectedSeries }?.let { target ->
                Text(strings.getString(R.string.ui_remaining, target.name, target.remaining, if (!target.totalKnown) strings.getString(R.string.ui_known_in_this_filter_partial_catalog) else "", forecastDate(target.remaining, effective, today)?.displayDate(strings) ?: strings.getString(R.string.ui_no_estimate)))
            }
            AnalyticsChoice(strings.getString(R.string.ui_saga), selectedSaga, listOf(null) + eligibleSagas.map { it.id }, { id -> eligibleSagas.find { it.id == id }?.name ?: strings.getString(R.string.ui_select) }) { selectedSaga = it }
            selectedSaga?.takeIf { id -> eligibleSagas.any { it.id == id } }?.let { id ->
                val ordered = sagaOrderedIssueIds(entries.filter { it.sagaId == id }, tracked).toSet()
                val pending = eligible.count { it.id in ordered && it.status != ReadingStatus.COMPLETED }
                Text(strings.getString(R.string.ui_saga_remaining_in_this_filter, pending, forecastDate(pending, effective, today)?.displayDate(strings) ?: strings.getString(R.string.ui_no_estimate)))
            }
            val pending = libraryPendingReadings(issues, series, seriesKey, sagaIds, publisher)
            Text(strings.getString(R.string.ui_library_remaining, pending, forecastDate(pending, effective, today)?.displayDate(strings) ?: strings.getString(R.string.ui_no_estimate)))
            Text(strings.getString(R.string.ui_series_with_unknown_catalog_totals_include_only_known_issues), style = MaterialTheme.typography.bodySmall)
            Text(strings.getString(R.string.ui_dates_assume_you_dedicate_all_your_reading_time_to_the_selec), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable internal fun GoalConflictDialog(vm: PanelViewModel, state: GlobalGoals) {
    val strings = LocalContext.current.resources
    val options = state.choices.filter { it.goal.period in state.conflicts }
    var keep by remember(state) { mutableStateOf(options.toSet()) }
    AlertDialog(onDismissRequest = {}, title = { Text(strings.getString(R.string.global_reading)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(strings.getString(R.string.choose_global_goals))
                options.forEach { option ->
                    val goal = option.goal
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(option in keep, { keep = if (it) keep + option else keep - option })
                        Text("${option.home.label} · ${goal.name} · ${goalPeriodLabel(goal.period, strings)} · ${goal.target}" +
                            (goal.deadline?.let { " · $it" } ?: "") +
                            if (goal.enabled) "" else strings.getString(R.string.ui_disabled))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = keep.isNotEmpty(), onClick = { vm.chooseGoals(state, keep) }) {
                Text(strings.getString(R.string.ui_save))
            }
        })
}
