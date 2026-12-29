package me.kumaravel.cloudvideoplayer.util

import java.net.URI

object StreamMimeType {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"

    fun inferFromUrl(rawUrl: String): String? {
        val path = try {
            URI(rawUrl.trim()).path
        } catch (_: Exception) {
            rawUrl.substringBefore('?').substringBefore('#')
        } ?: return null

        val lowerPath = path.lowercase()
        return when {
            lowerPath.endsWith(".m3u8") || lowerPath.endsWith(".m3u") -> HLS
            lowerPath.endsWith(".mpd") -> DASH
            else -> null
        }
    }
}
