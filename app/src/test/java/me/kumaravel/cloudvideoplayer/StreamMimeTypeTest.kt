package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.StreamMimeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamMimeTypeTest {

    @Test
    fun detectsLiveStreamsAndM3uPlaylistsSeparately() {
        assertTrue(StreamMimeType.isLiveStream("https://cdn.example.com/live/channel.m3u8"))
        assertFalse(StreamMimeType.isM3uPlaylistUrl("https://cdn.example.com/live/channel.m3u8"))

        assertTrue(StreamMimeType.isM3uPlaylistUrl("https://iptv-org.github.io/iptv/languages/tam.m3u"))
        assertTrue(StreamMimeType.isM3uPlaylistUrl("https://example.com/list.M3U?token=1"))
        assertFalse(StreamMimeType.isLiveStream("https://iptv-org.github.io/iptv/languages/tam.m3u"))

        assertFalse(StreamMimeType.isLiveStream("https://cdn.example.com/video/movie.mp4"))
        assertFalse(StreamMimeType.isM3uPlaylistUrl("https://cdn.example.com/video/movie.mp4"))
    }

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
    fun returnsNullForProgressiveAndM3uPlaylistUrls() {
        assertNull(StreamMimeType.inferFromUrl("https://example.com/movie.mp4"))
        assertNull(StreamMimeType.inferFromUrl("https://example.com/movie.mkv"))
        assertNull(StreamMimeType.inferFromUrl("https://iptv-org.github.io/iptv/languages/tam.m3u"))
    }
}
