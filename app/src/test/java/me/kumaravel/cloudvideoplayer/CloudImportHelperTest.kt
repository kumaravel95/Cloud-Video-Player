package me.kumaravel.cloudvideoplayer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.util.CloudImportHelper
import me.kumaravel.cloudvideoplayer.util.CloudImportResult
import me.kumaravel.cloudvideoplayer.util.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CloudImportHelperTest {

    @Test
    fun skipsWhenCloudUrlIsBlankPlaceholderOrInvalid() = runBlocking {
        var fetchCalled = false
        val inputs = listOf(null, "", "   ", Constants.MOVIES_CONFIG_URL, "not-a-url", "ftp://host/list.json")

        for (raw in inputs) {
            val result = CloudImportHelper.importIfConfigured(
                cloudUrl = raw,
                fetchMovies = {
                    fetchCalled = true
                    emptyList()
                },
                importMovies = { 0 }
            )
            assertEquals(CloudImportResult.NotConfigured, result)
        }
        assertFalse(fetchCalled)
    }

    @Test
    fun fetchesAndImportsWhenValidCloudUrlIsConfigured() = runBlocking {
        var receivedUrl: String? = null
        val sampleMovies = listOf(
            Movie(title = "Movie A", url = "https://example.com/a.mp4"),
            Movie(title = "Movie B", url = "https://example.com/b.mp4")
        )

        val result = CloudImportHelper.importIfConfigured(
            cloudUrl = "  https://example.com/movies.json  ",
            fetchMovies = { url ->
                receivedUrl = url
                sampleMovies
            },
            importMovies = { movies ->
                assertEquals(sampleMovies, movies)
                1
            }
        )

        assertEquals("https://example.com/movies.json", receivedUrl)
        assertEquals(CloudImportResult.Imported(1), result)
    }

    @Test
    fun returnsFailedResultOnNetworkError() = runBlocking {
        val result = CloudImportHelper.importIfConfigured(
            cloudUrl = "https://example.com/movies.json",
            fetchMovies = { throw IOException("Network unreachable") },
            importMovies = { 0 }
        )

        assertEquals(CloudImportResult.Failed("Network unreachable"), result)
    }

    @Test
    fun rethrowsCancellationException() = runBlocking {
        var caught = false
        try {
            CloudImportHelper.importIfConfigured(
                cloudUrl = "https://example.com/movies.json",
                fetchMovies = { throw CancellationException("cancelled") },
                importMovies = { 0 }
            )
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue(caught)
    }
}
