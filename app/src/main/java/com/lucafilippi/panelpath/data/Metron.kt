package com.lucafilippi.panelpath.data

import android.content.res.Resources
import com.google.gson.annotations.SerializedName
import com.lucafilippi.panelpath.BuildConfig
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

internal data class MetronSeries(
    val id: Int,
    @SerializedName(value = "series", alternate = ["name"]) val series: String?,
    @SerializedName("year_began") val yearBegan: Int?,
    val publisher: CatalogPublisher?,
    @SerializedName("issue_count") val issueCount: Int?,
    val desc: String?, val volume: Int?,
    @SerializedName("gcd_id") val gcdId: Int?,
    @SerializedName("cv_id") val comicVineId: Int?
) {
    fun catalog() = CatalogSeries(id, series, yearBegan, publisher, issueCount, desc, volume,
        links = CatalogLinks(id, gcdId.positiveId(), comicVineId.positiveId()))
}

internal data class MetronIssue(
    val id: Int, val series: CatalogIssueSeries?, val number: String?,
    @SerializedName(value = "issue", alternate = ["title"]) val issue: String?,
    val image: String?, @SerializedName("cover_date") val coverDate: String?,
    val desc: String?, val publisher: CatalogPublisher?,
    @SerializedName("gcd_id") val gcdId: Int?,
    @SerializedName("cv_id") val comicVineId: Int?,
    val credits: List<com.google.gson.JsonObject>? = null
) {
    fun catalog() = CatalogIssue(id, series, number, issue, image, coverDate, desc, publisher,
        CatalogLinks(id, gcdId.positiveId(), comicVineId.positiveId()), credits = credits.orEmpty().creatorCredits())
}

private interface MetronApi {
    @GET("publisher/") suspend fun publishers(@Query("name") name: String? = "Marvel", @Query("gcd_id") gcdId: Int? = null): Page<CatalogPublisher>
    @GET("series/") suspend fun series(@Query("q") query: String, @Query("publisher_name") publisher: String? = "Marvel", @Query("page") page: Int = 1, @Query("publisher_id") publisherId: Int? = null): Page<MetronSeries>
    @GET("series/{id}/") suspend fun seriesDetail(@Path("id") id: Int): MetronSeries
    @GET("series/{id}/issue_list/") suspend fun issues(@Path("id") seriesId: Int, @Query("page") page: Int = 1): Page<MetronIssue>
    @GET("issue/") suspend fun searchIssues(
        @Query("series_name") query: String,
        @Query("publisher_name") publisher: String? = "Marvel",
        @Query("page") page: Int = 1,
        @Query("publisher_id") publisherId: Int? = null,
        @Query("number") number: String? = null
    ): Page<MetronIssue>
    @GET("issue/{id}/") suspend fun issue(@Path("id") id: Int): MetronIssue
}

internal class MetronRepository(
    private val storedLogin: () -> ProviderLogin?,
    private val legacyToken: () -> String?,
    private val hasCredentials: () -> Boolean,
    private val strings: () -> Resources,
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
) : ComicDataProvider {
    override val type = ComicProvider.METRON
    override val capabilities = ProviderCapabilities(anonymousAccess = false)
    override fun configured() = hasCredentials()

    private fun api(authorization: () -> String?) = Retrofit.Builder()
        .baseUrl("https://metron.cloud/api/")
        .client(client.newBuilder().apply { interceptors().add(0, Interceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder().header("User-Agent", "PanelPath/${BuildConfig.VERSION_NAME}")
                .header("Accept", "application/json")
            if (request.url.isHttps && request.url.host == "metron.cloud") {
                authorization()?.let { builder.header("Authorization", it) }
            }
            chain.proceed(builder.build())
        }) }.build())
        .addConverterFactory(GsonConverterFactory.create()).build().create(MetronApi::class.java)

    private fun credentials(login: ProviderLogin) = Credentials.basic(login.username, login.password, Charsets.UTF_8)
    private val api = api { storedLogin()?.let(::credentials) ?: legacyToken()?.let { "Bearer $it" } }

    private suspend fun <T> call(candidate: ProviderLogin? = null, block: suspend MetronApi.() -> T): ApiResult<T> {
        if (candidate == null && !configured()) return strings().providerFailure(ProviderError.MISSING_CREDENTIALS)
        return try {
            ApiResult.Success((if (candidate == null) api else api { credentials(candidate) }).block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: HttpException) {
            strings().providerHttpFailure(error.code(), error.response()?.headers()?.get("Retry-After"))
        } catch (_: IOException) {
            strings().providerFailure(ProviderError.UNAVAILABLE)
        } catch (_: RuntimeException) {
            strings().providerFailure(ProviderError.UNAVAILABLE)
        }
    }

    override suspend fun series(q: String, page: Int) = call { series(q, page = page).map(MetronSeries::catalog) }
    override suspend fun searchIssues(q: String, page: Int) = call { searchIssues(q, page = page).map(MetronIssue::catalog) }
    suspend fun series(q: String, page: Int, universe: Universe, publisherId: Int?) = call {
        series(q, universe.publisherQuery.takeIf { publisherId == null }, page, publisherId).map(MetronSeries::catalog)
    }

    suspend fun searchIssues(q: String, page: Int, universe: Universe, publisherId: Int?) = call {
        val (series, number) = splitIssueQuery(q)
        searchIssues(series, universe.publisherQuery.takeIf { publisherId == null }, page, publisherId, number)
            .map(MetronIssue::catalog)
    }

    suspend fun publisherId(universe: Universe) = call {
        publishers(name = null, gcdId = universe.gcdPublisherId).results
            .singleOrNull { publisherUniverse(it.name) == universe }?.id?.positiveId()
    }

    override suspend fun seriesDetail(id: Int) = call { seriesDetail(id).catalog() }
    override suspend fun issues(seriesId: Int, page: Int) = call { issues(seriesId, page).map(MetronIssue::catalog) }
    override suspend fun issue(id: Int) = call { issue(id).catalog() }
    override suspend fun test(login: ProviderLogin?) = call(login) { publishers(); Unit }
}

private fun <A, B> Page<A>.map(transform: (A) -> B) = Page(count, next, results.map(transform))
internal fun Int?.positiveId() = this?.takeIf { it > 0 }
