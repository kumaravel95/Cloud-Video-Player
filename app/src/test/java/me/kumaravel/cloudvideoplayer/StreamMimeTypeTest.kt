package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.StreamMimeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamMimeTypeTest {

    @Test
    fun detectsHlsStreamsIgnoringQueryParamsAndCase() {
        assertEquals(
            StreamMimeType.HLS,
            StreamMimeType.inferFromUrl("https://cdn.example.com/live/master.m3u8")
        )
        assertEquals(
            StreamMimeType.HLS,
            StreamMimeType.inferFromUrl("https://cdn.example.com/video/PLAYLIST.M3U8?token=abc&exp=999")
        )
    }

    @Test
    fun detectsDashStreamsIgnoringQueryParamsAndCase() {
        assertEquals(
            StreamMimeType.DASH,
            StreamMimeType.inferFromUrl("https://cdn.example.com/video/manifest.mpd")
        )
        assertEquals(
            StreamMimeType.DASH,
            StreamMimeType.inferFromUrl("https://cdn.example.com/video/manifest.MPD?sig=xyz#t=10")
        )
    }

    @Test
    fun returnsNullForProgressiveFormats() {
        assertNull(StreamMimeType.inferFromUrl("https://example.com/movie.mp4"))
        assertNull(StreamMimeType.inferFromUrl("https://example.com/movie.mkv"))
        assertNull(StreamMimeType.inferFromUrl("https://example.com/stream?file=test.m3u8"))
    }
}
