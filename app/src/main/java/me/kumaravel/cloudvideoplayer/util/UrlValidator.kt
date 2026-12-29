package me.kumaravel.cloudvideoplayer.util

import java.net.URI

object UrlValidator {
    fun isValidHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isPlaceholderOrBlank(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.isEmpty() || trimmed == Constants.MOVIES_CONFIG_URL
    }
}
