package com.lucafilippi.panelpath.data

enum class ComicProvider(val label: String, val source: SourceType) {
    METRON("Metron", SourceType.METRON),
    GCD("Grand Comics Database", SourceType.GCD),
    COMIC_VINE("Comic Vine", SourceType.COMIC_VINE);

    // Keep the positive IDs already stored for Metron. Other providers have disjoint namespaces.
    fun key(id: Int): Int {
        require(id in 1..MAX_ID || (this == METRON && id > 0))
        return when (this) {
            METRON -> id
            GCD -> -2 * id
            COMIC_VINE -> -2 * id - 1
        }
    }

    fun externalId(key: Int): Int {
        require(fromKey(key) == this)
        return if (this == METRON) key else -(key / 2)
    }

    companion object {
        private const val MAX_ID = Int.MAX_VALUE / 2
        fun fromKey(key: Int) = when {
            key > 0 -> METRON
            key <= -2 && key % 2 == 0 && key != Int.MIN_VALUE -> GCD
            key <= -3 && key % 2 != 0 -> COMIC_VINE
            else -> null
        }
    }
}

data class CatalogLinks(val metron: Int? = null, val gcd: Int? = null, val comicVine: Int? = null) {
    fun withKey(key: Int): CatalogLinks = ComicProvider.fromKey(key)?.let { provider ->
        val id = provider.externalId(key)
        when (provider) {
            ComicProvider.METRON -> copy(metron = id)
            ComicProvider.GCD -> copy(gcd = id)
            ComicProvider.COMIC_VINE -> copy(comicVine = id)
        }
    } ?: this

    fun keys() = listOfNotNull(
        metron?.takeIf { it > 0 }?.let(ComicProvider.METRON::key),
        gcd?.takeIf { it in 1..Int.MAX_VALUE / 2 }?.let(ComicProvider.GCD::key),
        comicVine?.takeIf { it in 1..Int.MAX_VALUE / 2 }?.let(ComicProvider.COMIC_VINE::key)
    )

    // Existing links win on conflict. Callers only combine directly identified records.
    fun adding(other: CatalogLinks) = CatalogLinks(metron ?: other.metron, gcd ?: other.gcd, comicVine ?: other.comicVine)
    fun compatible(other: CatalogLinks) =
        (metron == null || other.metron == null || metron == other.metron) &&
        (gcd == null || other.gcd == null || gcd == other.gcd) &&
        (comicVine == null || other.comicVine == null || comicVine == other.comicVine)
}

data class Page<T>(val count: Int = 0, val next: String? = null, val results: List<T> = emptyList())
data class CatalogPublisher(val id: Int = 0, val name: String = "")
data class CatalogSeries(
    val id: Int, val series: String? = null, val yearBegan: Int? = null,
    val publisher: CatalogPublisher? = null, val issueCount: Int? = null,
    val desc: String? = null, val volume: Int? = null, val image: String? = null,
    val links: CatalogLinks = CatalogLinks()
)
data class CatalogIssueSeries(
    val id: Int = 0, val name: String? = null, val publisher: CatalogPublisher? = null,
    val volume: Int? = null,
    @com.google.gson.annotations.SerializedName(value = "year_began", alternate = ["yearBegan"]) val yearBegan: Int? = null
)
data class CatalogIssue(
    val id: Int, val series: CatalogIssueSeries? = null, val number: String? = null,
    val issue: String? = null, val image: String? = null, val coverDate: String? = null,
    val desc: String? = null, val publisher: CatalogPublisher? = null,
    val links: CatalogLinks = CatalogLinks(), val variant: String? = null,
    val credits: List<CreatorCredit>? = null
)

enum class ProviderStatus { NOT_CONFIGURED, UNTESTED, GUEST, CONNECTED, INVALID_CREDENTIALS, RATE_LIMIT, UNAVAILABLE }
enum class ProviderError { MISSING_CREDENTIALS, AUTHENTICATION, RATE_LIMIT, UNAVAILABLE, UNSUPPORTED, NOT_FOUND }

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(
        val message: String, val retryLater: Boolean = false,
        val reason: ProviderError = ProviderError.UNAVAILABLE, val retryAt: Long? = null
    ) : ApiResult<Nothing>
}

class ProviderLogin(val username: String, val password: String)
data class ProviderCapabilities(val anonymousAccess: Boolean)

interface ComicDataProvider {
    val type: ComicProvider
    val capabilities: ProviderCapabilities
    fun configured(): Boolean
    suspend fun series(q: String, page: Int): ApiResult<Page<CatalogSeries>>
    suspend fun searchIssues(q: String, page: Int): ApiResult<Page<CatalogIssue>>
    suspend fun seriesDetail(id: Int): ApiResult<CatalogSeries>
    suspend fun issues(seriesId: Int, page: Int): ApiResult<Page<CatalogIssue>>
    suspend fun issue(id: Int): ApiResult<CatalogIssue>
    suspend fun test(login: ProviderLogin? = null): ApiResult<Unit>
    fun invalidate() {}
}
