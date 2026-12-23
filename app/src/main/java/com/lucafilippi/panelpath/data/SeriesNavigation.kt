package com.lucafilippi.panelpath.data

internal data class SeriesRow(val saved: SavedIssue?, val catalog: CatalogIssue?) {
    val key = saved?.let { "local-${it.id}" } ?: "remote-${requireNotNull(catalog).id}"
    val number = saved?.number?.takeIf { it.isNotBlank() } ?: catalog?.number.orEmpty()
    val label = number.takeIf { it.isNotBlank() }?.let { "#" + it.removePrefix("#") }
        ?: saved?.title ?: catalog?.issue ?: "—"
    val read = saved?.status == ReadingStatus.COMPLETED
    val date = (catalog?.coverDate ?: saved?.publicationDate)?.takeIf { it.take(4).toIntOrNull() != null }
}

internal data class SeriesNavigation(
    val rows: List<SeriesRow>, val last: SeriesRow?, val nextIndex: Int,
    val completed: Int, val total: Int?, val needsPage: Boolean, val finished: Boolean
) {
    val next get() = rows.getOrNull(nextIndex)
}

private val numericPrefix = Regex("""^[+-]?\d+(?:\.\d+)?""")

// Dates take precedence over numbering resets. Keep catalog order for undated
// specials. Only reconstruct number order when there is no catalog sequence.
private fun publicationOrder(rows: List<SeriesRow>): List<SeriesRow> {
    if (rows.all { it.catalog != null } && rows.none { it.date != null }) return rows
    if (rows.all { it.date != null }) return rows.sortedBy { it.date }
    val indexed = rows.map { row ->
        val number = row.number.trim().removePrefix("#")
        val prefix = numericPrefix.find(number)?.value
        Triple(row, prefix?.toBigDecimalOrNull(), number.drop(prefix?.length ?: 0).lowercase())
    }
    val numeric = indexed.filter { it.second != null }.sortedWith(compareBy({ it.second }, { it.third })).iterator()
    val sequence = if (rows.all { it.catalog != null }) rows else indexed.map {
        if (it.second != null) numeric.next().first else it.first
    }
    val dated = sequence.filter { it.date != null }.sortedBy { it.date }.iterator()
    return sequence.map { if (it.date != null) dated.next() else it }
}

internal fun seriesNavigation(
    series: SavedSeries, issues: List<SavedIssue>, catalog: List<CatalogIssue>,
    count: Int?, hasNext: Boolean, catalogComplete: Boolean
): SeriesNavigation {
    val ids = series.catalogLinks().keys().toSet()
    val local = issues.filter { !it.collectionOnly && it.metronSeriesId in ids }
    val byKey = local.flatMap { issue -> issue.catalogLinks().keys().map { it to issue } }.toMap()
    val seen = mutableSetOf<String>()
    val rows = buildList {
        for (item in catalog) {
            val parent = item.series?.id ?: 0
            if (parent != 0 && parent !in ids) continue
            val saved = byKey[item.id] ?: item.links.keys().firstNotNullOfOrNull { byKey[it] }
            val row = SeriesRow(saved, item)
            if (seen.add(row.key)) add(row)
        }
        for (issue in local) if (seen.add("local-${issue.id}")) add(SeriesRow(issue, null))
    }
    val ordered = publicationOrder(rows)
    // completedAt is maintained by ReadingLog, including edits and rereads.
    val lastIndex = ordered.indices.filter { ordered[it].read }
        .maxWithOrNull(compareBy<Int> { ordered[it].saved?.completedAt }.thenBy { it }) ?: -1
    val last = ordered.getOrNull(lastIndex)
    val after = (lastIndex + 1 until ordered.size).firstOrNull { !ordered[it].read }
    val needsPage = hasNext && (last?.catalog == null && last != null ||
        after == null || ordered[after].catalog == null)
    val next = if (needsPage) -1 else after ?: ordered.indexOfFirst { !it.read }
    val completed = ordered.count { it.read }
    val total = count?.takeIf { it > 0 }?.coerceAtLeast(ordered.size)
        ?: ordered.size.takeIf { catalogComplete && it > 0 }
    return SeriesNavigation(ordered, last, next, completed, total, needsPage,
        !hasNext && completed > 0 && completed == total && completed == ordered.size)
}
