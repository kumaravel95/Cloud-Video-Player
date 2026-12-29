package me.kumaravel.cloudvideoplayer.util

import me.kumaravel.cloudvideoplayer.data.model.Movie

/**
 * Holds the active channel/movie playback queue and last played URL in memory so Navigation Compose
 * routes never hit Binder size limits for large IPTV playlists (e.g., 100+ channels).
 */
class PlaybackQueueHolder {
    @Volatile
    private var currentQueue: List<Movie> = emptyList()

    @Volatile
    private var lastPlayedUrl: String? = null

    fun setQueue(movies: List<Movie>) {
        currentQueue = movies
    }

    fun getQueue(): List<Movie> = currentQueue

    fun setLastPlayedUrl(url: String) {
        lastPlayedUrl = url
    }

    fun peekLastPlayedUrl(): String? = lastPlayedUrl

    fun consumeLastPlayedUrl(): String? {
        val url = lastPlayedUrl
        lastPlayedUrl = null
        return url
    }

    fun findIndexByUrl(url: String): Int {
        return currentQueue.indexOfFirst { it.url == url }
    }

    companion object {
        fun stepIndex(currentIndex: Int, size: Int, delta: Int): Int {
            if (size <= 0) return -1
            val raw = (currentIndex + delta) % size
            return if (raw < 0) raw + size else raw
        }
    }
}
