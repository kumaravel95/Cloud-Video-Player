package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.util.CatalogEntry
import me.kumaravel.cloudvideoplayer.util.PlaybackProgress
import me.kumaravel.cloudvideoplayer.util.PlaylistBrowser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistBrowserTest {

    private val sampleMovies = listOf(
        Movie("News 1", "https://example.com/news1.m3u8", playlist = "Live TV / News"),
        Movie("News 2", "https://example.com/news2.m3u8", playlist = "Live TV / News"),
        Movie("Sports HD", "https://example.com/sports.m3u8", playlist = "Live TV / Sports"),
        Movie("Highlight VOD", "https://example.com/highlight.mp4", playlist = "Live TV"),
        Movie("Tamil Channels", "https://iptv-org.github.io/iptv/languages/tam.m3u"),
        Movie("Movie A", "https://example.com/a.mp4"),
        Movie("Movie B", "https://example.com/b.mp4")
    )

    @Test
    fun parsesAndFormatsPathsCleanly() {
        assertEquals(listOf("Live TV", "News"), PlaylistBrowser.parsePath("  Live TV /  News / "))
        assertEquals(emptyList<String>(), PlaylistBrowser.parsePath("   "))
        assertEquals("Live TV  ›  News", PlaylistBrowser.formatBreadcrumb(listOf("Live TV", "News")))
        assertEquals("News, Sports", PlaylistBrowser.formatChildSummary(listOf("News", "Sports")))
        assertEquals("A, B +2 more", PlaylistBrowser.formatChildSummary(listOf("A", "B", "C", "D")))
    }

    @Test
    fun rootGroupsNestedPlaylistsAndExternalM3u() {
        val entries = PlaylistBrowser.entriesAt(sampleMovies, emptyList())
        assertEquals(4, entries.size)

        val liveFolder = entries[0] as CatalogEntry.PlaylistFolder
        assertEquals("Live TV", liveFolder.name)
        assertEquals(4, liveFolder.totalVideoCount)
        assertEquals(3, liveFolder.liveCount)
        assertFalse(liveFolder.isAllLive)
        assertEquals(listOf("News", "Sports"), liveFolder.childPlaylistNames)

        val m3uCard = entries[1] as CatalogEntry.ExternalPlaylist
        assertEquals("Tamil Channels", m3uCard.movie.title)

        assertTrue(entries[2] is CatalogEntry.VideoItem)
        assertEquals("Movie A", (entries[2] as CatalogEntry.VideoItem).movie.title)
    }

    @Test
    fun drillingIntoFolderShowsSubPlaylistsAndDirectItems() {
        val entries = PlaylistBrowser.entriesAt(sampleMovies, listOf("Live TV"))
        assertEquals(3, entries.size)

        val news = entries[0] as CatalogEntry.PlaylistFolder
        assertEquals("News", news.name)
        assertTrue(news.isAllLive)
        assertEquals(2, news.totalVideoCount)

        val sports = entries[1] as CatalogEntry.PlaylistFolder
        assertEquals("Sports", sports.name)
        assertTrue(sports.isAllLive)

        val vod = entries[2] as CatalogEntry.VideoItem
        assertEquals("Highlight VOD", vod.movie.title)
        assertFalse(vod.isLive)
    }

    @Test
    fun drillingIntoSubPlaylistMarksHlsStreamsAsLive() {
        val entries = PlaylistBrowser.entriesAt(sampleMovies, listOf("Live TV", "News"))
        assertEquals(2, entries.size)
        assertTrue(entries.all { it is CatalogEntry.VideoItem && it.isLive })
    }

    @Test
    fun continueWatchingFloatsNonLiveOnly() {
        val progress = mapOf(
            "https://example.com/b.mp4" to PlaybackProgress(40_000L, 120_000L, updatedAtMs = 10L),
            "https://example.com/news1.m3u8" to PlaybackProgress(40_000L, 120_000L, updatedAtMs = 20L)
        )
        val root = PlaylistBrowser.entriesAt(sampleMovies, emptyList(), progress)
        val first = root[0] as CatalogEntry.VideoItem
        assertEquals("Movie B", first.movie.title)

        val news = PlaylistBrowser.entriesAt(sampleMovies, listOf("Live TV", "News"), progress)
        assertEquals("News 1", (news[0] as CatalogEntry.VideoItem).movie.title)
    }

    @Test
    fun categoriesAndPlayableItemsFilterCleanly() {
        val m3uChannels = listOf(
            Movie("Ch 1", "https://example.com/1.m3u8", playlist = "News", isLive = true),
            Movie("Ch 2", "https://example.com/2.m3u8", playlist = "News", isLive = true),
            Movie("Ch 3", "https://example.com/3.m3u8", playlist = "Sports", isLive = true),
            Movie("Ch 4", "https://example.com/4.m3u8", isLive = true)
        )
        val categories = PlaylistBrowser.categoriesUnder(m3uChannels)
        assertEquals(listOf("All", "News", "Sports", "General"), categories.map { it.name })
        assertEquals(4, categories[0].count)
        assertEquals(2, categories[1].count)

        val newsItems = PlaylistBrowser.playableItemsUnder(m3uChannels, selectedCategory = "News")
        assertEquals(listOf("Ch 1", "Ch 2"), newsItems.map { it.title })

        val allItems = PlaylistBrowser.playableItemsUnder(m3uChannels, selectedCategory = "All")
        assertEquals(4, allItems.size)
    }

    @Test
    fun queueStepWrapsForwardAndBackward() {
        assertEquals(1, me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder.stepIndex(0, 3, +1))
        assertEquals(0, me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder.stepIndex(2, 3, +1))
        assertEquals(2, me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder.stepIndex(0, 3, -1))
        assertEquals(-1, me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder.stepIndex(0, 0, +1))
    }

    @Test
    fun queueHolderTracksAndConsumesLastPlayedUrl() {
        val holder = me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder()
        holder.setLastPlayedUrl("https://example.com/ch2.m3u8")
        assertEquals("https://example.com/ch2.m3u8", holder.peekLastPlayedUrl())
        assertEquals("https://example.com/ch2.m3u8", holder.consumeLastPlayedUrl())
        assertEquals(null, holder.peekLastPlayedUrl())
    }
}
