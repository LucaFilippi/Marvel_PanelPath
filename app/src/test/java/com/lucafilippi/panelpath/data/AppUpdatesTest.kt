package com.lucafilippi.panelpath.data

import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class AppUpdatesTest {
    private fun version(value: String) = requireNotNull(SemanticVersion.parse(value))
    private fun release(tag: String, apk: String? = "https://github.com/a.apk") = AppRelease(tag, version(tag), tag, "Notes", apk)
    private fun json(tag: String, draft: Boolean = false, apk: Boolean = true, url: String? = null): String {
        val download = url ?: "https://github.com/LucaFilippi/Marvel_PanelPath/releases/download/$tag/PanelPath-$tag.apk"
        return """{"tag_name":"$tag","draft":$draft,"prerelease":true,"name":"Title","body":"Changes", "assets":${if (apk) """[{"name":"PanelPath.apk","state":"uploaded","size":123,"browser_download_url":"$download"}]""" else "[]"}}"""
    }

    @Test fun installedEqualOlderAndNewer() {
        assertEquals(UpdateStatus.CURRENT, updateStatus("2.2.0-beta", release("2.2.0-beta")))
        assertEquals(UpdateStatus.AVAILABLE, updateStatus("2.1.0-beta", release("2.2.0-beta")))
        assertEquals(UpdateStatus.CURRENT, updateStatus("2.3.0-beta", release("2.2.0-beta")))
    }

    @Test fun betaNumbersAndStablePrecedence() {
        assertTrue(version("2.2.0-beta.10") > version("2.2.0-beta.2"))
        assertTrue(version("2.2.0-beta.1") > version("2.2.0-beta"))
        assertTrue(version("2.2.0") > version("2.2.0-beta.99"))
        assertTrue(version("2.3.0-beta") > version("2.2.0"))
        assertTrue(version("2.10.0") > version("2.9.0"))
        assertEquals(0, version("v2.2.0-beta+123").compareTo(version("2.2.0-beta+456")))
        assertEquals(UpdateStatus.AVAILABLE, updateStatus("2.2.0-beta", release("2.2.0")))
        assertEquals(UpdateStatus.CURRENT, updateStatus("2.2.0", release("2.2.0-beta")))
    }

    @Test fun semverSpecificationOrderingAndInvalidVersions() {
        val sequence = listOf("1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta", "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0")
        sequence.zipWithNext().forEach { (a,b) -> assertTrue(version(a) < version(b)) }
        listOf("2.2", "02.2.0", "2.2.0-beta.01", "2.2.0-", "2.2.0+", "latest", "2.2.0.1").forEach {
            assertNull(it, SemanticVersion.parse(it))
        }
        assertTrue(version("999999999999999999999.0.0") > version("2.0.0"))
    }

    @Test fun filtersDraftsAndOtherChannelsAndPreservesNotes() {
        val releases = GitHubUpdateRepository.parseReleases("[${json("v2.2.0-beta")},${json("v9.0.0", draft = true)},${json("3.0.0-alpha")},${json("3.0.0-rc.1")},${json("2.2.0")}]")
        assertEquals(listOf("v2.2.0-beta", "2.2.0"), releases.map { it.tag })
        assertEquals("Changes", releases.first().changelog)
        assertEquals("Title", releases.first().title)
        assertNotNull(releases.first().apkUrl)
    }

    @Test fun releaseWithoutApkAndUnsafeDownloads() {
        val noApk = GitHubUpdateRepository.parseReleases("[${json("2.3.0-beta", apk = false)}]").single()
        assertEquals(UpdateStatus.NO_APK, updateStatus("2.2.0-beta", noApk))
        listOf("https://evil.example/a.apk", "http://github.com/LucaFilippi/Marvel_PanelPath/releases/download/2.3.0-beta/a.apk",
            "https://github.com/other/repo/releases/download/2.3.0-beta/a.apk",
            "https://github.com/LucaFilippi/Marvel_PanelPath/releases/download/old/a.apk").forEach { url ->
            assertNull(GitHubUpdateRepository.parseReleases("[${json("2.3.0-beta", url = url)}]").single().apkUrl)
        }
    }

    @Test fun paginationSemanticSelectionAndShortCache() = runBlocking {
        var calls = 0
        var time = 100_000L
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            assertNull(chain.request().header("Authorization"))
            val first = chain.request().url.queryParameter("page") == "1"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .apply { if (first) header("Link", "<https://api.github.com/?page=2>; rel=\"next\"") }
                .body("[${json(if (first) "2.2.0-beta" else "2.10.0-beta")} ]".toResponseBody()).build()
        }.build()
        val repository = GitHubUpdateRepository(client) { time }
        assertEquals("2.10.0-beta", repository.latest().tag)
        assertEquals("2.10.0-beta", repository.latest().tag)
        assertEquals(2, calls)
        assertEquals(100_000L, repository.lastSuccessfulCheck)
        time += 60_001
        repository.latest()
        assertEquals(4, calls)
        assertEquals(160_001L, repository.lastSuccessfulCheck)
    }

    @Test fun offlineIsDifferentFromGithubFailure() = runBlocking {
        val offline = OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build()
        assertFailure(UpdateStatus.CONNECTION_ERROR, GitHubUpdateRepository(offline))
        listOf(403, 404, 500, 503).forEach { code ->
            assertFailure(UpdateStatus.GITHUB_ERROR, GitHubUpdateRepository(client(code, "{}")))
        }
        assertFailure(UpdateStatus.GITHUB_ERROR, GitHubUpdateRepository(client(200, "not json")))
        assertFailure(UpdateStatus.GITHUB_ERROR, GitHubUpdateRepository(client(200, "[]")))
    }

    @Test fun primaryAndSecondaryRateLimitsRespectRetryHeaders() = runBlocking {
        listOf(403, 429).forEach { code ->
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Limited")
                    .header("Retry-After", "120").body("{}".toResponseBody()).build()
            }.build()
            try { GitHubUpdateRepository(client) { 100_000L }.latest(); fail("Expected rate limit") }
            catch (failure: UpdateFailure) {
                assertEquals(UpdateStatus.RATE_LIMIT, failure.status)
                assertEquals(220_000L, failure.retryAt)
            }
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(403).message("Limited")
                .header("X-RateLimit-Remaining", "0").header("X-RateLimit-Reset", "300").body("{}".toResponseBody()).build()
        }.build()
        try { GitHubUpdateRepository(client) { 100_000L }.latest(); fail("Expected rate limit") }
        catch (failure: UpdateFailure) { assertEquals(300_000L, failure.retryAt) }
    }

    private fun client(code: Int, body: String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Test")
            .body(body.toResponseBody()).build()
    }.build()

    private suspend fun assertFailure(status: UpdateStatus, repository: GitHubUpdateRepository) {
        try { repository.latest(); fail("Expected $status") }
        catch (failure: UpdateFailure) { assertEquals(status, failure.status) }
    }
}
