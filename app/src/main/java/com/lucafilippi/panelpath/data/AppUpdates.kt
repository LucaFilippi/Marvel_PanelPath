package com.lucafilippi.panelpath.data

import com.google.gson.JsonParser
import java.io.IOException
import java.math.BigInteger
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** SemVer 2.0 precedence. Build metadata never affects precedence. */
internal data class SemanticVersion(
    val major: BigInteger, val minor: BigInteger, val patch: BigInteger,
    val prerelease: List<String>
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }).let { if (it != 0) return it }
        if (prerelease.isEmpty() || other.prerelease.isEmpty())
            return when { prerelease == other.prerelease -> 0; prerelease.isEmpty() -> 1; else -> -1 }
        prerelease.zip(other.prerelease).forEach { (left, right) ->
            val a = left.toBigIntegerOrNull()
            val b = right.toBigIntegerOrNull()
            val result = when {
                a != null && b != null -> a.compareTo(b)
                a != null -> -1
                b != null -> 1
                else -> left.compareTo(right)
            }
            if (result != 0) return result
        }
        return prerelease.size.compareTo(other.prerelease.size)
    }

    val betaCompatible: Boolean get() = prerelease.isEmpty() || prerelease.first() == "beta"

    companion object {
        private val pattern = Regex("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?$")
        fun parse(tag: String): SemanticVersion? {
            val match = pattern.matchEntire(tag.removePrefix("v")) ?: return null
            val pre = match.groupValues[4].takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
            if (pre.any { it.all(Char::isDigit) && it.length > 1 && it.startsWith('0') }) return null
            return SemanticVersion(match.groupValues[1].toBigInteger(), match.groupValues[2].toBigInteger(),
                match.groupValues[3].toBigInteger(), pre)
        }
    }
}

internal data class AppRelease(
    val tag: String, val version: SemanticVersion, val title: String, val changelog: String,
    val apkUrl: String?
)

internal enum class UpdateStatus { WAITING, CHECKING, CURRENT, AVAILABLE, NO_APK, CONNECTION_ERROR, GITHUB_ERROR, RATE_LIMIT }
internal data class UpdateState(
    val status: UpdateStatus = UpdateStatus.WAITING,
    val release: AppRelease? = null,
    val lastChecked: Long? = null,
    val retryAt: Long = 0
)

internal fun updateStatus(installed: String, release: AppRelease): UpdateStatus {
    val current = requireNotNull(SemanticVersion.parse(installed))
    return when {
        release.version <= current -> UpdateStatus.CURRENT
        release.apkUrl == null -> UpdateStatus.NO_APK
        else -> UpdateStatus.AVAILABLE
    }
}

internal class UpdateFailure(val status: UpdateStatus, val retryAt: Long = 0) : IOException()

/** Public releases only; deliberately independent of catalog credentials and databases. */
internal class GitHubUpdateRepository(
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).followRedirects(false).build(),
    private val now: () -> Long = System::currentTimeMillis
) {
    private var cached: AppRelease? = null
    private var nextCheck = 0L
    var lastSuccessfulCheck: Long? = null
        private set

    suspend fun latest(): AppRelease = withContext(Dispatchers.IO) {
        if (now() < nextCheck) cached?.let { return@withContext it }
        var latest: AppRelease? = null
        try {
            // Follow all pages: publication order need not match semantic precedence.
            var page = 1
            do {
                ensureActive()
                val request = Request.Builder().url("$API?per_page=100&page=$page")
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "PanelPath-Updates").build()
                val hasNext = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (response.code == 429 || (response.code == 403 &&
                                (response.header("X-RateLimit-Remaining") == "0" || response.header("Retry-After") != null))) {
                            val retry = retryTime(response.header("Retry-After"), now())
                                ?: response.header("X-RateLimit-Reset")?.toLongOrNull()?.times(1000)
                                ?: (now() + 60_000)
                            throw UpdateFailure(UpdateStatus.RATE_LIMIT, retry.coerceAtLeast(now() + 60_000))
                        }
                        throw UpdateFailure(UpdateStatus.GITHUB_ERROR)
                    }
                    val source = response.body?.source() ?: throw UpdateFailure(UpdateStatus.GITHUB_ERROR)
                    if (source.request(8_388_609)) throw UpdateFailure(UpdateStatus.GITHUB_ERROR)
                    parseReleases(source.readUtf8()).forEach { candidate ->
                        if (latest == null || candidate.version > latest!!.version) latest = candidate
                    }
                    response.headers.values("Link").any { it.contains("rel=\"next\"") }
                }
                page++
            } while (hasNext)
            ensureActive()
            (latest ?: throw UpdateFailure(UpdateStatus.GITHUB_ERROR)).also {
                cached = it
                lastSuccessfulCheck = now()
                nextCheck = lastSuccessfulCheck!! + 60_000
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: UpdateFailure) {
            throw failure
        } catch (_: IOException) {
            ensureActive()
            throw UpdateFailure(UpdateStatus.CONNECTION_ERROR)
        } catch (_: RuntimeException) {
            throw UpdateFailure(UpdateStatus.GITHUB_ERROR)
        }
    }

    companion object {
        const val API = "https://api.github.com/repos/LucaFilippi/Marvel_PanelPath/releases"
        private const val DOWNLOAD_PATH = "/LucaFilippi/Marvel_PanelPath/releases/download/"

        fun parseReleases(json: String): List<AppRelease> = JsonParser.parseString(json).asJsonArray.mapNotNull { item ->
            val release = item.asJsonObject
            if (release.field("draft")?.asBoolean != false) return@mapNotNull null
            val tag = release.text("tag_name") ?: return@mapNotNull null
            val version = SemanticVersion.parse(tag)?.takeIf { it.betaCompatible } ?: return@mapNotNull null
            val apk = release.objects("assets").asSequence()
                .filter { it.text("name")?.endsWith(".apk", ignoreCase = true) == true &&
                    it.text("state") == "uploaded" && (it.field("size")?.asLong ?: 0) > 0 }
                .mapNotNull { it.text("browser_download_url")?.toHttpUrlOrNull() }
                .filter { it.isHttps && it.host == "github.com" && it.port == 443 &&
                    it.username.isEmpty() && it.password.isEmpty() && it.pathSegments.size == 6 &&
                    it.pathSegments.take(5) == listOf("LucaFilippi", "Marvel_PanelPath", "releases", "download", tag) &&
                    it.encodedPath.startsWith(DOWNLOAD_PATH) && it.pathSegments.last().endsWith(".apk", true) }
                .sortedBy { it.toString() }.firstOrNull()?.toString()
            AppRelease(tag, version, release.text("name") ?: tag, release.text("body").orEmpty(), apk)
        }
    }
}
