package com.example

import com.example.player.ChunkedRangeDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkedRangeDataSourceTest {

    @Test
    fun shouldChunkHost_matchesOnlyGoogleVideoDomains() {
        assertTrue(ChunkedRangeDataSource.shouldChunkHost("rr3---sn-gwpa-qxa6.googlevideo.com"))
        assertTrue(ChunkedRangeDataSource.shouldChunkHost("googlevideo.com"))
        assertFalse(ChunkedRangeDataSource.shouldChunkHost("aac.saavncdn.com"))
        assertFalse(ChunkedRangeDataSource.shouldChunkHost("evilgooglevideo.com"))
        assertFalse(ChunkedRangeDataSource.shouldChunkHost(""))
    }

    @Test
    fun nextChunkSizeBytes_usesFastFirstChunkThenSteadyMegabyte() {
        assertEquals(256L * 1024L, ChunkedRangeDataSource.nextChunkSizeBytes(0))
        assertEquals(1024L * 1024L, ChunkedRangeDataSource.nextChunkSizeBytes(1))
        assertEquals(1024L * 1024L, ChunkedRangeDataSource.nextChunkSizeBytes(5))
    }

    @Test
    fun parseContentRangeTotal_parsesValidHeadersAndRejectsWildcards() {
        assertEquals(3_456_789L, ChunkedRangeDataSource.parseContentRangeTotal("bytes 0-262143/3456789"))
        assertEquals(500L, ChunkedRangeDataSource.parseContentRangeTotal("bytes 0-499/500"))
        assertNull(ChunkedRangeDataSource.parseContentRangeTotal("bytes 0-262143/*"))
        assertNull(ChunkedRangeDataSource.parseContentRangeTotal(""))
        assertNull(ChunkedRangeDataSource.parseContentRangeTotal(null))
    }
}
