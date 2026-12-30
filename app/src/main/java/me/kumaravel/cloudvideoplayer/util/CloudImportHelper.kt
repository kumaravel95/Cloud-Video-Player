package me.kumaravel.cloudvideoplayer.util

import kotlinx.coroutines.CancellationException
import me.kumaravel.cloudvideoplayer.data.model.Movie

sealed class CloudImportResult {
    data object NotConfigured : CloudImportResult()
    data class Imported(val addedCount: Int) : CloudImportResult()
    data class Failed(val message: String) : CloudImportResult()
}

/**
 * Imports movies from a configured Cloud JSON URL into Local Library when valid.
 * Always skips silently if no valid non-placeholder URL is configured, and never
 * throws non-cancellation errors so LAN sync can proceed even when offline.
 */
object CloudImportHelper {
    suspend fun importIfConfigured(
        cloudUrl: String?,
        fetchMovies: suspend (String) -> List<Movie>,
        importMovies: suspend (List<Movie>) -> Int
    ): CloudImportResult {
        val trimmed = cloudUrl?.trim().orEmpty()
        if (UrlValidator.isPlaceholderOrBlank(trimmed) || !UrlValidator.isValidHttpUrl(trimmed)) {
            return CloudImportResult.NotConfigured
        }
        return try {
            val fetched = fetchMovies(trimmed)
            val added = importMovies(fetched)
            CloudImportResult.Imported(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudImportResult.Failed(e.message?.takeIf { it.isNotBlank() } ?: "Unknown error")
        }
    }
}
