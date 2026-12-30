package me.kumaravel.cloudvideoplayer

import kotlinx.coroutines.runBlocking
import me.kumaravel.cloudvideoplayer.data.repository.M3uRepository
import me.kumaravel.cloudvideoplayer.util.FileLocalM3uStore
import me.kumaravel.cloudvideoplayer.util.LocalM3uUrl
import me.kumaravel.cloudvideoplayer.util.StreamMimeType
import me.kumaravel.cloudvideoplayer.util.UrlValidator
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException

class LocalM3uStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun buildsAndValidatesLocalM3uUrls() {
        val url = LocalM3uUrl.buildUrl("abc-123_XYZ")
        assertEquals("local-m3u://playlist/abc-123_XYZ.m3u", url)
        assertTrue(LocalM3uUrl.isLocalM3uUrl(url))
        assertEquals("abc-123_XYZ", LocalM3uUrl.extractId(url))

        // Matches playlist classification so Home/Search reuse the split-panel UI
        assertTrue(StreamMimeType.isM3uPlaylistUrl(url))
        assertFalse(StreamMimeType.isLiveStream(url))
        assertNull(StreamMimeType.inferFromUrl(url))

        // Cloud URL validator continues to reject local-m3u://
        assertFalse(UrlValidator.isValidHttpUrl(url))
    }

    @Test
    fun rejectsTraversalAndMalformedLocalM3uUrls() {
        assertNull(LocalM3uUrl.extractId("local-m3u://playlist/../../etc/passwd.m3u"))
        assertNull(LocalM3uUrl.extractId("local-m3u://playlist/sub/dir.m3u"))
        assertNull(LocalM3uUrl.extractId("local-m3u://playlist/not-m3u.txt"))
        assertNull(LocalM3uUrl.extractId("https://example.com/list.m3u"))
        assertFalse(LocalM3uUrl.isLocalM3uUrl("local-m3u://playlist/.m3u"))
    }

    @Test
    fun derivesTitleFromFileNames() {
        assertEquals("Tamil IPTV", LocalM3uUrl.titleFromFileName("Tamil IPTV.m3u"))
        assertEquals("Sports", LocalM3uUrl.titleFromFileName("C:\\Users\\Me\\Sports.M3U8"))
        assertEquals("News", LocalM3uUrl.titleFromFileName("/sdcard/Download/News.m3u"))
        assertEquals("Local Playlist", LocalM3uUrl.titleFromFileName(""))
        assertEquals("Local Playlist", LocalM3uUrl.titleFromFileName(".m3u"))
    }

    @Test(expected = IOException::class)
    fun readBoundedBytesRejectsOversizedInput() {
        val data = ByteArray(64)
        LocalM3uUrl.readBoundedBytes(ByteArrayInputStream(data), maxBytes = 32)
    }

    @Test
    fun fileStoreSavesReadsAndDeletesSafely() {
        val store = FileLocalM3uStore(tempFolder.newFolder("local_m3u"))
        val sample = "#EXTM3U\n#EXTINF:-1 group-title=\"News\",Channel 1\nhttps://example.com/ch1.m3u8\n"

        assertFalse(store.exists("pl-1"))
        store.saveContent("pl-1", sample)
        assertTrue(store.exists("pl-1"))
        assertEquals(sample, store.readContent("pl-1"))
        assertTrue(store.delete("pl-1"))
        assertFalse(store.exists("pl-1"))
        assertNull(store.readContent("pl-1"))
    }

    @Test
    fun repositoryAllowsLocalM3uOnlyWhenEnabled() = runBlocking {
        val store = FileLocalM3uStore(tempFolder.newFolder("repo_m3u"))
        val sample = """
            #EXTM3U
            #EXTINF:-1 group-title="Movies",Demo Channel
            https://example.com/demo.m3u8
        """.trimIndent()
        store.saveContent("demo-1", sample)
        val url = LocalM3uUrl.buildUrl("demo-1")

        val repo = M3uRepository(OkHttpClient(), store)

        // Rejected in Cloud URL mode (allowLocal = false)
        val cloudError = runCatching {
            repo.fetchPlaylist(url, allowLocal = false)
        }.exceptionOrNull()
        assertTrue(cloudError is IllegalArgumentException)

        // Allowed in Local Library mode (allowLocal = true)
        val channels = repo.fetchPlaylist(url, allowLocal = true)
        assertEquals(1, channels.size)
        assertEquals("Demo Channel", channels[0].title)
        assertEquals("Movies", channels[0].playlist)
        assertEquals(true, channels[0].isLive)

        // Invalidate + delete surfaces missing-file error
        store.delete("demo-1")
        repo.invalidate(url)
        val missingError = runCatching {
            repo.fetchPlaylist(url, allowLocal = true)
        }.exceptionOrNull()
        assertTrue(missingError is IOException)
    }
}
