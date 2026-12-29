package com.example.player

import com.example.remote.EclipseRemoteManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class SponsorSegment(
    val uuid: String,
    val startMs: Long,
    val endMs: Long,
    val category: String,
)

class SponsorBlockClient(
    private val httpClient: OkHttpClient? = null,
) {
    private val segmentCache = ConcurrentHashMap<String, List<SponsorSegment>>()

    fun isFeatureEnabled(): Boolean =
        EclipseRemoteManager.isFeatureEnabled("sponsorblock_enabled", true)

    suspend fun fetchSkipSegments(videoId: String): List<SponsorSegment> {
        if (!isFeatureEnabled()) return emptyList()
        val cleanId = videoId.trim()
        if (!YT_VIDEO_ID_REGEX.matches(cleanId)) return emptyList()
        segmentCache[cleanId]?.let { return it }

        val fetchResult: Pair<Boolean, List<SponsorSegment>> = withContext(Dispatchers.IO) {
            val encodedId = URLEncoder.encode(cleanId, "UTF-8")
            val encodedCategories = URLEncoder.encode(CATEGORIES_JSON, "UTF-8")
            val endpoint = "https://sponsor.ajay.app/api/skipSegments?videoID=$encodedId&categories=$encodedCategories"

            val client = httpClient
            if (client != null) {
                try {
                    val req = Request.Builder()
                        .url(endpoint)
                        .header("Accept", "application/json")
                        .header("User-Agent", USER_AGENT)
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.code == HttpURLConnection.HTTP_NOT_FOUND) {
                            return@withContext true to emptyList()
                        }
                        if (!resp.isSuccessful) {
                            return@withContext false to emptyList()
                        }
                        val body = resp.body?.string().orEmpty()
                        return@withContext true to parseSegments(cleanId, body)
                    }
                } catch (_: Exception) {
                    return@withContext false to emptyList()
                }
            }

            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                val status = conn.responseCode
                if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext true to emptyList()
                }
                if (status !in 200..299) {
                    return@withContext false to emptyList()
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                true to parseSegments(cleanId, body)
            } catch (_: Exception) {
                false to emptyList()
            } finally {
                conn?.disconnect()
            }
        }

        // Only cache definitive responses (HTTP 200 / 404); transient errors will retry next play.
        if (fetchResult.first) {
            segmentCache[cleanId] = fetchResult.second
        }
        return fetchResult.second
    }

    private fun parseSegments(cleanId: String, body: String): List<SponsorSegment> {
        val arr = JSONArray(body)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val pair = obj.optJSONArray("segment") ?: continue
                if (pair.length() < 2) continue
                val startSec = pair.optDouble(0, -1.0)
                val endSec = pair.optDouble(1, -1.0)
                if (startSec < 0.0 || endSec <= startSec) continue
                val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                val endMs = (endSec * 1000.0).toLong().coerceAtLeast(0L)
                if (endMs - startMs < 400L) continue
                val category = obj.optString("category").ifBlank { "music_offtopic" }
                val uuid = obj.optString("UUID").ifBlank { "${cleanId}_${i}_${startMs}" }
                add(
                    SponsorSegment(
                        uuid = uuid,
                        startMs = startMs,
                        endMs = endMs,
                        category = category,
                    ),
                )
            }
        }.sortedBy { it.startMs }
    }

    private companion object {
        const val TIMEOUT_MS = 3_000
        const val USER_AGENT = "AlyaBeat/4.2.8 (Android)"
        const val CATEGORIES_JSON = """["music_offtopic","intro","outro","sponsor"]"""
        val YT_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    }
}
