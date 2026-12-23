package com.lucafilippi.panelpath.data

import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex

private val placeholder = Regex("(?i)^(?:series|issue|série|quadrinho)\\s*#\\s*\\d*\\s*$")

fun String?.validTitle(): String? = this?.trim()?.takeIf { it.isNotEmpty() && !placeholder.matches(it) }
fun String?.seriesLabel() = validTitle() ?: "Series title unavailable"
fun String?.issueLabel() = validTitle() ?: "Issue title unavailable"
fun CatalogIssue.officialTitle(): String? = issue.validTitle() ?: series?.name.validTitle()?.let { name ->
    number?.takeIf { it.isNotBlank() }?.let { "$name #$it" } ?: name
}
fun SavedSeries.withMetadata(dto: CatalogSeries) = copy(
    title = dto.series.validTitle() ?: title, year = dto.yearBegan ?: year, volume = dto.volume ?: volume,
    publisher = dto.publisher?.name ?: publisher, description = description ?: dto.desc,
    issueCount = dto.issueCount ?: issueCount
)
fun SavedIssue.withMetadata(dto: CatalogIssue) = copy(
    title = dto.issue.validTitle() ?: title.validTitle()?.takeUnless { it == series && number.isNotBlank() } ?: dto.officialTitle() ?: title,
    series = dto.series?.name.validTitle() ?: series,
    metronSeriesId = dto.series?.id?.takeIf { ComicProvider.fromKey(it) != null } ?: metronSeriesId,
    number = dto.number?.takeIf { it.isNotBlank() } ?: number,
    publicationDate = dto.coverDate ?: publicationDate,
    year = dto.coverDate?.take(4)?.toIntOrNull() ?: year,
    seriesStartYear = dto.series?.yearBegan ?: seriesStartYear,
    coverVariant = coverVariant ?: dto.variant,
    credits = mergeCredits(dto.credits, dto.variant),
    volume = dto.series?.volume ?: volume, image = image ?: dto.image?.takeUnless { differentVariant(dto.variant) },
    description = description ?: dto.desc, publisher = dto.publisher?.name ?: dto.series?.publisher?.name ?: publisher
)

data class MetadataProgress(val checked: Int, val total: Int, val repaired: Int, val unresolved: Int, val running: Boolean, val warning: String? = null) {
    val summary get() = "$checked / $total checked · $repaired updated · $unresolved unresolved" + (warning?.let { "\n$it" } ?: "")
}

class MetadataRepair(private val db: PanelDatabase,
    private val fetchSeries: suspend (Int) -> ApiResult<CatalogSeries>,
    private val fetchIssue: suspend (Int) -> ApiResult<CatalogIssue>) {
    private val lock = Mutex()
    private val attempted = mutableMapOf<String, Long>()

    suspend fun run(force: Boolean, canFetch: (Int) -> Boolean = { true }, report: (MetadataProgress) -> Unit) {
        if (!lock.tryLock()) return
        try {
            val now = System.currentTimeMillis()
            fun eligible(key: String) = force || now - (attempted[key] ?: 0L) > 3_600_000
            val series = db.backup().series().filter { canFetch(it.metronId) && (it.title.validTitle() == null || it.year == null || it.volume == null) && eligible("s:${it.metronId}") }
            val issues = db.backup().issues().filter { it.metronId != null && canFetch(it.metronId) && (it.title.validTitle() == null || it.title == it.series || it.series.validTitle() == null || it.metronSeriesId == null ||
                (force && (it.publicationDate == null || it.volume == null))) && eligible("i:${it.metronId}") }
            val total = series.size + issues.size
            var checked = 0
            var repaired = 0
            var failures = 0
            var warning: String? = null
            var stopped = false
            fun publish(running: Boolean) = report(MetadataProgress(checked, total, repaired, failures + if (running) 0 else total - checked, running, warning))
            fun failed(result: ApiResult.Failure) {
                failures++
                warning = result.message
                stopped = result.retryLater
            }
            publish(true)
            for (row in series) {
                if (stopped) break
                attempted["s:${row.metronId}"] = now
                when (val result = fetchSeries(row.metronId)) {
                    is ApiResult.Failure -> failed(result)
                    is ApiResult.Success -> {
                        val dto = result.value
                        if (dto.id != row.metronId || dto.series.validTitle() == null) failures++
                        else if (db.withTransaction {
                            val current = db.sagas().seriesById(row.id) ?: return@withTransaction false
                            val updated = current.withMetadata(dto)
                            if (current == updated) false else { db.sagas().updateSeries(updated); true }
                        }) repaired++
                    }
                }
                checked++
                publish(true)
            }
            for (row in issues) {
                if (stopped) break
                val id = row.metronId ?: continue
                attempted["i:$id"] = now
                when (val result = fetchIssue(id)) {
                    is ApiResult.Failure -> failed(result)
                    is ApiResult.Success -> {
                        val dto = result.value
                        if (dto.id != id || (dto.officialTitle() == null && row.title.validTitle() == null)) failures++
                        else if (db.withTransaction {
                            val current = db.issues().byId(row.id) ?: return@withTransaction false
                            val updated = current.withMetadata(dto)
                            if (current == updated) false else { db.issues().update(updated); true }
                        }) repaired++
                    }
                }
                checked++
                publish(true)
            }
            publish(false)
        } finally { lock.unlock() }
    }
}
