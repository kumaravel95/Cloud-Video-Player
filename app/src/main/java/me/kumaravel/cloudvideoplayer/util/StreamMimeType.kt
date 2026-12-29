package me.kumaravel.cloudvideoplayer.util

import java.net.URI

object StreamMimeType {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"

    private fun extractLowerPath(rawUrl: String): String? {
        val path = try {
            URI(rawUrl.trim()).path
        } catch (_: Exception) {
            rawUrl.substringBefore('?').substringBefore('#')
        } ?: return null
        return path.lowercase()
    }

    fun inferFromUrl(rawUrl: String): String? {
        val lowerPath = extractLowerPath(rawUrl) ?: return null
        return when {
            lowerPath.endsWith(".m3u8") -> HLS
            lowerPath.endsWith(".mpd") -> DASH
            else -> null
        }
    }

    fun isM3uPlaylistUrl(rawUrl: String): Boolean {
        val lowerPath = extractLowerPath(rawUrl) ?: return false
        return lowerPath.endsWith(".m3u")
    }

    fun isLiveStream(rawUrl: String): Boolean {
        return inferFromUrl(rawUrl) == HLS
    }
}
