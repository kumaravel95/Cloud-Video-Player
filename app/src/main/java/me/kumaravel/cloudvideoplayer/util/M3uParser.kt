package me.kumaravel.cloudvideoplayer.util

import me.kumaravel.cloudvideoplayer.data.model.Movie

/**
 * Parses IPTV M3U/M3U8 playlist manifests containing #EXTINF entries into [Movie] items.
 * Maps tvg-logo -> poster and group-title -> playlist path (nested folder).
 */
object M3uParser {

    private val attrRegex = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    fun parse(content: String): List<Movie> {
        if (content.isBlank()) return emptyList()

        val lines = content.lineSequence()
        val result = mutableListOf<Movie>()

        var pendingTitle: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null
        var hasPendingExtInf = false

        for (rawLine in lines) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val attrs = mutableMapOf<String, String>()
                val commaIdx = findTitleCommaIndex(line)
                val headerPart = if (commaIdx >= 0) line.substring(0, commaIdx) else line
                val titlePart = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""

                for (match in attrRegex.findAll(headerPart)) {
                    attrs[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
                }

                pendingTitle = titlePart.ifBlank {
                    attrs["tvg-name"]?.takeIf { it.isNotBlank() }
                }
                pendingLogo = attrs["tvg-logo"]?.takeIf { UrlValidator.isValidHttpUrl(it) }
                pendingGroup = attrs["group-title"]
                    ?.split(';')
                    ?.map { it.replace('\\', '/').trim() }
                    ?.firstOrNull { it.isNotBlank() }
                hasPendingExtInf = true
                continue
            }

            if (line.startsWith("#")) {
                // Skip #EXTM3U, #EXTVLCOPT, #KODIPROP, #EXTGRP, etc. (support #EXTGRP as fallback)
                if (hasPendingExtInf && pendingGroup == null && line.startsWith("#EXTGRP:", ignoreCase = true)) {
                    pendingGroup = line.substringAfter(':').trim().takeIf { it.isNotBlank() }
                }
                continue
            }

            if (UrlValidator.isValidHttpUrl(line)) {
                val title = pendingTitle?.takeIf { it.isNotBlank() }
                    ?: line.substringAfterLast('/').substringBefore('?').ifBlank { "Channel ${result.size + 1}" }

                result.add(
                    Movie(
                        title = title,
                        url = line,
                        poster = pendingLogo,
                        playlist = pendingGroup,
                        isLive = true
                    )
                )
            }

            // Reset pending metadata after consuming a URL line
            pendingTitle = null
            pendingLogo = null
            pendingGroup = null
            hasPendingExtInf = false
        }

        return result
    }

    /**
     * Finds the first comma outside double-quoted attributes so commas inside
     * values like tvg-name="Foo, Bar" don't truncate the channel title.
     */
    private fun findTitleCommaIndex(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return i
            }
        }
        return -1
    }
}
