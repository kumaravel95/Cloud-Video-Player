package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.LocalConfigHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalConfigHttpTest {

    @Test
    fun parsesFormUrlEncodedBody() {
        val parsed = LocalConfigHttp.parseFormUrlEncoded(
            "t=abc123&url=https%3A%2F%2Fexample.com%2Fmovies.json%3Fsig%3Da%2Bb"
        )
        assertEquals("abc123", parsed["t"])
        assertEquals("https://example.com/movies.json?sig=a+b", parsed["url"])
    }

    @Test
    fun verifiesTokens() {
        assertTrue(LocalConfigHttp.tokensMatch("deadbeef", "deadbeef"))
        assertFalse(LocalConfigHttp.tokensMatch("deadbeef", "deadbeee"))
        assertFalse(LocalConfigHttp.tokensMatch("deadbeef", null))
    }

    @Test
    fun escapesHtmlSpecialCharacters() {
        assertEquals(
            "&lt;script&gt;&quot;x&quot;&#39;&amp;",
            LocalConfigHttp.escapeHtml("<script>\"x\"'&")
        )
    }

    @Test
    fun formatsJsonStatusSafely() {
        assertEquals(
            """{"ok":true,"message":"Loaded \"Tamil\" (5 channel(s))\nOK"}""",
            LocalConfigHttp.jsonStatus(true, "Loaded \"Tamil\" (5 channel(s))\nOK")
        )
    }
}
