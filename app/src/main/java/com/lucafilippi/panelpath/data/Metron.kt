package com.lucafilippi.panelpath.data

import android.content.res.Resources
import com.lucafilippi.panelpath.R

import com.google.gson.annotations.SerializedName
import com.lucafilippi.panelpath.security.TokenStore
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import kotlinx.coroutines.CancellationException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

data class Page<T>(val count: Int = 0, val next: String? = null, val results: List<T> = emptyList())
data class PublisherDto(val id: Int = 0, val name: String = "")
data class SeriesDto(val id: Int, @SerializedName(value = "series", alternate = ["name"]) val series: String? = null, @SerializedName("year_began") val yearBegan: Int? = null, val publisher: PublisherDto? = null, @SerializedName("issue_count") val issueCount: Int? = null, val desc: String? = null, val volume: Int? = null)
data class IssueSeriesDto(val id: Int = 0, val name: String? = null, val publisher: PublisherDto? = null, val volume: Int? = null)
data class IssueDto(val id: Int, val series: IssueSeriesDto? = null, val number: String? = null, @SerializedName(value = "issue", alternate = ["title"]) val issue: String? = null, val image: String? = null, @SerializedName("cover_date") val coverDate: String? = null, val desc: String? = null, val publisher: PublisherDto? = null)

interface MetronApi {
    @GET("publisher/") suspend fun publishers(@Query("name") name: String = "Marvel", @Query("page") page: Int = 1): Page<PublisherDto>
    @GET("series/") suspend fun series(@Query("q") query: String, @Query("publisher_name") publisher: String = "Marvel", @Query("page") page: Int = 1): Page<SeriesDto>
    @GET("series/{id}/") suspend fun seriesDetail(@Path("id") id: Int): SeriesDto
    @GET("series/{id}/issue_list/") suspend fun issues(@Path("id") seriesId: Int, @Query("page") page: Int = 1): Page<IssueDto>
    @GET("issue/") suspend fun searchIssues(@Query("series_name") query: String, @Query("publisher_name") publisher: String = "Marvel", @Query("page") page: Int = 1): Page<IssueDto>
    @GET("issue/{id}/") suspend fun issue(@Path("id") id: Int): IssueDto
}

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val message: String, val retryLater: Boolean = false) : ApiResult<Nothing>
}

class MetronRepository(private val tokenStore: TokenStore, private val strings: () -> Resources) {
    private val client = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).followRedirects(false)
        .addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val token = tokenStore.read()
            val builder = request.newBuilder().header("User-Agent", "PanelPath/${com.lucafilippi.panelpath.BuildConfig.VERSION_NAME}")
            if (request.url.isHttps && request.url.host == "metron.cloud" && !token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
            chain.proceed(builder.build())
        }).build()
    private val api = Retrofit.Builder().baseUrl("https://metron.cloud/api/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(MetronApi::class.java)

    private suspend fun <T> call(block: suspend () -> T): ApiResult<T> = try {
        if (tokenStore.read().isNullOrBlank()) ApiResult.Failure(strings().getString(R.string.ui_add_your_metron_token_in_settings_to_search_online), true)
        else ApiResult.Success(block())
    } catch (e: HttpException) {
        ApiResult.Failure(when (e.code()) { 401, 403 -> strings().getString(R.string.ui_token_rejected_by_metron_check_or_replace_it_in_settings); 429 -> strings().getString(R.string.ui_metron_rate_limit_reached_try_again_later); in 500..599 -> strings().getString(R.string.ui_metron_is_temporarily_unavailable); else -> strings().getString(R.string.ui_metron_request_failed_http, e.code()) }, e.code() in listOf(401, 403, 429) || e.code() >= 500)
    } catch (_: SocketTimeoutException) { ApiResult.Failure(strings().getString(R.string.ui_connection_timed_out_try_again), true) }
      catch (_: IOException) { ApiResult.Failure(strings().getString(R.string.ui_no_connection_to_metron_check_your_internet_access), true) }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { ApiResult.Failure(strings().getString(R.string.ui_could_not_read_the_metron_response)) }

    suspend fun validate(candidate: String): ApiResult<Unit> {
        val safeClient = client.newBuilder().addInterceptor(Interceptor { chain ->
            val original = chain.request()
            chain.proceed(if (original.url.isHttps && original.url.host == "metron.cloud") original.newBuilder().header("Authorization", "Bearer $candidate").build() else original)
        }).build()
        val validationApi = Retrofit.Builder().baseUrl("https://metron.cloud/api/").client(safeClient)
            .addConverterFactory(GsonConverterFactory.create()).build().create(MetronApi::class.java)
        return try { validationApi.publishers(); ApiResult.Success(Unit) }
        catch (e: HttpException) { ApiResult.Failure(if (e.code() == 401 || e.code() == 403) strings().getString(R.string.ui_metron_rejected_this_token) else if (e.code() == 429) strings().getString(R.string.ui_metron_rate_limit_reached_try_again_later) else strings().getString(R.string.ui_metron_returned_http, e.code())) }
        catch (e: CancellationException) { throw e }
        catch (_: IOException) { ApiResult.Failure(strings().getString(R.string.ui_could_not_connect_to_metron_check_your_connection)) }
        catch (_: Exception) { ApiResult.Failure(strings().getString(R.string.ui_could_not_validate_this_token)) }
    }
    suspend fun series(q: String, page: Int) = call { api.series(q, page = page) }
    suspend fun searchIssues(q: String, page: Int) = call { api.searchIssues(q, page = page) }
    suspend fun seriesDetail(id: Int) = call { api.seriesDetail(id) }
    suspend fun issues(seriesId: Int, page: Int) = call { api.issues(seriesId, page) }
    suspend fun issue(id: Int) = call { api.issue(id) }
}
