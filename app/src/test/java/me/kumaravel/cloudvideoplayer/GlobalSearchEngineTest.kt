package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.util.GlobalSearchEngine
import me.kumaravel.cloudvideoplayer.util.SearchableItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalSearchEngineTest {

    private val items = listOf(
        SearchableItem(Movie("Sun TV (1080p)", "https://example.com/suntv.m3u8", playlist = "Entertainment"), sourceLabel = "Tamil TV", isLive = true),
        SearchableItem(Movie("Sun News (720p)", "https://example.com/sunnews.m3u8", playlist = "News"), sourceLabel = "Tamil TV", isLive = true),
        SearchableItem(Movie("Caption America 2025", "https://example.com/cap.mp4", description = "Action superhero film")),
        SearchableItem(Movie("KTV HD", "https://example.com/ktv.m3u8", playlist = "Movies"), sourceLabel = "Tamil TV", isLive = true),
        SearchableItem(Movie("Sun", "https://example.com/sun.m3u8"), sourceLabel = "IPTV", isLive = true)
    )

    @Test
    fun blankQueryReturnsEmptyOutcome() {
        val result = GlobalSearchEngine.search(items, "   ")
        assertTrue(result.matches.isEmpty())
        assertEquals(0, result.totalMatchCount)
    }

    @Test
    fun ranksExactAndPrefixTitleMatchesFirst() {
        val result = GlobalSearchEngine.search(items, "sun")
        assertEquals(3, result.totalMatchCount)
        assertEquals("Sun", result.matches[0].movie.title)
        assertEquals("Sun News (720p)", result.matches[1].movie.title)
        assertEquals("Sun TV (1080p)", result.matches[2].movie.title)
    }

    @Test
    fun multiWordSearchMatchesAcrossTitleSourceAndCategory() {
        val result = GlobalSearchEngine.search(items, "tamil news")
        assertEquals(1, result.totalMatchCount)
        assertEquals("Sun News (720p)", result.matches.single().movie.title)
    }

    @Test
    fun searchesDescriptionAndRespectsLimit() {
        val descMatch = GlobalSearchEngine.search(items, "superhero")
        assertEquals(1, descMatch.totalMatchCount)
        assertEquals("Caption America 2025", descMatch.matches.single().movie.title)

        val limited = GlobalSearchEngine.search(items, "sun", limit = 2)
        assertEquals(3, limited.totalMatchCount)
        assertEquals(2, limited.matches.size)
    }
}
