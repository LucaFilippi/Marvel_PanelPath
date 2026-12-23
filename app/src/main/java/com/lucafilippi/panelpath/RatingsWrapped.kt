package com.lucafilippi.panelpath

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lucafilippi.panelpath.data.*

@Composable internal fun RatingsWrapped(issues: List<SavedIssue>, series: List<SavedSeries>,
    events: List<ReadingEvent>, onIssue: (String) -> Unit, onSeries: (Int) -> Unit) {
    val strings = LocalContext.current.resources
    val years = remember(events) { events.mapNotNull { it.readingYear() }.distinct().sortedDescending() }
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    val stats = remember(issues, series, events, year) { ratingStatistics(issues, series, events, year) }
    AnalyticsCard(strings.getString(R.string.ratings_wrapped)) {
        AnalyticsChoice(strings.getString(R.string.ratings_year), year, listOf(null) + years,
            { it?.toString() ?: strings.getString(R.string.ratings_all_time) }) { year = it }
        if (year != null) Text(strings.getString(R.string.ratings_scope),
            color = PanelPalette.muted, style = MaterialTheme.typography.bodySmall)
        stats.averages.forEach { (category, average) ->
            AnalyticsBar(category.label(strings), average?.let { "${it.display(strings)} ★" } ?: "—",
                (average ?: 0.0).toFloat() / 5, if (category == RatingCategory.COVER) PanelPalette.gold else PanelPalette.accent)
        }
        if (stats.ratedCovers == 0) {
            Text(strings.getString(R.string.ratings_no_cover), color = PanelPalette.muted)
            return@AnalyticsCard
        }
        AnalyticsMetrics(listOf(strings.getString(R.string.ratings_count) to stats.ratedCovers.toString(),
            strings.getString(R.string.ratings_perfect) to stats.fiveStarCovers.toString()))
        CoverShelf(R.string.ratings_top, stats.topCovers, onIssue)
        Text(strings.getString(R.string.ratings_series), fontWeight = FontWeight.Bold)
        stats.topCoverSeries.take(5).forEach { group ->
            Row(Modifier.fillMaxWidth().clickable {
                group.metronSeriesId?.let(onSeries) ?: onIssue(group.issues.first().id)
            }.padding(vertical = 6.dp)) {
                Text(group.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${group.average?.display(strings)} ★ · ${group.rated.size}", color = PanelPalette.gold)
            }
        }
        if (stats.byPublisher.isNotEmpty()) Text(strings.getString(R.string.ratings_publishers), fontWeight = FontWeight.Bold)
        stats.byPublisher.forEach { (publisher, average) ->
            AnalyticsBar(publisher, "${average.display(strings)} ★", average.toFloat() / 5, PanelPalette.gold)
        }
        stats.averageDifference?.let { delta ->
            HorizontalDivider(color = PanelPalette.border)
            Text(strings.getQuantityString(R.plurals.ratings_gap, stats.comparisons.size, stats.comparisons.size), style = MaterialTheme.typography.labelLarge)
            Text((if (delta > 0) "+" else "") + delta.display(strings) + " ★",
                style = MaterialTheme.typography.headlineSmall, color = PanelPalette.gold)
        }
        CoverShelf(R.string.ratings_cover_wins, stats.standoutCovers.map { it.issue }, onIssue, paired = true)
        CoverShelf(R.string.ratings_art_wins, stats.standoutInteriors.map { it.issue }, onIssue, paired = true)
    }
}

@Composable private fun CoverShelf(title: Int, issues: List<SavedIssue>, onIssue: (String) -> Unit, paired: Boolean = false) {
    if (issues.isEmpty()) return
    val strings = LocalContext.current.resources
    Text(strings.getString(title), fontWeight = FontWeight.Bold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(issues, key = { it.id }) { issue ->
            Column(Modifier.width(if (paired) 144.dp else 108.dp).clickable { onIssue(issue.id) },
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CoverArt(issue.image, issue.title, Modifier.fillMaxWidth().aspectRatio(0.66f), ContentScale.Fit, cacheOnly = true)
                Text(issue.series.ifBlank { issue.title } + issue.number.takeIf { it.isNotBlank() }?.let { " #$it" }.orEmpty(),
                    style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (paired) strings.getString(R.string.ratings_pair, issue.coverRating, issue.artworkRating)
                    else "${issue.coverRating} ★", style = MaterialTheme.typography.labelMedium, color = PanelPalette.gold)
                val artists = issue.credits.orEmpty().filter { it.category() == RatingCategory.COVER }.map { it.name }.distinct()
                if (artists.isNotEmpty()) Text(artists.joinToString(), style = MaterialTheme.typography.bodySmall,
                    color = PanelPalette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
