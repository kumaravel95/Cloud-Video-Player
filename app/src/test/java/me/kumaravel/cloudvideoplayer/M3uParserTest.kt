package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uParserTest {

    @Test
    fun parsesIptvOrgStyleM3uWithGroupsAndLogos() {
        val sample = """
            #EXTM3U
            #EXTINF:-1 tvg-id="SunTV.in" tvg-logo="https://example.com/suntv.png" group-title="Entertainment",Sun TV (1080p)
            https://example.com/suntv/playlist.m3u8
            #EXTINF:-1 tvg-name="News, 24x7" tvg-logo="invalid-logo" group-title="News;Tamil",News 24x7
            #EXTVLCOPT:http-user-agent=CustomAgent
            https://example.com/news24x7/stream.m3u8
            #EXTINF:-1,Ungrouped Channel
            https://example.com/ungrouped.m3u8
            #EXTINF:-1,Bad Protocol
            rtsp://example.com/bad
        """.trimIndent()

        val channels = M3uParser.parse(sample)
        assertEquals(3, channels.size)

        assertEquals("Sun TV (1080p)", channels[0].title)
        assertEquals("https://example.com/suntv/playlist.m3u8", channels[0].url)
        assertEquals("https://example.com/suntv.png", channels[0].poster)
        assertEquals("Entertainment", channels[0].playlist)
        assertEquals(true, channels[0].isLive)

        assertEquals("News 24x7", channels[1].title)
        assertNull(channels[1].poster)
        assertEquals("News", channels[1].playlist)
        assertEquals(true, channels[1].isLive)

        assertEquals("Ungrouped Channel", channels[2].title)
        assertNull(channels[2].playlist)
    }

    @Test
    fun handlesWindowsLineEndingsAndEmptyInput() {
        assertTrue(M3uParser.parse("").isEmpty())
        val crlf = "#EXTM3U\r\n#EXTINF:-1,Test\r\nhttps://example.com/live.m3u8\r\n"
        val parsed = M3uParser.parse(crlf)
        assertEquals(1, parsed.size)
        assertEquals("Test", parsed[0].title)
    }
}
