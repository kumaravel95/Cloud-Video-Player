package me.kumaravel.cloudvideoplayer.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.util.M3uParser
import me.kumaravel.cloudvideoplayer.util.UrlValidator
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

open class M3uRepository(
    private val okHttpClient: OkHttpClient
) {
    private val cache = ConcurrentHashMap<String, List<Movie>>()

    open suspend fun fetchPlaylist(url: String, forceRefresh: Boolean = false): List<Movie> {
        val cleanUrl = url.trim()
        if (!UrlValidator.isValidHttpUrl(cleanUrl)) {
            throw IllegalArgumentException("Invalid playlist URL.")
        }
        if (!forceRefresh) {
            cache[cleanUrl]?.let { return it }
        }

        val bodyText = withContext(Dispatchers.IO) {
            val request = Request.Builder().url(cleanUrl).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Server returned HTTP ${response.code}.")
                }
                val stream = response.body?.byteStream()
                    ?: throw IOException("Empty playlist response.")
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_PLAYLIST_BYTES) {
                        throw IOException("Playlist file is too large (over 5 MB).")
                    }
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }

        val channels = M3uParser.parse(bodyText)
        cache[cleanUrl] = channels
        return channels
    }

    open fun clearCache() {
        cache.clear()
    }

    companion object {
        private const val MAX_PLAYLIST_BYTES = 5 * 1024 * 1024
    }
}
