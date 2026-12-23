package com.lucafilippi.panelpath.data

import android.content.res.Resources
import android.text.Html
import com.google.gson.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

internal class ComicVineProvider(
    private val readLogin: () -> ProviderLogin?,
    private val hasCredentials: () -> Boolean,
    private val strings: () -> Resources,
    private val http: CatalogHttp = CatalogHttp(
        "https://comicvine.gamespot.com/api/".toHttpUrl(),
        authenticated = listOf(Quota(200, 3_600_000)),
        intervalMs = 1_050
    )
) : ComicDataProvider {
    override val type = ComicProvider.COMIC_VINE
    override val capabilities = ProviderCapabilities(anonymousAccess = false)
    override fun configured() = hasCredentials()
    override fun invalidate() = http.invalidate()

    private suspend fun request(
        path: List<String>,
        query: Map<String, String> = emptyMap(),
        login: ProviderLogin? = readLogin(),
        cached: Boolean = true
    ): JsonObject {
        val key = login?.password ?: throw CatalogRequestException(ProviderError.MISSING_CREDENTIALS)
        return http.get(path, query + ("format" to "json"), apiKey = key, cacheMs = if (cached) 300_000 else 0) {
            when (it.int("status_code")) {
                1 -> Unit
                100 -> throw CatalogRequestException(ProviderError.AUTHENTICATION)
                101 -> throw CatalogRequestException(ProviderError.NOT_FOUND)
                107 -> throw CatalogRequestException(ProviderError.RATE_LIMIT)
                else -> throw CatalogRequestException(ProviderError.UNAVAILABLE)
            }
        }
    }

    override suspend fun test(login: ProviderLogin?) = strings().catalogCall {
        require(request(listOf("volumes"), mapOf("limit" to "1", "field_list" to "id"),
            login ?: readLogin(), cached = false).field("results")?.isJsonArray == true)
    }

    private suspend fun volume(id: Int): CatalogSeries? {
        val row = request(listOf("volume", "4050-$id"), mapOf("field_list" to SERIES_FIELDS)).obj("results") ?: return null
        return vineSeries(row).takeIf { it?.id == type.key(id) }
    }

    private suspend fun search(q: String, resource: String, fields: String, page: Int) =
        request(listOf("search"), mapOf("query" to q, "resources" to resource, "field_list" to fields,
            "limit" to SEARCH_PAGE.toString(), "offset" to ((page - 1L) * SEARCH_PAGE).toString()))

    private suspend fun seriesPage(q: String, page: Int): Page<CatalogSeries> {
        val json = search(q, "volume", SERIES_FIELDS, page)
        val rows = json.objects("results")
        val series = rows.mapNotNull { row ->
            if (row.obj("publisher") == null) row.int("id")?.positiveId()?.let { volume(it) } else vineSeries(row)
        }
        return json.page(page, SEARCH_PAGE, series)
    }

    override suspend fun series(q: String, page: Int) = strings().catalogCall { seriesPage(splitIssueQuery(q).first, page) }

    override suspend fun searchIssues(q: String, page: Int) = strings().catalogCall {
        val (title, number) = splitIssueQuery(q)
        if (number != null) {
            val parents = seriesPage(title, page)
            val matches = parents.results.flatMap { parent ->
                val id = type.externalId(parent.id)
                request(listOf("issues"), mapOf(
                    "filter" to "volume:$id,issue_number:$number", "field_list" to ISSUE_FIELDS, "limit" to "30"
                )).objects("results").mapNotNull { vineIssue(it, parent) }
            }
            Page(parents.count, parents.next, matches)
        } else {
            val json = search(title, "issue", ISSUE_FIELDS, page)
            val parents = mutableMapOf<Int, CatalogSeries?>()
            val issues = json.objects("results").mapNotNull { row ->
                val parentId = row.obj("volume")?.int("id")?.positiveId() ?: return@mapNotNull null
                val parent = if (parents.containsKey(parentId)) parents[parentId]
                    else volume(parentId).also { parents[parentId] = it }
                parent?.let { vineIssue(row, it) }
            }
            json.page(page, SEARCH_PAGE, issues)
        }
    }

    override suspend fun seriesDetail(id: Int) = strings().catalogCall {
        volume(id) ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
    }

    override suspend fun issues(seriesId: Int, page: Int) = strings().catalogCall {
        val parent = volume(seriesId) ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        val size = 30
        val json = request(listOf("issues"), mapOf(
            "filter" to "volume:$seriesId", "sort" to "cover_date:asc", "offset" to ((page - 1L) * size).toString(), "limit" to size.toString(),
            "field_list" to ISSUE_FIELDS
        ))
        json.page(page, size, json.objects("results").mapNotNull { vineIssue(it, parent) })
    }

    override suspend fun issue(id: Int) = strings().catalogCall {
        val row = request(listOf("issue", "4000-$id"), mapOf("field_list" to "$ISSUE_FIELDS,person_credits")).obj("results")
            ?.takeIf { it.int("id") == id } ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        val parent = row.obj("volume")?.int("id")?.positiveId()?.let { volume(it) }
            ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
        vineIssue(row, parent) ?: throw CatalogRequestException(ProviderError.NOT_FOUND)
    }

    companion object {
        private const val SEARCH_PAGE = 8
        private const val SERIES_FIELDS = "id,name,publisher,start_year,count_of_issues,deck,description,image,site_detail_url"
        private const val ISSUE_FIELDS = "id,name,issue_number,cover_date,store_date,deck,description,image,volume,site_detail_url"
    }
}

internal fun vineSeries(row: JsonObject): CatalogSeries? {
    val id = row.int("id")?.takeIf { it in 1..Int.MAX_VALUE / 2 } ?: return null
    val publisher = row.obj("publisher") ?: return null
    val publisherId = publisher.int("id") ?: 0
    val name = publisher.text("name")?.takeIf { publisherUniverse(it) != null }
        ?: if (publisherId == 10 && publisher.text("name").isNullOrBlank()) "DC Comics" else return null
    return CatalogSeries(ComicProvider.COMIC_VINE.key(id), row.text("name"), row.int("start_year"),
        CatalogPublisher(publisherId, name), row.int("count_of_issues"),
        row.text("deck") ?: row.text("description")?.plainText(), image = vineCover(row), links = CatalogLinks(comicVine = id))
}

internal fun vineIssue(row: JsonObject, parent: CatalogSeries): CatalogIssue? {
    val id = row.int("id")?.takeIf { it in 1..Int.MAX_VALUE / 2 } ?: return null
    if (row.obj("volume")?.int("id")?.let(ComicProvider.COMIC_VINE::key) != parent.id) return null
    return CatalogIssue(ComicProvider.COMIC_VINE.key(id),
        CatalogIssueSeries(parent.id, parent.series, parent.publisher, yearBegan = parent.yearBegan),
        row.text("issue_number"), row.text("name"), vineCover(row),
        row.text("cover_date") ?: row.text("store_date"), row.text("deck") ?: row.text("description")?.plainText(),
        parent.publisher, CatalogLinks(comicVine = id), credits = row.objects("person_credits").creatorCredits())
}

private fun vineCover(row: JsonObject) = row.obj("image")?.let {
    secureImage(it.text("medium_url") ?: it.text("small_url") ?: it.text("original_url"))
}
private fun String.plainText() = Html.fromHtml(this, Html.FROM_HTML_MODE_COMPACT).toString().trim()
private fun <T> JsonObject.page(page: Int, pageSize: Int, items: List<T>): Page<T> {
    val total = int("number_of_total_results") ?: items.size
    return Page(total, "next".takeIf { page * pageSize.toLong() < total }, items)
}
