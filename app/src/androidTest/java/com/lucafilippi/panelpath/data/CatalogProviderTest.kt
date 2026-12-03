package com.lucafilippi.panelpath.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogProviderTest {
    private val resources get() = InstrumentationRegistry.getInstrumentation().targetContext.resources

    @Test fun gcdGuestBasicAuthenticationAndIssueDetailsFollowThePublishedContract() = runBlocking {
        val sent = mutableListOf<Request>()
        val client = client { request ->
            sent.add(request)
            assertEquals("www.comics.org", request.url.host)
            assertEquals("application/json", request.header("Accept"))
            assertNull(request.url.queryParameter("api_key"))
            val body = when (request.url.encodedPath) {
                "/api/series/name/Amazing%20Spider-Man/" -> """{"count":1,"results":[$gcdSeries]}"""
                "/api/series/1570/" -> gcdSeries
                "/api/issue/17568/" -> """{"api_url":"https://www.comics.org/api/issue/17568/",
                    "series":"https://www.comics.org/api/series/1570/","number":"1","key_date":"1963-03-00",
                    "cover":"https://files1.comics.org/example.jpg","story_set":[{"synopsis":"The story"}]}"""
                else -> error("Unexpected public GCD path")
            }
            reply(request, body)
        }
        val transport = CatalogHttp("https://www.comics.org/api/".toHttpUrl(),
            listOf(Quota(25, 60_000)), listOf(Quota(30, 3_600_000)), client = client)
        var account: ProviderLogin? = null
        val gcd = GcdProvider({ account }, { account != null }, { resources }, transport)
        val series = (gcd.series("Amazing Spider-Man", 1) as ApiResult.Success).value.results.single()
        val preview = (gcd.searchIssues("Amazing Spider-Man #1", 1) as ApiResult.Success).value.results.single()
        assertEquals(1, sent.size)
        assertNull(sent.first().header("Authorization"))
        assertEquals("1", preview.number)
        assertEquals(preview.id, (gcd.issues(1570, 1) as ApiResult.Success).value.results.single().id)
        val detail = (gcd.issue(17568) as ApiResult.Success).value
        assertEquals("The story", detail.desc)
        assertEquals("1963-03", detail.coverDate)
        assertEquals(series.id, detail.series?.id)
        account = ProviderLogin("fixture@example.invalid", "fixture-password")
        assertTrue(gcd.test() is ApiResult.Success)
        assertEquals(Credentials.basic(account!!.username, account!!.password, Charsets.UTF_8), sent.last().header("Authorization"))
    }

    @Test fun metronCanUseExistingBearerOrNewBasicCredentials() = runBlocking {
        val sent = mutableListOf<Request>()
        val api = MetronRepository({ null }, { "legacy-fixture" }, { true }, { resources }, client { request ->
            sent.add(request)
            assertEquals("metron.cloud", request.url.host)
            if (request.url.encodedPath == "/api/series/") reply(request, """{"count":1,"results":[
                {"id":89,"series":"Amazing Spider-Man","year_began":1963,"gcd_id":1570,"cv_id":2127}]}""")
            else reply(request, """{"count":1,"results":[{"id":1,"name":"Marvel"}]}""")
        })
        val series = (api.series("Amazing", 1) as ApiResult.Success).value.results.single()
        assertEquals(CatalogLinks(89, 1570, 2127), series.links)
        assertEquals("Bearer legacy-fixture", sent.single().header("Authorization"))
        val newLogin = ProviderLogin("reader", "fixture-password")
        assertTrue(api.test(newLogin) is ApiResult.Success)
        assertEquals(Credentials.basic(newLogin.username, newLogin.password, Charsets.UTF_8), sent.last().header("Authorization"))
    }

    @Test fun metronUsesTheVerifiedPublisherIdForBothCatalogueSearches() = runBlocking {
        val api = MetronRepository({ null }, { "legacy-fixture" }, { true }, { resources }, client { request ->
            when (request.url.encodedPath) {
                "/api/publisher/" -> {
                    assertEquals("54", request.url.queryParameter("gcd_id"))
                    reply(request, """{"count":1,"results":[{"id":7,"name":"DC Comics"}]}""")
                }
                "/api/series/", "/api/issue/" -> {
                    assertEquals("7", request.url.queryParameter("publisher_id"))
                    assertNull(request.url.queryParameter("publisher_name"))
                    if (request.url.encodedPath == "/api/issue/") {
                        assertEquals("Batman", request.url.queryParameter("series_name"))
                        assertEquals("1", request.url.queryParameter("number"))
                    }
                    reply(request, """{"count":0,"results":[]}""")
                }
                else -> error("Unexpected catalogue request")
            }
        })
        val publisher = (api.publisherId(Universe.DC) as ApiResult.Success).value
        assertEquals(7, publisher)
        assertTrue(api.series("Batman", 1, Universe.DC, publisher) is ApiResult.Success)
        assertTrue(api.searchIssues("Batman #1", 1, Universe.DC, publisher) is ApiResult.Success)
    }

    @Test fun comicVineUsesOnlyItsOwnApiKeyAndReadsMarvelVolumesAndDetails() = runBlocking {
        val volume = """{"id":2127,"name":"The Amazing Spider-Man","start_year":1963,
            "publisher":{"id":31,"name":"Marvel"},"count_of_issues":100}"""
        val issue = """{"id":1,"name":"Title","issue_number":"1","cover_date":"1963-03-01","volume":{"id":2127}}"""
        val paths = mutableListOf<String>()
        val client = client { request ->
            assertEquals("comicvine.gamespot.com", request.url.host)
            assertNull(request.header("Authorization"))
            assertEquals("fixture-key", request.url.queryParameter("api_key"))
            val path = request.url.encodedPath
            paths.add(path)
            when (path) {
                "/api/volumes/", "/api/search/" -> reply(request, """{"status_code":1,"number_of_total_results":1,"results":[$volume]}""")
                "/api/volume/4050-2127/" -> reply(request, """{"status_code":1,"results":$volume}""")
                "/api/issue/4000-1/" -> reply(request, """{"status_code":1,"results":$issue}""")
                "/api/issues/" -> reply(request, """{"status_code":1,"number_of_total_results":1,"results":[$issue]}""")
                else -> error("Unexpected public Comic Vine path")
            }
        }
        val api = ComicVineProvider({ ProviderLogin("", "fixture-key") }, { true }, { resources },
            CatalogHttp("https://comicvine.gamespot.com/api/".toHttpUrl(), emptyList(), client = client))
        assertTrue(api.test() is ApiResult.Success)
        assertEquals(1963, (api.series("Amazing", 1) as ApiResult.Success).value.results.single().yearBegan)
        assertEquals("Title", (api.issue(1) as ApiResult.Success).value.issue)
        assertEquals(1, (api.issues(2127, 1) as ApiResult.Success).value.results.size)
        assertTrue(paths.contains("/api/volume/4050-2127/"))
    }

    @Test fun authenticationAndRateLimitsAreNotReportedAsEmptyCatalogs() = runBlocking {
        var calls = 0
        val api = GcdProvider({ null }, { false }, { resources }, CatalogHttp(
            "https://www.comics.org/api/".toHttpUrl(), emptyList(), client = client { request ->
                calls++
                if (request.header("Authorization") == null) reply(request, "{}", 429, "20")
                else reply(request, "{}", 401)
            }
        ))
        assertEquals(ProviderError.AUTHENTICATION,
            (api.test(ProviderLogin("invalid@example.invalid", "synthetic")) as ApiResult.Failure).reason)
        val result = api.series("Amazing", 1) as ApiResult.Failure
        assertEquals(ProviderError.RATE_LIMIT, result.reason)
        assertNotNull(result.retryAt)
        assertEquals(ProviderError.RATE_LIMIT, (api.series("Avengers", 1) as ApiResult.Failure).reason)
        assertEquals(2, calls)
    }

    private fun client(handler: (Request) -> Response) = OkHttpClient.Builder()
        .addInterceptor { handler(it.request()) }.build()

    private fun reply(request: Request, json: String, code: Int = 200, retryAfter: String? = null) =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
            .apply { retryAfter?.let { header("Retry-After", it) } }
            .body(json.toResponseBody("application/json".toMediaType())).build()

    private val gcdSeries = """{"api_url":"https://www.comics.org/api/series/1570/",
        "name":"The Amazing Spider-Man","year_began":1963,"publisher":"https://www.comics.org/api/publisher/78/",
        "active_issues":["https://www.comics.org/api/issue/17568/"],"issue_descriptors":["1"]}"""
}
