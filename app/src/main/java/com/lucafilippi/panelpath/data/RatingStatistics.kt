package com.lucafilippi.panelpath.data

import java.time.YearMonth

fun ReadingEvent.readingYear(): Int? = date()?.year ?: readMonth?.let {
    runCatching { YearMonth.parse(it).year }.getOrNull()
}

data class ArtComparison(val issue: SavedIssue, val difference: Int)

data class RatingStatistics(
    val averages: Map<RatingCategory, Double?>,
    val ratedCovers: Int,
    val fiveStarCovers: Int,
    val topCovers: List<SavedIssue>,
    val topCoverSeries: List<SeriesRating>,
    val byPublisher: Map<String, Double>,
    val comparisons: List<ArtComparison>
) {
    val averageCoverRating get() = averages[RatingCategory.COVER]
    val averageDifference = comparisons.takeIf { it.isNotEmpty() }?.map { it.difference }?.average()
    val standoutCovers = comparisons.filter { it.issue.coverRating == 5 && it.difference > 0 }
        .sortedByDescending { it.difference }
    val standoutInteriors = comparisons.filter { it.issue.artworkRating == 5 && it.difference < 0 }
        .sortedBy { it.difference }
}

// Wrapped uses the reading year, including month-only records. A reread never adds another vote.
fun ratingStatistics(issues: List<SavedIssue>, series: List<SavedSeries>, events: List<ReadingEvent>,
    year: Int? = null): RatingStatistics {
    val readIds = year?.let { events.filter { it.readingYear() == year }.mapTo(mutableSetOf()) { it.issueId } }
    val unique = issues.distinctBy { it.id }.filter { readIds == null || it.id in readIds }
    val covers = unique.filter { it.coverRating != null }
        .sortedWith(compareByDescending<SavedIssue> { it.coverRating }.thenBy { it.title }.thenBy { it.id })
    val parents = catalogSeriesIndex(series)
    val publishers = covers.groupBy { issue ->
        issue.publisher?.trim()?.ifBlank { null } ?: parents[issue.metronSeriesId]?.publisher?.trim()
    }.mapNotNull { (publisher, rows) ->
        if (publisher.isNullOrBlank()) null else publisher to rows.map { it.coverRating!! }.average()
    }.toMap().toSortedMap()
    val pairs = covers.mapNotNull { issue ->
        issue.artworkRating?.let { ArtComparison(issue, issue.coverRating!! - it) }
    }
    return RatingStatistics(
        averages = RatingCategory.entries.associateWith { category ->
            unique.mapNotNull { it.score(category) }.takeIf { it.isNotEmpty() }?.average()
        },
        ratedCovers = covers.size, fiveStarCovers = covers.count { it.coverRating == 5 },
        topCovers = covers.take(10),
        topCoverSeries = seriesRatings(covers, series, RatingCategory.COVER)
            .sortedWith(compareByDescending<SeriesRating> { it.average }.thenByDescending { it.rated.size }
                .thenBy { it.title }).take(10),
        byPublisher = publishers, comparisons = pairs
    )
}
