package com.lucafilippi.panelpath.data

import android.content.Context
import android.content.res.Resources
import com.lucafilippi.panelpath.security.ProviderCredentials
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class ProviderPreferences(
    val order: List<ComicProvider> = ComicProvider.entries,
    val fallback: Boolean = true,
    val gcdGuest: Boolean = false
)

internal data class ProviderConnection(val status: ProviderStatus, val configured: Boolean)
internal data class CatalogSearchResult<T>(
    val provider: ComicProvider?,
    val result: ApiResult<T>,
    val switchedFrom: ComicProvider? = null,
    val switchReason: ProviderError? = null
)

internal suspend fun <T> searchInOrder(
    order: List<ComicProvider>,
    available: (ComicProvider) -> Boolean,
    fetch: suspend (ComicProvider) -> ApiResult<T>
): CatalogSearchResult<T>? {
    var firstFailure: Pair<ComicProvider, ApiResult.Failure>? = null
    for (provider in order.distinct()) {
        if (!available(provider)) continue
        when (val result = fetch(provider)) {
            is ApiResult.Success -> return CatalogSearchResult(provider, result, firstFailure?.first, firstFailure?.second?.reason)
            is ApiResult.Failure -> {
                if (firstFailure == null) firstFailure = provider to result
            }
        }
    }
    return firstFailure?.let { (provider, failure) -> CatalogSearchResult(provider, failure) }
}

internal class ComicProviderManager(context: Context, private val strings: () -> Resources) {
    private val credentials = ProviderCredentials(context)
    private val store = context.getSharedPreferences("data_providers", Context.MODE_PRIVATE)
    private val metron = MetronRepository({ credentials.read(ComicProvider.METRON) }, credentials::legacyMetronToken,
        { credentials.configured(ComicProvider.METRON) }, strings)
    private val providers: Map<ComicProvider, ComicDataProvider> = listOf(
        metron,
        GcdProvider({ if (store.getBoolean("gcdGuest", false)) null else credentials.read(ComicProvider.GCD) },
            { credentials.configured(ComicProvider.GCD) }, strings),
        ComicVineProvider({ credentials.read(ComicProvider.COMIC_VINE) },
            { credentials.configured(ComicProvider.COMIC_VINE) }, strings)
    ).associateBy { it.type }
    private val mutablePreferences = MutableStateFlow(ProviderPreferences(
        (store.getString("order", null).orEmpty().split(',').mapNotNull { item ->
            ComicProvider.entries.firstOrNull { it.name == item }
        } + ComicProvider.entries).distinct(),
        store.getBoolean("fallback", true), store.getBoolean("gcdGuest", false)
    ))
    val preferences = mutablePreferences.asStateFlow()
    private val mutableConnections = MutableStateFlow(ComicProvider.entries.associateWith(::initialConnection))
    val connections = mutableConnections.asStateFlow()
    private val metronPublishers = CatalogCache<Int?>()
    private val metronSearchSeries = CatalogCache<Page<CatalogSeries>>()
    private val metronSearchIssues = CatalogCache<Page<CatalogIssue>>()
    private val metronSeries = CatalogCache<CatalogSeries>()
    private val metronIssues = CatalogCache<Page<CatalogIssue>>()
    private val metronIssue = CatalogCache<CatalogIssue>()
    private val metronFailures = MutableStateFlow(0)
    private val metronBackoff = MutableStateFlow<ApiResult.Failure?>(null)

    fun hasLegacyMetronToken() = credentials.hasLegacyMetronToken()

    private fun initialConnection(provider: ComicProvider): ProviderConnection {
        val configured = providers.getValue(provider).configured()
        return ProviderConnection(
            if (configured || provider == ComicProvider.GCD) ProviderStatus.UNTESTED else ProviderStatus.NOT_CONFIGURED,
            configured
        )
    }

    private fun record(provider: ComicProvider, result: ApiResult<*>) {
        val configured = providers.getValue(provider).configured()
        val status = when (result) {
            is ApiResult.Success -> if (configured && (provider != ComicProvider.GCD || !preferences.value.gcdGuest))
                ProviderStatus.CONNECTED else ProviderStatus.GUEST
            is ApiResult.Failure -> when (result.reason) {
                ProviderError.AUTHENTICATION -> ProviderStatus.INVALID_CREDENTIALS
                ProviderError.MISSING_CREDENTIALS -> ProviderStatus.NOT_CONFIGURED
                ProviderError.RATE_LIMIT -> ProviderStatus.RATE_LIMIT
                ProviderError.UNAVAILABLE -> ProviderStatus.UNAVAILABLE
                ProviderError.NOT_FOUND, ProviderError.UNSUPPORTED -> return
            }
        }
        mutableConnections.update { it + (provider to ProviderConnection(status, configured)) }
    }

    fun setPreferences(value: ProviderPreferences) {
        val modeChanged = value.gcdGuest != mutablePreferences.value.gcdGuest
        mutablePreferences.value = value
        store.edit().putString("order", value.order.joinToString(",") { it.name })
            .putBoolean("fallback", value.fallback).putBoolean("gcdGuest", value.gcdGuest).apply()
        if (modeChanged) {
            invalidate(ComicProvider.GCD)
            mutableConnections.update { it + (ComicProvider.GCD to initialConnection(ComicProvider.GCD)) }
        }
    }

    fun available(provider: ComicProvider) = providers.getValue(provider).let { it.capabilities.anonymousAccess || it.configured() }

    fun remove(provider: ComicProvider) {
        credentials.delete(provider)
        invalidate(provider)
        mutableConnections.update { it + (provider to initialConnection(provider)) }
    }

    suspend fun test(provider: ComicProvider, login: ProviderLogin? = null): ApiResult<Unit> {
        val result = providers.getValue(provider).test(login)
        if (result is ApiResult.Success && login != null) {
            credentials.save(provider, login)
            if (provider == ComicProvider.GCD && preferences.value.gcdGuest) {
                setPreferences(preferences.value.copy(gcdGuest = false))
            }
            invalidate(provider)
        }
        if (login == null || result is ApiResult.Success || !credentials.configured(provider)) record(provider, result)
        return result
    }

    private fun invalidate(provider: ComicProvider) {
        providers.getValue(provider).invalidate()
        if (provider == ComicProvider.METRON) {
            listOf(metronPublishers, metronSearchSeries, metronSearchIssues, metronSeries, metronIssues, metronIssue).forEach { it.clear() }
            metronBackoff.value = null
            metronFailures.value = 0
        }
    }

    suspend fun searchSeries(q: String, page: Int, provider: ComicProvider?, pinned: ComicProvider?, universe: Universe) =
        search(provider, pinned) { type, api ->
            val result = call(type, metronSearchSeries, "$universe/$page/$q") {
                if (type == ComicProvider.METRON) metron.series(q, page, universe, publisherId(universe))
                else api.series(q, page)
            }
            if (result is ApiResult.Success) ApiResult.Success(result.value.copy(
                results = result.value.results.filter { publisherUniverse(it.publisher?.name) == universe }
            )) else result
        }

    suspend fun searchIssues(q: String, page: Int, provider: ComicProvider?, pinned: ComicProvider?, universe: Universe) =
        search(provider, pinned) { type, api ->
            val result = call(type, metronSearchIssues, "$universe/$page/$q") {
                if (type == ComicProvider.METRON) metron.searchIssues(q, page, universe, publisherId(universe))
                else api.searchIssues(q, page)
            }
            scopeIssues(result, universe)
        }

    private suspend fun publisherId(universe: Universe): Int? =
        (call(ComicProvider.METRON, metronPublishers, universe.name) { metron.publisherId(universe) }
            as? ApiResult.Success)?.value

    private suspend fun scopeIssues(
        result: ApiResult<Page<CatalogIssue>>, universe: Universe, parent: CatalogSeries? = null
    ): ApiResult<Page<CatalogIssue>> {
        if (result !is ApiResult.Success) return result
        val parents = mutableMapOf<Int, CatalogSeries?>()
        val issues = result.value.results.mapNotNull { row ->
            val seriesId = row.series?.id
            val series = if (parent?.id == seriesId) parent else null
            val enriched = if (series != null) row.withPublisher(series) else if (
                row.publisher == null && row.series?.publisher == null && seriesId != null
            ) {
                val resolved = parents.getOrPut(seriesId) {
                    (seriesDetail(seriesId, universe) as? ApiResult.Success)?.value
                }
                if (resolved == null) row else row.withPublisher(resolved)
            } else row
            enriched.takeIf { it.belongsTo(universe) }
        }
        return ApiResult.Success(result.value.copy(results = issues))
    }

    private suspend fun <T> search(
        selection: ComicProvider?, pinned: ComicProvider?, fetch: suspend (ComicProvider, ComicDataProvider) -> ApiResult<T>
    ): CatalogSearchResult<T> {
        val explicit = pinned ?: selection
        if (explicit != null) return CatalogSearchResult(explicit, fetch(explicit, providers.getValue(explicit)))
        val settings = preferences.value
        val order = if (settings.fallback) settings.order else settings.order.take(1)
        return searchInOrder(order, ::available) { type -> fetch(type, providers.getValue(type)) }
            ?: CatalogSearchResult(null, strings().providerFailure(ProviderError.MISSING_CREDENTIALS))
    }

    suspend fun seriesDetail(key: Int, universe: Universe): ApiResult<CatalogSeries> {
        val result = route(key) { type, api, id -> call(type, metronSeries, key.toString()) { api.seriesDetail(id) } }
        return if (result is ApiResult.Success && publisherUniverse(result.value.publisher?.name) != universe)
            strings().providerFailure(ProviderError.NOT_FOUND) else result
    }

    suspend fun issues(key: Int, page: Int, universe: Universe): ApiResult<Page<CatalogIssue>> {
        val parent = seriesDetail(key, universe)
        if (parent is ApiResult.Failure) return parent
        val result = route(key) { type, api, id -> call(type, metronIssues, "$key/$page") { api.issues(id, page) } }
        return scopeIssues(result, universe, (parent as ApiResult.Success).value)
    }

    suspend fun issue(key: Int, universe: Universe): ApiResult<CatalogIssue> {
        val result = route(key) { type, api, id -> call(type, metronIssue, key.toString()) { api.issue(id) } }
        if (result is ApiResult.Failure) return result
        val matches = scopeIssues(ApiResult.Success(Page(results = listOf((result as ApiResult.Success).value))), universe)
        return (matches as? ApiResult.Success)?.value?.results?.firstOrNull()?.let { ApiResult.Success(it) }
            ?: strings().providerFailure(ProviderError.NOT_FOUND)
    }

    private fun CatalogIssue.withPublisher(parent: CatalogSeries) = copy(
        series = series?.copy(publisher = series.publisher ?: parent.publisher)
    )

    private suspend fun <T> route(key: Int, fetch: suspend (ComicProvider, ComicDataProvider, Int) -> ApiResult<T>): ApiResult<T> {
        val type = ComicProvider.fromKey(key) ?: return strings().providerFailure(ProviderError.NOT_FOUND)
        return fetch(type, providers.getValue(type), type.externalId(key))
    }

    private suspend fun <T> call(provider: ComicProvider, cache: CatalogCache<T>, key: String, fetch: suspend () -> ApiResult<T>): ApiResult<T> {
        val metron = provider == ComicProvider.METRON
        val now = System.currentTimeMillis()
        val revision = cache.revision()
        if (metron) {
            cache.get(key, now)?.let { return ApiResult.Success(it.second) }
            metronBackoff.value?.takeIf { (it.retryAt ?: 0) > now }?.let { return it }
        }
        val response = fetch()
        if (!metron || cache.revision() == revision) record(provider, response)
        if (metron && cache.revision() == revision) {
            when (response) {
                is ApiResult.Success -> {
                    cache.put(revision, key, response.value, now)
                    metronFailures.value = 0
                    metronBackoff.value = null
                }
                is ApiResult.Failure -> if (response.retryLater) {
                    metronFailures.update { (it + 1).coerceAtMost(6) }
                    val wait = if (response.reason == ProviderError.RATE_LIMIT) 60_000 else (1000L shl metronFailures.value)
                    metronBackoff.value = response.copy(retryAt = response.retryAt ?: now + wait)
                }
            }
        }
        return response
    }
}

private class CatalogCache<T> {
    private var revision = 0
    private val entries = LinkedHashMap<String, Pair<Long, T>>(32, 0.75f, true)

    @Synchronized fun revision() = revision
    @Synchronized fun get(key: String, now: Long) = entries[key]?.takeIf { it.first > now }
    @Synchronized fun put(revision: Int, key: String, value: T, now: Long) {
        if (this.revision != revision) return
        entries[key] = (now + 300_000) to value
        if (entries.size > 48) entries.remove(entries.keys.first())
    }
    @Synchronized fun clear() { revision++; entries.clear() }
}
