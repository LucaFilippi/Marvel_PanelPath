package com.lucafilippi.panelpath.data

import android.content.res.Resources
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.lucafilippi.panelpath.BuildConfig
import com.lucafilippi.panelpath.R
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal fun Resources.providerFailure(reason: ProviderError, retryAt: Long? = null) = ApiResult.Failure(
    getString(when (reason) {
        ProviderError.MISSING_CREDENTIALS -> R.string.provider_not_configured
        ProviderError.AUTHENTICATION -> R.string.provider_invalid
        ProviderError.RATE_LIMIT -> R.string.provider_limited
        ProviderError.UNAVAILABLE -> R.string.provider_unavailable
        ProviderError.UNSUPPORTED -> R.string.provider_unsupported
        ProviderError.NOT_FOUND -> R.string.provider_record_missing
    }),
    retryLater = reason == ProviderError.UNAVAILABLE || reason == ProviderError.RATE_LIMIT,
    reason = reason,
    retryAt = retryAt
)

internal fun retryTime(value: String?, now: Long): Long? {
    value ?: return null
    value.trim().toLongOrNull()?.let { return now + it.coerceIn(0, 7 * 86400) * 1000 }
    return runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        .getOrNull()?.coerceAtLeast(now)
}

internal fun Resources.providerHttpFailure(code: Int, wait: String?) = providerFailure(
    when (code) {
        401, 403 -> ProviderError.AUTHENTICATION
        404 -> ProviderError.NOT_FOUND
        429 -> ProviderError.RATE_LIMIT
        else -> ProviderError.UNAVAILABLE
    },
    retryTime(wait, System.currentTimeMillis())
)

internal class CatalogRequestException(val reason: ProviderError, val retryAt: Long? = null) : IOException()

internal data class Quota(val count: Int, val windowMs: Long)
internal class RequestBudget(private val limits: List<Quota>) {
    private val calls = ArrayDeque<Long>()
    fun waitUntil(now: Long): Long? {
        val window = limits.maxOfOrNull { it.windowMs } ?: return null
        while (calls.firstOrNull()?.let { it <= now - window } == true) calls.removeFirst()
        return limits.mapNotNull { limit ->
            calls.filter { it > now - limit.windowMs }.let { active ->
                if (active.size >= limit.count) active[active.size - limit.count] + limit.windowMs else null
            }
        }.maxOrNull()
    }
    fun record(now: Long) { if (limits.isNotEmpty()) calls.addLast(now) }
}

internal class CatalogHttp(
    private val base: HttpUrl,
    private val authenticated: List<Quota>,
    private val guest: List<Quota> = emptyList(),
    private val intervalMs: Long = 0,
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
) {
    private data class CacheEntry(val expires: Long, val payload: CatalogPayload)
    private class Session(limits: List<Quota>) {
        val budget = RequestBudget(limits)
        var retries = 0
        var blocked: CatalogRequestException? = null
    }
    private val sessions = mapOf(true to Session(authenticated), false to Session(guest))
    private val keyRevision = AtomicInteger()
    private val lock = Mutex()
    private var lastRequest = 0L
    private var cachedBytes = 0L
    private val cache = LinkedHashMap<String, CacheEntry>(32, 0.75f, true)

    fun invalidate() { keyRevision.incrementAndGet() }

    suspend fun get(
        segments: List<String>,
        query: Map<String, String> = emptyMap(),
        authorization: String? = null,
        apiKey: String? = null,
        cacheMs: Long = 300_000,
        verify: (JsonObject) -> Unit = {}
    ): JsonObject = lock.withLock {
        val revision = keyRevision.get()
        val now = System.currentTimeMillis()
        val url = base.newBuilder().apply {
            segments.forEach { addPathSegment(it) }
            addPathSegment("")
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val verified = authorization != null || apiKey != null
        val cacheKey = "$revision/$verified/$url"
        if (cacheMs > 0) cache[cacheKey]?.takeIf { it.expires > now }?.let { return@withLock it.payload.json }
        val session = sessions.getValue(verified)
        session.blocked?.takeIf { (it.retryAt ?: 0) > now }?.let { throw it }
        val wait = (lastRequest + intervalMs - now).coerceAtLeast(0)
        if (wait > 0) delay(wait)
        val started = System.currentTimeMillis()
        session.budget.waitUntil(started)?.let { throw CatalogRequestException(ProviderError.RATE_LIMIT, it) }
        session.budget.record(started)
        lastRequest = started
        val request = Request.Builder()
            .url(if (apiKey == null) url else url.newBuilder().addQueryParameter("api_key", apiKey).build())
            .header("Accept", "application/json")
            .header("User-Agent", "PanelPath/${BuildConfig.VERSION_NAME}")
            .apply { authorization?.let { header("Authorization", it) } }.build()
        try {
            // Redirects are disabled. Credentials stay on this provider's fixed HTTPS host.
            val payload = client.newCall(request).json()
            verify(payload.json)
            session.retries = 0
            session.blocked = null
            if (cacheMs > 0 && payload.bytes <= CACHE_BYTES && keyRevision.get() == revision) {
                cachedBytes -= cache.put(cacheKey, CacheEntry(started + cacheMs, payload))?.payload?.bytes ?: 0
                cachedBytes += payload.bytes
                while (cachedBytes > CACHE_BYTES || cache.size > 64) {
                    cachedBytes -= cache.remove(cache.keys.first())?.payload?.bytes ?: 0
                }
            }
            payload.json
        } catch (failure: CatalogRequestException) {
            if (failure.reason != ProviderError.RATE_LIMIT && failure.reason != ProviderError.UNAVAILABLE) throw failure
            throw block(session, failure)
        } catch (_: IOException) {
            throw block(session, CatalogRequestException(ProviderError.UNAVAILABLE))
        }
    }

    private fun block(session: Session, failure: CatalogRequestException): CatalogRequestException {
        session.retries = (session.retries + 1).coerceAtMost(6)
        val delayMs = if (failure.reason == ProviderError.RATE_LIMIT) 60_000L else (1000L shl session.retries)
        return CatalogRequestException(failure.reason, failure.retryAt ?: System.currentTimeMillis() + delayMs)
            .also { session.blocked = it }
    }
}

private const val CACHE_BYTES = 4_194_304L
private data class CatalogPayload(val json: JsonObject, val bytes: Long)

private suspend fun Call.json() = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            response.use {
                if (!continuation.isActive) return
                try {
                    if (!it.isSuccessful) throw CatalogRequestException(
                        when (it.code) {
                            401, 403 -> ProviderError.AUTHENTICATION
                            404 -> ProviderError.NOT_FOUND
                            429 -> ProviderError.RATE_LIMIT
                            else -> ProviderError.UNAVAILABLE
                        }, retryTime(it.header("Retry-After"), System.currentTimeMillis())
                    )
                    val source = it.body?.source() ?: throw IOException()
                    if (source.request(8_388_609)) throw IOException()
                    val bytes = source.buffer.size
                    continuation.resume(CatalogPayload(JsonParser.parseString(source.readUtf8()).asJsonObject, bytes))
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        }
    })
}

internal suspend fun <T> Resources.catalogCall(block: suspend () -> T): ApiResult<T> = try {
    ApiResult.Success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: CatalogRequestException) {
    providerFailure(error.reason, error.retryAt)
} catch (_: IOException) {
    providerFailure(ProviderError.UNAVAILABLE)
} catch (_: RuntimeException) {
    providerFailure(ProviderError.UNAVAILABLE)
}

internal fun JsonObject.field(key: String) = get(key)?.takeUnless(JsonElement::isJsonNull)
internal fun JsonObject.text(key: String) = field(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf(String::isNotBlank)
internal fun JsonObject.int(key: String) = text(key)?.toIntOrNull()
internal fun JsonObject.obj(key: String) = field(key)?.takeIf { it.isJsonObject }?.asJsonObject
internal fun JsonObject.array(key: String) = field(key)?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()
internal fun JsonObject.objects(key: String) = array(key).mapNotNull { it.takeIf { it.isJsonObject }?.asJsonObject }
