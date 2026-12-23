@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*
import kotlinx.coroutines.launch
import java.time.*
import java.time.temporal.ChronoUnit

@Composable internal fun DashboardScreen(vm: PanelViewModel, onSeries: (Int) -> Unit, onIssue: (String) -> Unit, onSettings: () -> Unit) {
    val strings = LocalContext.current.resources
    var ratings by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            listOf(strings.getString(R.string.ui_reading), strings.getString(R.string.ui_collection)).forEachIndexed { index, label ->
                SegmentedButton(
                    selected = ratings == (index == 1),
                    onClick = { ratings = index == 1 },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    label = { Text(label) }
                )
            }
        }
        if (ratings) CollectionDashboardScreen(vm, onSeries, onIssue, onSettings)
        else ReadingAnalyticsScreen(vm, onIssue, onSettings)
    }
}

@Composable internal fun ReadingAnalyticsScreen(vm: PanelViewModel, onIssue: (String) -> Unit, onSettings: () -> Unit, initialTab: Int = 0) {
    val strings = LocalContext.current.resources
    val issues by vm.issues.collectAsStateWithLifecycle()
    val events by vm.readingEvents.collectAsStateWithLifecycle()
    val global by vm.globalEvents.collectAsStateWithLifecycle()
    val historyIssues by vm.historyIssues.collectAsStateWithLifecycle()
    val goalState by vm.goalState.collectAsStateWithLifecycle()
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val entries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) { while (true) { today = LocalDate.now(); kotlinx.coroutines.delay(60_000) } }
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var range by rememberSaveable { mutableStateOf(ReadingRange.ALL.name) }
    var startText by rememberSaveable { mutableStateOf(today.minusDays(29).toString()) }
    var endText by rememberSaveable { mutableStateOf(today.toString()) }
    var seriesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sagaId by rememberSaveable { mutableStateOf<String?>(null) }
    var publisher by rememberSaveable { mutableStateOf<String?>(null) }
    var reread by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var addReading by remember { mutableStateOf(false) }
    var detailWindow by remember { mutableStateOf<ReadingWindow?>(null) }
    var oldestFirst by rememberSaveable { mutableStateOf(false) }
    val catalogIssues = remember(issues, series) {
        val parents = series.associateBy { it.metronId }
        issues.withCanonicalSeries(series).map { issue ->
            val parent = parents[issue.metronSeriesId]
            issue.copy(publisher = issue.publisher ?: parent?.publisher, series = issue.series.ifBlank { parent?.title.orEmpty() })
        }
    }
    val byId = remember(catalogIssues) { catalogIssues.associateBy { vm.universe.readingKey(it.id) } }
    val sagaIssueIds = remember(sagaId, entries, tracked) { sagaId?.let { id -> sagaOrderedIssueIds(entries.filter { it.sagaId == id }, tracked).toSet() } }
    val localFilter = seriesKey != null || sagaId != null || publisher != null
    val metadataEvents = remember(global, byId, seriesKey, sagaIssueIds, publisher, reread) {
        if (!localFilter) return@remember global.filter { reread == null || it.reread == reread }
        val selection = ReadingSelection(seriesKey, sagaIssueIds, publisher, reread)
        global.filter { selection.matches(it, byId[it.issueId]) }
    }
    val custom = runCatching { ReadingWindow(LocalDate.parse(startText), LocalDate.parse(endText)).also { require(!it.end.isAfter(today)) } }.getOrNull()
    val invalidCustom = range == ReadingRange.CUSTOM.name && custom == null
    val window = remember(range, custom, metadataEvents, today) { readingWindow(ReadingRange.valueOf(range), today, metadataEvents.mapNotNull { it.date() }.minOrNull(), custom) }
    val data = remember(metadataEvents, window, today, range) { calculateReadingMetrics(metadataEvents, window, today, range == ReadingRange.ALL.name) }
    val seriesOptions = remember(catalogIssues, series) { catalogIssues.distinctBy(::seriesIdentity).sortedBy { it.series }.map { issue ->
        val year = series.find { it.metronId == issue.metronSeriesId }?.year ?: issue.year
        seriesIdentity(issue) to "${issue.series.ifBlank { issue.title }}${year?.let { " ($it)" }.orEmpty()}${issue.publisher?.let { " · $it" }.orEmpty()}"
    } }
    if (addReading) ReadingEventEditor(vm, issues, events, onDismiss = { addReading = false })
    detailWindow?.let { detail ->
        val matches = data.events.filter { it.date()?.let { date -> date in detail } == true }
        AlertDialog(onDismissRequest = { detailWindow = null }, title = { Text("${detail.start.displayDate(strings)} — ${detail.end.displayDate(strings)}") },
            text = { Column { Text(strings.getString(R.string.ui_readings_distinct_comics, matches.size, matches.map { it.issueId }.toSet().size))
                ReadingEventList(vm, matches, historyIssues, onIssue) } },
            confirmButton = { TextButton(onClick = { detailWindow = null }) { Text(strings.getString(R.string.ui_close)) } })
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PanelHeader(strings.getString(R.string.ui_reading_analytics), if (localFilter && tab != 3) vm.universe.label else strings.getString(R.string.global_reading), onSettings)
        ReadingTabs(tab) { tab = it }
        var filters by rememberSaveable { mutableStateOf(false) }
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tab != 3) FilterChip(
                selected = filters, onClick = {
                    filters = !filters
                    if (filters) scope.launch { listState.scrollToItem(0) }
                },
                label = { Text(strings.getString(R.string.ui_filters, ReadingRange.valueOf(range).displayName(strings))) },
                leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Button(onClick = { addReading = true }, shape = PanelShape.control, colors = panelActionColors(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.getString(R.string.ui_log_reading))
            }
        }
        LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
            if (filters && tab != 3) item(key = "filters") {
                AnalyticsCard(strings.getString(R.string.ui_reading_filters)) {
                    AnalyticsChoice(strings.getString(R.string.ui_period), range, ReadingRange.values().map { it.name }, { ReadingRange.valueOf(it).displayName(strings) }) { range = it }
                    if (range == ReadingRange.CUSTOM.name) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedTextField(startText, { startText = it }, label = { Text(strings.getString(R.string.ui_start)) }, placeholder = { Text(strings.getString(R.string.ui_yyyy_mm_dd)) }, modifier = Modifier.widthIn(max = 154.dp), isError = custom == null, singleLine = true)
                            OutlinedTextField(endText, { endText = it }, label = { Text(strings.getString(R.string.ui_end)) }, placeholder = { Text(strings.getString(R.string.ui_yyyy_mm_dd)) }, modifier = Modifier.widthIn(max = 154.dp), isError = custom == null, singleLine = true)
                        }
                    }
                    AnalyticsChoice(strings.getString(R.string.ui_series_74f19), seriesKey, listOf(null) + seriesOptions.map { it.first }, { key -> seriesOptions.find { it.first == key }?.second ?: strings.getString(R.string.ui_all_8a3c3) }) { seriesKey = it }
                    AnalyticsChoice(strings.getString(R.string.ui_saga), sagaId, listOf(null) + sagas.map { it.id }, { id -> sagas.find { it.id == id }?.name ?: strings.getString(R.string.ui_all_8a3c3) }) { sagaId = it }
                    AnalyticsChoice(strings.getString(R.string.ui_publisher_a0be5), publisher, listOf(null) + catalogIssues.mapNotNull { it.publisher }.distinct().sorted(), { it ?: strings.getString(R.string.ui_all_8a3c3) }) { publisher = it }
                    AnalyticsChoice(strings.getString(R.string.ui_type), reread, listOf(null, false, true), { if (it == null) strings.getString(R.string.ui_all_8a3c3) else if (it) strings.getString(R.string.ui_rereads) else strings.getString(R.string.ui_first_reads) }) { reread = it }
                    TextButton(onClick = { range = ReadingRange.ALL.name; seriesKey = null; sagaId = null; publisher = null; reread = null }) { Text(strings.getString(R.string.ui_clear_filters)) }
                }
            }
            if (tab == 3) {
                item { ReadingGoalsPanel(vm, goalState.active, global, today) }
                return@LazyColumn
            }
            if (invalidCustom) {
                item {
                    Text(strings.getString(R.string.ui_invalid_range_enter_full_dates_in_order_up_to_today),
                        color = MaterialTheme.colorScheme.error)
                }
                return@LazyColumn
            }
            item(key = "summary") {
                if (tab == 0) FeaturedMetric(strings.getString(R.string.ui_total_in_this_filter), data.total.toString(), "${window.start.displayDate(strings)} — ${window.end.displayDate(strings)}")
                else Text(strings.getString(R.string.ui_readings_7c2e4, window.start.displayDate(strings), window.end.displayDate(strings), data.total), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (data.total == 0) item { AnalyticsCard(strings.getString(R.string.ui_start_with_one_reading)) { Text(strings.getString(R.string.ui_no_entries_match_these_filters_log_a_reading_or_adjust_the_p)) } }
            if (data.unknownDates > 0) item { Text(strings.getString(R.string.ui_entries_with_no_exact_date_count_toward_the_total_only_add_d, data.unknownDates), color = PanelPalette.muted) }
            when (tab) {
                0 -> {
                    item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading(strings.getString(R.string.ui_metrics))
                        val week = ReadingWindow(weekStart(today), today)
                        AnalyticsMetrics(listOf(
                            strings.getString(R.string.ui_today) to data.countIn(ReadingWindow(today, today)).toString(), strings.getString(R.string.ui_yesterday) to data.countIn(ReadingWindow(today.minusDays(1), today.minusDays(1))).toString(),
                            strings.getString(R.string.ui_this_week) to data.countIn(week).toString(), strings.getString(R.string.ui_this_month) to data.countIn(ReadingWindow(today.withDayOfMonth(1), today)).toString(),
                            strings.getString(R.string.ui_this_year) to data.countIn(ReadingWindow(today.withDayOfYear(1), today)).toString(),
                            strings.getString(R.string.ui_distinct_comics) to data.unique.toString(), strings.getString(R.string.ui_daily_average) to data.dailyAverage.display(strings),
                            strings.getString(R.string.ui_weekly_average1) to data.weeklyAverage.display(strings), strings.getString(R.string.ui_monthly_average1) to data.monthlyAverage.display(strings),
                            strings.getString(R.string.ui_active_days) to data.activeDays.toString(), strings.getString(R.string.ui_days_without_reading) to data.inactiveDays.toString(),
                            strings.getString(R.string.ui_daily_record) to (data.daily.maxOfOrNull { it.value } ?: 0.0).display(strings),
                            strings.getString(R.string.ui_weekly_record) to (data.weekly.maxOfOrNull { it.value } ?: 0.0).display(strings),
                            strings.getString(R.string.ui_monthly_record) to (data.monthly.maxOfOrNull { it.value } ?: 0.0).display(strings),
                            strings.getString(R.string.ui_change_from_previous_period) to (data.comparison.percent?.let { "${it.display(strings)}%" } ?: strings.getString(R.string.ui_no_prior_baseline_22336))))
                        Text(strings.getString(R.string.ui_1_weekly_and_monthly_averages_use_the_daily_average_7_and_30), style = MaterialTheme.typography.bodySmall, color = PanelPalette.muted)
                    }
                    }
                    item { ReadingPeriodComparison(metadataEvents, window, today) }
                    item { ReadingRankings(data, byId, series, metadataEvents) }
                }
                1 -> {
                    item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { ActivityCharts(data) { detailWindow = it } } }
                    item { ReadingHeatmap(data, today) { detailWindow = ReadingWindow(it, it) } }
                    item { AnalyticsCard(strings.getString(R.string.ui_reading_history_for_this_filter)) {
                        TextButton(onClick = { oldestFirst = !oldestFirst }) { Text(if (oldestFirst) strings.getString(R.string.ui_oldest_first) else strings.getString(R.string.ui_newest_first)) }
                        val ordered = remember(data.events, oldestFirst) {
                            data.events.sortedWith(compareBy<ReadingEvent> { it.readDate == null }.thenComparator { a, b ->
                                if (oldestFirst) compareValues(a.readDate, b.readDate) else compareValues(b.readDate, a.readDate)
                            }.thenBy { if (oldestFirst) it.readTime ?: "" else "" }.thenByDescending { if (oldestFirst) "" else it.readTime ?: "" })
                        }
                        ReadingEventList(vm, ordered, historyIssues, onIssue)
                    } }
                }
                2 -> {
                    item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { ReadingHabits(data, today, global) } }
                }
                4 -> item { ReadingForecast(data, today, catalogIssues, series, sagas, entries, tracked, seriesKey, sagaIssueIds, publisher) }
            }
        }
    }
}

@Composable private fun ReadingTabs(selectedTab: Int, onSelect: (Int) -> Unit) {
    val strings = LocalContext.current.resources
    val tabs: @Composable () -> Unit = {
        listOf(strings.getString(R.string.ui_overview), strings.getString(R.string.ui_activity), strings.getString(R.string.ui_habits), strings.getString(R.string.ui_goals), strings.getString(R.string.ui_forecast)).forEachIndexed { index, name ->
            Tab(selected = selectedTab == index, onClick = { onSelect(index) },
                modifier = Modifier.heightIn(min = 48.dp),
                selectedContentColor = PanelPalette.accent, unselectedContentColor = PanelPalette.muted) {
                Text(name, Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selectedTab == index) androidx.compose.ui.text.font.FontWeight.Bold
                        else androidx.compose.ui.text.font.FontWeight.Medium)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(PanelShape.control)) {
        val divider: @Composable () -> Unit = { HorizontalDivider(color = PanelPalette.border) }
        if (maxWidth >= 360.dp && LocalDensity.current.fontScale <= 1.15f) {
            TabRow(selectedTab, containerColor = PanelPalette.surface, contentColor = PanelPalette.accent,
                divider = divider, tabs = tabs)
        } else {
            ScrollableTabRow(selectedTab, edgePadding = 0.dp, containerColor = PanelPalette.surface,
                contentColor = PanelPalette.accent, divider = divider, tabs = tabs)
        }
    }
}

@Composable private fun ActivityCharts(data: ReadingMetrics, onSelect: (ReadingWindow) -> Unit) {
    val strings = LocalContext.current.resources
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val modes = listOf(strings.getString(R.string.ui_daily), strings.getString(R.string.ui_weekly), strings.getString(R.string.ui_monthly), strings.getString(R.string.ui_yearly), strings.getString(R.string.ui_cumulative), strings.getString(R.string.ui_7_day_moving_average), strings.getString(R.string.ui_30_day_moving_average))
    AnalyticsChoice(strings.getString(R.string.ui_reading_trend), mode, modes.indices.toList(), { modes[it] }) { mode = it }
    val points = when (mode) { 1 -> data.weekly; 2 -> data.monthly; 3 -> data.yearly; 4 -> data.cumulative; 5 -> data.moving7; 6 -> data.moving30; else -> data.daily }
    ReadingChart(modes[mode], points, mode >= 4) { point ->
        val end = when (mode) { 1 -> point.date.plusDays(6); 2 -> point.date.withDayOfMonth(point.date.lengthOfMonth()); 3 -> point.date.withDayOfYear(point.date.lengthOfYear()); 4 -> point.date; 5 -> point.date; 6 -> point.date; else -> point.date }.coerceAtMost(data.window.end)
        val start = when (mode) { 4 -> data.window.start; 5 -> point.date.minusDays(6); 6 -> point.date.minusDays(29); else -> point.date }.coerceAtLeast(data.window.start)
        onSelect(ReadingWindow(start, end))
    }
    if (mode == 2) {
        data.monthly.zipWithNext().takeLast(3).forEach { (previous, current) ->
            Text(strings.getString(R.string.ui_difference, current.date.year, current.date.monthValue, if (previous.value == 0.0) strings.getString(R.string.ui_no_prior_baseline) else "${((current.value - previous.value) * 100 / previous.value).display(strings)}%", (current.value - previous.value).display(strings)), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable private fun ReadingHeatmap(data: ReadingMetrics, today: LocalDate, onSelect: (LocalDate) -> Unit) {
    val strings = LocalContext.current.resources
    var year by rememberSaveable { mutableIntStateOf(today.year) }
    val counts = remember(data.events) { data.events.mapNotNull { it.date() }.groupingBy { it }.eachCount() }
    val start = weekStart(LocalDate.of(year, 1, 1))
    val end = LocalDate.of(year, 12, 31)
    val weeks = (ChronoUnit.DAYS.between(start, end) / 7 + 1).toInt()
    AnalyticsCard(strings.getString(R.string.ui_activity_calendar, year)) {
        FlowRow {
            TextButton(onClick = { if (year > 1) year-- }) { Text(strings.getString(R.string.ui_previous_year)) }
            TextButton(onClick = { if (year < today.year) year++ }, enabled = year < today.year) { Text(strings.getString(R.string.ui_next_year)) }
        }
        Text(strings.getString(R.string.ui_monday_to_sunday_darker_or_lighter_cells_show_reading_volume), style = MaterialTheme.typography.bodySmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items((0 until weeks).toList()) { week ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val monday = start.plusDays(week * 7L)
                    Text(if (monday.year == year && monday.dayOfMonth <= 7) monday.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) else "", modifier = Modifier.width(48.dp).heightIn(min = 24.dp), style = MaterialTheme.typography.labelSmall, color = PanelPalette.muted)
                    repeat(7) { day ->
                        val date = start.plusDays(week * 7L + day)
                        val count = counts[date] ?: 0
                        val enabled = date.year == year && date <= today && date in data.window
                        Box(Modifier.size(48.dp).clickable(enabled) { onSelect(date) }
                            .semantics { contentDescription = strings.getString(R.string.ui_readings, date.displayDate(strings), count) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(32.dp).background(
                                if (!enabled) PanelPalette.background else if (count == 0) PanelPalette.raised
                                else PanelPalette.brand.copy(alpha = (0.25f + count.coerceAtMost(5) * 0.15f)),
                                PanelShape.control
                            ))
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun ReadingHabits(data: ReadingMetrics, today: LocalDate, global: List<ReadingEvent>) {
    val strings = LocalContext.current.resources
    AnalyticsCard(strings.getString(R.string.ui_reading_habits)) {
        val names = listOf(strings.getString(R.string.ui_monday), strings.getString(R.string.ui_tuesday), strings.getString(R.string.ui_wednesday), strings.getString(R.string.ui_thursday), strings.getString(R.string.ui_friday), strings.getString(R.string.ui_saturday), strings.getString(R.string.ui_sunday))
        Text(strings.getString(R.string.ui_average_by_day_of_the_week), style = MaterialTheme.typography.labelLarge, color = PanelPalette.muted)
        data.weekdayAverages.forEach { (day, value) ->
            AnalyticsBar(names[day.value - 1], value.display(strings),
                (value / (data.weekdayAverages.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0)).toFloat())
        }
        val weekdayTotals = data.daily.groupBy { it.date.dayOfWeek }.mapValues { (_, values) -> values.sumOf { it.value } }
        val best = weekdayTotals.maxByOrNull { it.value }
        val least = weekdayTotals.minByOrNull { it.value }
        Text(if (data.activeDays == 0) strings.getString(R.string.ui_no_activity_to_compare_reading_habits) else strings.getString(R.string.ui_most_reading_least, names[best!!.key.value - 1], names[least!!.key.value - 1]))
        val weekdays = data.daily.filter { it.date.dayOfWeek.value <= 5 }
        val weekends = data.daily.filter { it.date.dayOfWeek.value > 5 }
        fun avg(points: List<ReadingPoint>) = if (points.isEmpty()) 0.0 else points.sumOf { it.value } / points.size
        Text(strings.getString(R.string.ui_weekdays_day_weekends_day, avg(weekdays).display(strings), avg(weekends).display(strings)))
        Text(strings.getString(R.string.ui_active_days_comics_per_active_day, data.activePercent.display(strings), data.perActiveDay.display(strings)))
        if (data.hours.isEmpty()) Text(strings.getString(R.string.ui_no_reading_times_for_this_filter))
        else {
            Text(strings.getString(R.string.ui_known_reading_times_entries, data.hours.values.sum()))
            data.hours.forEach { (hour, count) ->
                AnalyticsBar("${hour.toString().padStart(2, '0')}h", count.toString(),
                    count.toFloat() / (data.hours.values.maxOrNull() ?: 1))
            }
        }
    }
    val streaks = remember(global, today) { readingStreaks(global.mapNotNull { it.date() }, today) }
    val current = streaks.current(today)
    AnalyticsCard(strings.getString(R.string.ui_reading_streaks)) {
        Text(strings.getString(R.string.ui_current_days_started, current?.days ?: 0, current?.start?.displayDate(strings) ?: "—"))
        Text(strings.getString(R.string.ui_longest_in_this_filter_days, streaks.maxOfOrNull { it.days } ?: 0))
        Text(strings.getString(R.string.ui_active_days_this_month, global.mapNotNull { it.date() }.distinct().count { it.year == today.year && it.month == today.month }))
        Text(strings.getString(R.string.ui_streaks_follow_the_global_filter_choose_all_time_to_see_your), style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.heightIn(max = 220.dp)) {
            items(streaks.asReversed(), key = { it.start.toString() }) { streak -> Text(strings.getString(R.string.ui_days, streak.start.displayDate(strings), streak.end.displayDate(strings), streak.days)) }
        }
    }
}
