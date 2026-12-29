package com.example.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * High-speed bounded HTTP Range DataSource for YouTube / googlevideo.com progressive audio streams.
 *
 * Why this makes playback dramatically faster and stutter-free (like Morphe / NewPipe):
 * - YouTube's CDN throttles unbounded full-file GET requests after the initial burst, causing
 *   mid-song pauses/buffering on mobile networks.
 * - Requesting bounded byte ranges (fast 256 KB first chunk for instant tap-to-sound, then 1 MB
 *   chunks) over a pooled keep-alive OkHttp connection downloads at full CDN speed with seamless
 *   recovery on dropped 5G/4G packets.
 * - Non-YouTube URLs pass straight through to [upstream] with zero extra overhead.
 */
@OptIn(UnstableApi::class)
class ChunkedRangeDataSource(
    private val upstream: DataSource,
) : DataSource {

    private var activeDataSpec: DataSpec? = null
    private var chunkingEnabled: Boolean = false
    private var currentPosition: Long = 0L
    private var totalRemaining: Long = C.LENGTH_UNSET.toLong()
    private var chunkRemaining: Long = 0L
    private var currentChunkIndex: Int = 0
    private var totalResourceLength: Long = C.LENGTH_UNSET.toLong()
    private var upstreamOpened: Boolean = false
    private var currentUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        activeDataSpec = dataSpec
        currentUri = dataSpec.uri
        currentPosition = dataSpec.position
        totalRemaining = dataSpec.length
        totalResourceLength = C.LENGTH_UNSET.toLong()
        currentChunkIndex = 0
        chunkRemaining = 0L
        upstreamOpened = false

        val host = dataSpec.uri.host?.lowercase().orEmpty()
        chunkingEnabled = shouldChunkHost(host) && dataSpec.httpMethod == DataSpec.HTTP_METHOD_GET

        if (!chunkingEnabled) {
            val len = upstream.open(dataSpec)
            upstreamOpened = true
            return len
        }

        val firstChunkLen = openNextChunk(isFirst = true)
        if (!chunkingEnabled || firstChunkLen == 0L) {
            return firstChunkLen
        }

        // Report accurate total length when known so ExoPlayer seeks & caches smoothly
        return when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            totalResourceLength != C.LENGTH_UNSET.toLong() ->
                (totalResourceLength - dataSpec.position).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    @Throws(IOException::class)
    private fun openNextChunk(isFirst: Boolean): Long {
        closeUpstreamQuietly()
        val baseSpec = activeDataSpec ?: return 0L

        if (totalRemaining == 0L) return 0L
        if (totalResourceLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalResourceLength) {
            return 0L
        }

        val targetChunkSize = nextChunkSizeBytes(currentChunkIndex)
        val requestLen = when {
            totalRemaining != C.LENGTH_UNSET.toLong() -> minOf(targetChunkSize, totalRemaining)
            totalResourceLength != C.LENGTH_UNSET.toLong() ->
                minOf(targetChunkSize, (totalResourceLength - currentPosition).coerceAtLeast(0L))
            else -> targetChunkSize
        }
        if (requestLen <= 0L) return 0L

        val chunkSpec = baseSpec.buildUpon()
            .setPosition(currentPosition)
            .setLength(requestLen)
            .build()

        val openedLen = upstream.open(chunkSpec)
        upstreamOpened = true
        currentUri = upstream.uri ?: baseSpec.uri

        // Learn total file size from Content-Range response header if available (e.g. "bytes 0-262143/3456789")
        val contentRange = findHeaderIgnoreCase(upstream.responseHeaders, "Content-Range")
        val parsedTotal = parseContentRangeTotal(contentRange)
        if (parsedTotal != null && parsedTotal > 0L) {
            totalResourceLength = parsedTotal
        } else if (isFirst && openedLen != C.LENGTH_UNSET.toLong() && openedLen > requestLen) {
            // Server ignored Range header (returned 200 OK full body): disable chunking and read straight through
            chunkingEnabled = false
            totalRemaining = if (baseSpec.length != C.LENGTH_UNSET.toLong()) baseSpec.length else openedLen
            chunkRemaining = openedLen
            return openedLen
        } else if (parsedTotal == null && isFirst && openedLen == C.LENGTH_UNSET.toLong()) {
            // Unknown length without Content-Range: read straight through safely
            chunkingEnabled = false
            chunkRemaining = C.LENGTH_UNSET.toLong()
            return openedLen
        }

        // If server returned fewer bytes than requested (EOF of file), remember true remaining length
        chunkRemaining = openedLen
        currentChunkIndex++

        if (openedLen != C.LENGTH_UNSET.toLong() && openedLen < requestLen && totalResourceLength == C.LENGTH_UNSET.toLong()) {
            totalResourceLength = currentPosition + openedLen
        }
        return openedLen
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!chunkingEnabled) {
            return upstream.read(buffer, offset, length)
        }

        while (true) {
            if (totalRemaining == 0L) return C.RESULT_END_OF_INPUT
            if (totalResourceLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalResourceLength) {
                return C.RESULT_END_OF_INPUT
            }

            if (!upstreamOpened || chunkRemaining == 0L) {
                val nextLen = openNextChunk(isFirst = false)
                if (nextLen == 0L) return C.RESULT_END_OF_INPUT
                if (!chunkingEnabled) {
                    return upstream.read(buffer, offset, length)
                }
            }

            val toRead = if (chunkRemaining != C.LENGTH_UNSET.toLong()) {
                minOf(length.toLong(), chunkRemaining).toInt()
            } else {
                length
            }
            val read = upstream.read(buffer, offset, toRead)
            if (read == C.RESULT_END_OF_INPUT) {
                // Current bounded chunk ended; open the next range unless we reached EOF
                closeUpstreamQuietly()
                if (totalResourceLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalResourceLength) {
                    return C.RESULT_END_OF_INPUT
                }
                if (chunkRemaining > 0L) {
                    // Server ended the stream early before fulfilling the full chunk -> real EOF
                    return C.RESULT_END_OF_INPUT
                }
                continue
            }
            if (read > 0) {
                currentPosition += read
                if (totalRemaining != C.LENGTH_UNSET.toLong()) {
                    totalRemaining = (totalRemaining - read).coerceAtLeast(0L)
                }
                if (chunkRemaining != C.LENGTH_UNSET.toLong()) {
                    chunkRemaining = (chunkRemaining - read).coerceAtLeast(0L)
                }
            }
            return read
        }
    }

    override fun getUri(): Uri? = currentUri ?: upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    @Throws(IOException::class)
    override fun close() {
        activeDataSpec = null
        currentUri = null
        chunkingEnabled = false
        closeUpstreamQuietly()
    }

    private fun closeUpstreamQuietly() {
        if (upstreamOpened) {
            upstreamOpened = false
            try {
                upstream.close()
            } catch (_: IOException) {
                // ignore close errors during chunk rollover
            }
        }
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedRangeDataSource(upstreamFactory.createDataSource())
    }

    companion object {
        const val FIRST_CHUNK_BYTES = 256L * 1024L
        const val STEADY_CHUNK_BYTES = 1024L * 1024L

        fun shouldChunkHost(host: String): Boolean {
            val h = host.lowercase()
            return h.endsWith(".googlevideo.com") || h == "googlevideo.com"
        }

        fun nextChunkSizeBytes(chunkIndex: Int): Long =
            if (chunkIndex <= 0) FIRST_CHUNK_BYTES else STEADY_CHUNK_BYTES

        fun parseContentRangeTotal(headerValue: String?): Long? {
            if (headerValue.isNullOrBlank()) return null
            val totalPart = headerValue.substringAfter('/', "").trim()
            if (totalPart.isEmpty() || totalPart == "*") return null
            return totalPart.toLongOrNull()?.takeIf { it > 0L }
        }

        private fun findHeaderIgnoreCase(
            headers: Map<String, List<String>>,
            name: String,
        ): String? {
            for ((k, v) in headers) {
                if (k.equals(name, ignoreCase = true)) {
                    return v.firstOrNull()
                }
            }
            return null
        }
    }
}
