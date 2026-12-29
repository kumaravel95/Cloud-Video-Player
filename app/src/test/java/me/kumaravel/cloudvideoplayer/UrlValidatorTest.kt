package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.Constants
import me.kumaravel.cloudvideoplayer.util.UrlValidator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun validHttpAndHttpsUrlsPass() {
        assertTrue(UrlValidator.isValidHttpUrl("https://example.com/movies.json"))
        assertTrue(UrlValidator.isValidHttpUrl("http://192.168.1.10:8080/movies.json"))
        assertTrue(UrlValidator.isValidHttpUrl("  https://cdn.example.com/list.json?token=abc  "))
    }

    @Test
    fun invalidUrlsFail() {
        assertFalse(UrlValidator.isValidHttpUrl(""))
        assertFalse(UrlValidator.isValidHttpUrl("   "))
        assertFalse(UrlValidator.isValidHttpUrl("ftp://example.com/movies.json"))
        assertFalse(UrlValidator.isValidHttpUrl("file:///sdcard/movies.json"))
        assertFalse(UrlValidator.isValidHttpUrl("not a url"))
        assertFalse(UrlValidator.isValidHttpUrl("https://"))
    }

    @Test
    fun placeholderAndBlankDetected() {
        assertTrue(UrlValidator.isPlaceholderOrBlank(""))
        assertTrue(UrlValidator.isPlaceholderOrBlank("   "))
        assertTrue(UrlValidator.isPlaceholderOrBlank(Constants.MOVIES_CONFIG_URL))
        assertFalse(UrlValidator.isPlaceholderOrBlank("https://example.com/movies.json"))
    }
}
