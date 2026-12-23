package com.lucafilippi.panelpath

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lucafilippi.panelpath.data.*


@Composable internal fun SeriesRatingsScreen(vm: PanelViewModel, onIssue: (String) -> Unit, onSettings: () -> Unit) {
    val strings = LocalContext.current.resources
    val issues by vm.issues.collectAsStateWithLifecycle()
    val savedSeries by vm.savedSeries.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(2) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    var category by rememberSaveable { mutableStateOf<RatingCategory?>(null) }
    val groups = remember(issues, savedSeries, category) {
        seriesRatings(issues, savedSeries, category ?: RatingCategory.OVERALL)
    }
    fun SavedIssue.matchesRating() = category?.let { score(it) != null } ?: hasRating
    val shown = remember(groups, filter, sort, category) {
        groups.filter { group -> when (filter) {
            0 -> group.issues.any { it.matchesRating() }
            1 -> group.issues.any { !it.matchesRating() }
            else -> true
        } }.let { list -> when (sort) {
            0 -> list.sortedWith(compareByDescending<SeriesRating> { it.average }.thenBy { it.title })
            1 -> list.sortedWith(compareBy<SeriesRating> { it.average ?: Double.MAX_VALUE }.thenBy { it.title })
            2 -> list.sortedByDescending { group ->
                if (category != null) group.latestRating else group.issues.maxOf { issue ->
                    RatingCategory.entries.maxOf { if (issue.score(it) == null) 0L else issue.scoredAt(it) ?: 0L }
                }
            }
            3 -> list.sortedBy { it.title.lowercase() }
            else -> list.sortedWith(compareBy<SeriesRating> { it.year ?: Int.MAX_VALUE }.thenBy { it.title })
        } }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PanelHeader(strings.getString(R.string.ui_my_ratings), strings.getString(R.string.ui_your_stories_your_scores), onSettings)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnalyticsChoice(strings.getString(R.string.ui_rating), category, listOf(null) + RatingCategory.entries,
                { it?.label(strings) ?: strings.getString(R.string.ratings_any) }) {
                category = it
                if (it == null && sort < 2) sort = 2
            }
            listOf(strings.getString(R.string.ui_rated), strings.getString(R.string.ui_not_rated), strings.getString(R.string.ui_all)).forEachIndexed { index, option ->
                FilterChip(filter == index, onClick = { filter = index }, label = { Text(option) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(strings.getString(R.string.ui_highest_rated), strings.getString(R.string.ui_lowest_rated), strings.getString(R.string.ui_most_recent), strings.getString(R.string.ui_alphabetical), strings.getString(R.string.ui_publication_year)).forEachIndexed { index, option ->
                if (category != null || index >= 2) FilterChip(sort == index, onClick = { sort = index }, label = { Text(option) })
            }
        }
        if (shown.isEmpty()) Text(if (filter == 0) strings.getString(R.string.ui_rate_your_first_comic_to_build_your_collection) else strings.getString(R.string.ui_no_series_match_this_filter), color = PanelPalette.muted, modifier = Modifier.padding(top = 24.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            shown.forEach { group ->
                item(key = "series:${group.key}") {
                    Card(shape = PanelShape.card, border = BorderStroke(1.dp, PanelPalette.border),
                        colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
                        Column {
                            Row(Modifier.fillMaxWidth().clickable { expanded[group.key] = expanded[group.key] != true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                CoverArt(group.cover, group.title, Modifier.size(58.dp, 78.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(group.title + (group.year?.let { " ($it)" } ?: ""), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val averages = (category?.let { listOf(it) } ?: RatingCategory.entries).mapNotNull { key ->
                                        val values = group.issues.mapNotNull { it.score(key) }
                                        if (values.isEmpty()) null else "${key.label(strings)} ${values.average().display(strings)}\u00A0★"
                                    }
                                    Text(averages.joinToString(" · ").ifEmpty { strings.getString(R.string.ui_not_rated) },
                                        style = MaterialTheme.typography.bodySmall, color = PanelPalette.gold)
                                    Text(strings.getString(R.string.ui_of_issues_rated, group.issues.count { it.matchesRating() }, group.knownCount ?: group.issues.size, if (group.knownCount != null && group.completed >= group.knownCount) strings.getString(R.string.ui_completed) else strings.getString(R.string.ui_read, group.completed)), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(if (expanded[group.key] == true) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (expanded[group.key] == true) strings.getString(R.string.ui_collapse) else strings.getString(R.string.ui_expand))
                            }
                        }
                    }
                }
                if (expanded[group.key] == true) {
                    val rows = if (filter == 1) group.issues.filter { !it.matchesRating() } else group.issues
                    items(rows, key = { "issue:${it.id}" }) { issue ->
                        Card(shape = PanelShape.card, border = BorderStroke(1.dp, PanelPalette.border),
                            colors = CardDefaults.cardColors(containerColor = PanelPalette.surface)) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    CoverArt(issue.image, issue.title, Modifier.size(48.dp, 70.dp))
                                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                        Text("#${issue.number.ifBlank { "?" }} · ${issue.title}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(issue.coverVariant ?: issue.status.label(), color = PanelPalette.muted,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    TextButton(onClick = { onIssue(issue.id) }) { Text(strings.getString(R.string.ui_open)) }
                                }
                                RatingRows(issue, issue.credits) { key, value -> vm.rate(issue, key, value) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun CollectionDashboardScreen(vm: PanelViewModel, onSeries: (Int) -> Unit, onIssue: (String) -> Unit, onSettings: () -> Unit) {
    val strings = LocalContext.current.resources
    val issues by vm.issues.collectAsStateWithLifecycle()
    val series by vm.savedSeries.collectAsStateWithLifecycle()
    val sagas by vm.sagas.collectAsStateWithLifecycle()
    val entries by vm.sagaEntries.collectAsStateWithLifecycle()
    val tracked by vm.trackedIssues.collectAsStateWithLifecycle()
    val historyIssues by vm.historyIssues.collectAsStateWithLifecycle()
    val readingEvents by vm.globalEvents.collectAsStateWithLifecycle()
    val localEvents by vm.readingEvents.collectAsStateWithLifecycle()
    var category by rememberSaveable { mutableStateOf(RatingCategory.OVERALL) }
    val data = remember(issues, series, sagas, entries, tracked, readingEvents, category) {
        readingSnapshot(issues, series, sagas, entries, tracked, readingEvents, category)
    }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var requireThree by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PanelHeader(strings.getString(R.string.ui_collection_insights), "", onSettings) }
        item { RatingsWrapped(issues, series, localEvents, onIssue, onSeries) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RatingCategory.entries.forEach { option ->
                    FilterChip(category == option, { category = option }, label = { Text(option.label(strings)) })
                }
            }
        }
        item { FeaturedMetric(strings.getString(R.string.ui_issues_read), data.issuesRead.toString(), strings.getString(R.string.global_reading)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnalyticsMetrics(listOf(
                    strings.getString(R.string.ui_library_series) to data.librarySeries.toString(),
                    strings.getString(R.string.ui_average_rating) to (data.averageRating?.let { "${it.display(strings)} / 5" } ?: "—"),
                    strings.getString(R.string.ui_completed_sagas) to data.completedSagas.toString()
                ))
                Text(strings.getString(R.string.ui_rated_reading_active_sagas, data.ratedIssues, data.readingIssues, data.activeSagas), color = PanelPalette.muted)
            }
        }
        if (data.libraryIssues > 0) item {
            val percent = issues.count { it.inLibrary && it.status == ReadingStatus.COMPLETED } * 100 / data.libraryIssues
            AnalyticsCard(strings.getString(R.string.ui_library_issue_completion)) {
                Text("$percent%", style = metricType, color = PanelPalette.success)
                PanelProgress(percent / 100f, Modifier.fillMaxWidth(), tint = PanelPalette.success)
            }
        }
        if (data.issuesRead == 0) item { Text(strings.getString(R.string.ui_start_reading_to_see_your_journey_take_shape), color = PanelPalette.muted) }
        item {
            AnalyticsCard(strings.getString(R.string.ui_average_rating_by_publication_year)) {
                if (data.byYear.isEmpty()) Text(strings.getString(R.string.ui_rate_an_issue_with_a_publication_year_to_see_this_chart), color = PanelPalette.muted)
                else {
                    val yearWidth = 58.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
                    androidx.compose.foundation.lazy.LazyRow(
                        Modifier.fillMaxWidth().clip(PanelShape.control).background(PanelPalette.background)
                    ) {
                        items(data.byYear, key = { it.year }) { point ->
                            val selected = selectedYear == point.year
                            Column(
                                Modifier.width(yearWidth).background(if (selected) PanelPalette.raised else Color.Transparent)
                                    .clickable { selectedYear = point.year },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(point.average.display(strings), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 7.dp))
                                ChartMark((point.average / 5).toFloat(), tint = PanelPalette.gold)
                                Text(point.year.toString(), style = MaterialTheme.typography.labelSmall, color = PanelPalette.muted,
                                    modifier = Modifier.padding(vertical = 8.dp))
                            }
                        }
                    }
                    Text(strings.getString(R.string.ui_scale_05_stars), color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                    data.byYear.find { it.year == selectedYear }?.let { Text(strings.getString(R.string.ui_5_from_issues, it.year, it.average.display(strings), it.count)) }
                }
            }
        }
        item {
            AnalyticsCard(strings.getString(R.string.ui_rating_distribution_issues, data.ratedIssues)) {
                if (data.ratedIssues == 0) Text(strings.getString(R.string.ui_rate_your_first_comic_to_unlock_rating_insights), color = PanelPalette.muted)
                else (0..5).forEach { rating ->
                    val count = data.distribution[rating] ?: 0
                    AnalyticsBar("$rating ★", count.toString(), count.toFloat() / data.ratedIssues, PanelPalette.gold)
                }
            }
        }
        item {
            AnalyticsCard(strings.getString(R.string.ui_top_rated_series)) {
                FilterChip(requireThree, onClick = { requireThree = !requireThree }, label = { Text(strings.getString(R.string.ui_at_least_3_rated_issues)) })
                val ranked = data.topSeries.filter { !requireThree || it.rated.size >= 3 }
                if (ranked.isEmpty()) Text(if (requireThree) strings.getString(R.string.ui_no_series_have_three_rated_issues_yet) else strings.getString(R.string.ui_rate_issues_to_discover_your_favorite_series), color = PanelPalette.muted)
                else ranked.forEachIndexed { index, group ->
                    Row(Modifier.fillMaxWidth().clickable { group.metronSeriesId?.let(onSeries) ?: group.issues.firstOrNull()?.id?.let(onIssue) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}.", Modifier.width(25.dp))
                        CoverArt(group.cover, group.title, Modifier.size(36.dp, 48.dp))
                        Text(group.title, Modifier.weight(1f).padding(start = 9.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${group.average?.display(strings)} ★ · ${group.rated.size}", color = PanelPalette.gold, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            AnalyticsCard(strings.getString(R.string.ui_favorite_publication_eras)) {
                if (data.byDecade.isEmpty()) Text(strings.getString(R.string.ui_publication_eras_appear_after_rating_dated_issues), color = PanelPalette.muted)
                else data.byDecade.forEach { era -> Text(strings.getString(R.string.ui_s_5_rated, era.decade, era.average.display(strings), era.count)) }
            }
        }
        item {
            AnalyticsCard(strings.getString(R.string.global_reading)) {
                if (data.byMonth.isEmpty()) Text(strings.getString(R.string.ui_monthly_activity_appears_as_you_complete_issues_existing_rec), color = PanelPalette.muted)
                else {
                    var running = 0
                    data.byMonth.forEach { month ->
                        running += month.count
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${month.year}-${month.month.toString().padStart(2, '0')}", Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge)
                            Text(strings.getString(R.string.ui_read_total, month.count, running), Modifier.weight(1f),
                                color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider(color = PanelPalette.border)
                    }
                }
                if (data.missingCompletionDates > 0) Text(strings.getString(R.string.ui_older_completed_issues_have_no_completion_date, data.missingCompletionDates), color = PanelPalette.muted)
                val recent = remember(readingEvents, historyIssues) {
                    readingEvents.filter { it.readDate != null }
                        .sortedWith(compareByDescending<ReadingEvent> { it.readDate }
                            .thenByDescending { it.readTime }.thenByDescending { it.createdAt })
                        .distinctBy { it.issueId }.take(5).mapNotNull { event ->
                            historyIssues[event.issueId]?.let { event.id.readingUniverse() to it }
                        }
                }
                if (recent.isNotEmpty()) {
                    Text(strings.getString(R.string.ui_recently_read), fontWeight = FontWeight.Bold)
                    recent.forEach { (home, issue) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CoverArt(issue.image, issue.title, Modifier.size(32.dp, 44.dp))
                            Text("${home.label} · #${issue.number.ifBlank { "?" }} ${issue.series.ifBlank { issue.title }}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
