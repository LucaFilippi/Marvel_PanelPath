package com.lucafilippi.panelpath.data

import android.content.res.Resources
import com.google.gson.JsonObject
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal class GcdProvider(
    private val readLogin: () -> ProviderLogin?,
    private val hasCredentials: () -> Boolean,
    private val strings: () -> Resources,
    private val http: CatalogHttp = CatalogHttp(
        "https://www.comics.org/api/".toHttpUrl(),
        authenticated = listOf(Quota(25, 60_000), Quota(2_000, 86_400_000)),
        guest = listOf(Quota(30, 3_600_000))
    )
) : ComicDataProvider {
    override val type = ComicProvider.GCD
    override val capabilities = ProviderCapabilities(anonymousAccess = true)
    override fun configured() = hasCredentials()
    override fun invalidate() = http.invalidate()

    private fun auth(login: ProviderLogin?) = login?.let { Credentials.basic(it.username, it.password, Charsets.UTF_8) }

    private suspend fun request(vararg segments: String, page: Int = 1, login: ProviderLogin? = readLogin(), cached: Boolean = true) =
        http.get(segments.toList(), if (page > 1) mapOf("page" to page.toString()) else emptyMap(),
            authorization = auth(login), cacheMs = if (cached) 300_000 else 0)

    override suspend fun test(login: ProviderLogin?) = strings().catalogCall {
        require(request("series", "name", "Amazing Spider-Man", login = login ?: readLogin(), cached = false).field("results")?.isJsonArray == true)
    }

    private suspend fun search(q: String, page: Int) = request("series", "name", q, page = page)
    private suspend fun oneSeries(id: Int) = request("series", id.toString())

    override suspend fun series(q: String, page: Int) = strings().catalogCall {
        val json = search(splitIssueQuery(q).first, page)
        json.page(json.objects("results").mapNotNull(::gcdSeries))
    }

    override suspend fun searchIssues(q: String, page: Int) = strings().catalogCall {
        val (title, number) = splitIssueQuery(q)
        val json = search(title, page)
        val items = json.objects("results").flatMap { row ->
            val parent = gcdSeries(row) ?: return@flatMap emptyList()
            val matches = gcdIssuePreviews(row, parent).asSequence()
            if (number == null) matches.take(2).toList()
            else matches.filter { it.number.equals(number, ignoreCase = true) }.toList()
        }
        json.page(items)
    }

    override suspend fun seriesDetail(id: Int) = strings().catalogCall {
        val series = gcdSeries(oneSeries(id)) ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        if (series.id != type.key(id)) throw CatalogRequestException(ProviderError.NOT_FOUND)
        series
    }

    override suspend fun issues(seriesId: Int, page: Int) = strings().catalogCall {
        val row = oneSeries(seriesId)
        val parent = gcdSeries(row)?.takeIf { it.id == type.key(seriesId) }
            ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        val list = gcdIssuePreviews(row, parent)
        val from = ((page.toLong() - 1) * 30).coerceIn(0, list.size.toLong()).toInt()
        val to = (from + 30).coerceAtMost(list.size)
        Page(list.size, "next".takeIf { to < list.size }, list.subList(from, to))
    }

    override suspend fun issue(id: Int) = strings().catalogCall {
        val row = request("issue", id.toString())
        val parentId = gcdExternalId(row.text("series"), "series")
            ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        val parent = gcdSeries(oneSeries(parentId))?.takeIf { it.id == type.key(parentId) }
            ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        gcdIssue(row, parent)?.takeIf { it.id == type.key(id) } ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
    }
}

internal fun splitIssueQuery(query: String): Pair<String, String?> {
    val match = Regex("^(.+?)\\s*#\\s*([\\p{L}\\p{N}][\\p{L}\\p{N}./-]*)$").matchEntire(query.trim())
    return if (match == null) query.trim() to null else match.groupValues[1].trim() to match.groupValues[2]
}

private fun <T> JsonObject.page(items: List<T>) = Page(int("count") ?: items.size, text("next"), items)

internal fun gcdExternalId(value: String?, type: String): Int? {
    val url = value?.toHttpUrlOrNull() ?: return null
    val path = url.pathSegments.filter(String::isNotEmpty)
    if (!url.isHttps || url.host != "www.comics.org" || path.size != 3 || path[0] != "api" || path[1] != type) return null
    return path[2].toIntOrNull()?.takeIf { it in 1..Int.MAX_VALUE / 2 }
}

internal fun gcdSeries(row: JsonObject): CatalogSeries? {
    val id = gcdExternalId(row.text("api_url"), "series") ?: return null
    val publisher = when (gcdExternalId(row.text("publisher"), "publisher")) {
        Universe.MARVEL.gcdPublisherId -> CatalogPublisher(78, "Marvel")
        Universe.DC.gcdPublisherId -> CatalogPublisher(54, "DC")
        3174 -> CatalogPublisher(3174, "Marvel UK")
        else -> return null
    }
    val count = row.field("active_issues")?.takeIf { it.isJsonArray }?.asJsonArray?.size()
    return CatalogSeries(ComicProvider.GCD.key(id), row.text("name"), row.int("year_began"),
        publisher, count, row.text("notes"), links = CatalogLinks(gcd = id))
}

private fun CatalogSeries.reference() = CatalogIssueSeries(id, series, publisher, volume, yearBegan)

internal fun gcdIssuePreviews(row: JsonObject, parent: CatalogSeries): List<CatalogIssue> {
    val descriptors = row.array("issue_descriptors")
    return row.array("active_issues").mapIndexedNotNull { index, item ->
        val id = gcdExternalId(item.takeIf { it.isJsonPrimitive }?.asString, "issue") ?: return@mapIndexedNotNull null
        val descriptor = descriptors.getOrNull(index)?.takeIf { it.isJsonPrimitive }?.asString
        CatalogIssue(ComicProvider.GCD.key(id), parent.reference(), descriptor?.substringBefore(" [")?.trim(),
            issue = descriptor?.takeIf { it.contains(" [") }?.let { label -> parent.series?.let { "$it #$label" } },
            publisher = parent.publisher, links = CatalogLinks(gcd = id),
            variant = descriptor?.substringAfter(" [", "")?.removeSuffix("]")?.takeIf(String::isNotBlank))
    }
}

internal fun gcdIssue(row: JsonObject, parent: CatalogSeries): CatalogIssue? {
    val id = gcdExternalId(row.text("api_url"), "issue") ?: return null
    val variant = row.text("variant_name") ?: row.text("descriptor")?.substringAfter(" [", "")
        ?.removeSuffix("]")?.takeIf(String::isNotBlank)
    val number = row.text("number")
    val title = row.text("title") ?: if (variant != null && number != null) {
        parent.series?.let { "$it #$number [$variant]" }
    } else null
    val date = row.text("key_date")?.removeSuffix("-00")?.removeSuffix("-00")
        ?.takeIf { it.take(4).toIntOrNull()?.let { year -> year > 0 } == true }
        ?: row.text("publication_date")?.let { Regex("\\b(?:18|19|20|21)\\d{2}\\b").find(it)?.value }
    return CatalogIssue(
        id = ComicProvider.GCD.key(id),
        series = parent.reference().copy(volume = row.int("volume") ?: parent.volume),
        number = number, issue = title, image = secureImage(row.text("cover")), coverDate = date,
        desc = row.objects("story_set").firstNotNullOfOrNull { it.text("synopsis") } ?: row.text("notes"),
        publisher = parent.publisher, links = CatalogLinks(gcd = id), variant = variant
    )
}

internal fun secureImage(value: String?): String? = value?.takeIf { it.toHttpUrlOrNull()?.isHttps == true }
