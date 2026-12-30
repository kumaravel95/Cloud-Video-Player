package me.kumaravel.cloudvideoplayer.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.util.LocalM3uStore
import me.kumaravel.cloudvideoplayer.util.LocalM3uUrl
import me.kumaravel.cloudvideoplayer.util.M3uParser
import me.kumaravel.cloudvideoplayer.util.UrlValidator
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

open class M3uRepository(
    private val okHttpClient: OkHttpClient,
    private val localM3uStore: LocalM3uStore? = null
) {
    private val cache = ConcurrentHashMap<String, List<Movie>>()

    open suspend fun fetchPlaylist(
        url: String,
        forceRefresh: Boolean = false,
        allowLocal: Boolean = false
    ): List<Movie> {
        val cleanUrl = url.trim()
        if (LocalM3uUrl.isLocalM3uUrl(cleanUrl)) {
            if (!allowLocal) {
                throw IllegalArgumentException("Local .m3u files are only supported in Local Library.")
            }
            if (!forceRefresh) {
                cache[cleanUrl]?.let { return it }
            }
            val id = LocalM3uUrl.extractId(cleanUrl)
                ?: throw IllegalArgumentException("Invalid local playlist reference.")
            val store = localM3uStore
                ?: throw IOException("Local playlist storage is unavailable.")
            val content = withContext(Dispatchers.IO) {
                store.readContent(id)
            } ?: throw IOException("Local .m3u file not found. Re-import the file or sync from your other device.")
            val channels = M3uParser.parse(content)
            cache[cleanUrl] = channels
            return channels
        }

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
                LocalM3uUrl.readBoundedBytes(stream, LocalM3uUrl.MAX_PLAYLIST_BYTES)
                    .toString(Charsets.UTF_8)
            }
        }

        val channels = M3uParser.parse(bodyText)
        cache[cleanUrl] = channels
        return channels
    }

    open fun invalidate(url: String) {
        cache.remove(url.trim())
    }

    open fun clearCache() {
        cache.clear()
    }
}
