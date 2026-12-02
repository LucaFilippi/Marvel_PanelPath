package com.lucafilippi.panelpath.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Only nullable metadata is added. The existing UUIDs, foreign keys, and indexes keep their values.
val CATALOG_MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("issues", "saved_series").forEach { table ->
            listOf("linkedMetronId", "gcdId", "comicVineId").forEach { column ->
                db.execSQL("ALTER TABLE $table ADD COLUMN $column INTEGER")
            }
        }
        db.execSQL("ALTER TABLE issues ADD COLUMN seriesStartYear INTEGER")
        db.execSQL("ALTER TABLE issues ADD COLUMN coverVariant TEXT")
        db.execSQL("ALTER TABLE saved_series ADD COLUMN source TEXT")
    }
}

internal fun SavedIssue.catalogLinks() = CatalogLinks(linkedMetronId, gcdId, comicVineId).let {
    metronId?.let(it::withKey) ?: it
}

internal fun SavedSeries.catalogLinks() = CatalogLinks(linkedMetronId, gcdId, comicVineId).withKey(metronId)

internal fun SavedIssue.addCatalogLinks(links: CatalogLinks) = catalogLinks().adding(links).let {
    copy(linkedMetronId = it.metron, gcdId = it.gcd, comicVineId = it.comicVine)
}

internal fun SavedSeries.addCatalogLinks(links: CatalogLinks) = catalogLinks().adding(links).let {
    copy(linkedMetronId = it.metron, gcdId = it.gcd, comicVineId = it.comicVine,
        source = source ?: ComicProvider.fromKey(metronId)?.source?.name)
}

internal fun SavedIssue.matchesCatalogId(key: Int) = key in catalogLinks().keys()

internal fun SavedSeries.matchesCatalogId(key: Int?) = key != null && key in catalogLinks().keys()

internal fun catalogSeriesIndex(series: List<SavedSeries>): Map<Int, SavedSeries> {
    val linked = series.flatMap { item -> item.catalogLinks().keys().map { it to item } }
        .groupBy({ it.first }, { it.second }).mapNotNull { (key, candidates) ->
            candidates.singleOrNull()?.let { key to it }
        }.toMap()
    return linked + series.associateBy { it.metronId }
}

internal fun List<SavedIssue>.withCanonicalSeries(series: List<SavedSeries>): List<SavedIssue> {
    val index = catalogSeriesIndex(series)
    return map { issue ->
        val key = index[issue.metronSeriesId]?.metronId
        if (key != null && key != issue.metronSeriesId) issue.copy(metronSeriesId = key) else issue
    }
}

internal fun SavedIssue.looksLike(issue: CatalogIssue): Boolean {
    val incomingSeries = issue.series ?: return false
    val publisherName = (issue.publisher ?: incomingSeries.publisher)?.name ?: return false
    val incomingNumber = issue.number?.trim()?.takeIf(String::isNotEmpty) ?: return false
    val incomingYear = incomingSeries.yearBegan ?: incomingSeries.name?.seriesYear() ?: return false
    val currentYear = seriesStartYear ?: series.seriesYear() ?: return false
    val title = incomingSeries.name?.normalizedSeries() ?: return false
    if (title.isBlank() || title != series.normalizedSeries() || currentYear != incomingYear ||
        publisherName.normalizedPublisher() != publisher?.normalizedPublisher() ||
        !incomingNumber.equals(number.trim(), ignoreCase = true)) return false
    if (volume != null && incomingSeries.volume != null && volume != incomingSeries.volume) return false
    if (publicationDate != null && issue.coverDate != null &&
        !publicationDate.startsWith(issue.coverDate) && !issue.coverDate.startsWith(publicationDate)) return false
    return coverVariant.orEmpty().equals(issue.variant.orEmpty(), ignoreCase = true)
}

private fun String.seriesYear() = Regex("\\((\\d{4})(?: series)?\\)$").find(trim())?.groupValues?.get(1)?.toIntOrNull()
private fun String.normalizedSeries() = trim().replace(Regex("\\s*\\(\\d{4}(?: series)?\\)$"), "").searchKey()
private fun String.normalizedPublisher() = searchKey().removeSuffix(" comics")
