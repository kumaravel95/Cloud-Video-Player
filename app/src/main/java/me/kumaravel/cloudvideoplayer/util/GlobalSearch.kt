package me.kumaravel.cloudvideoplayer.util

import me.kumaravel.cloudvideoplayer.data.model.Movie

data class SearchableItem(
    val movie: Movie,
    val sourceLabel: String? = null,
    val isLive: Boolean = PlaylistBrowser.isMovieLive(movie)
)

data class SearchOutcome(
    val matches: List<SearchableItem>,
    val totalMatchCount: Int
)

object GlobalSearchEngine {
    const val DEFAULT_RESULT_LIMIT = 150

    /**
     * Filters and ranks [items] by [rawQuery] across title, playlist/category, source name,
     * and description. Multi-word queries require all terms to match (AND semantics).
     */
    fun search(
        items: List<SearchableItem>,
        rawQuery: String,
        limit: Int = DEFAULT_RESULT_LIMIT
    ): SearchOutcome {
        val terms = rawQuery.trim().lowercase()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        if (terms.isEmpty()) {
            return SearchOutcome(emptyList(), 0)
        }

        val fullQuery = terms.joinToString(" ")
        val scored = mutableListOf<Pair<Int, SearchableItem>>()

        for (item in items) {
            val titleLower = item.movie.title.lowercase()
            val playlistLower = item.movie.playlist.orEmpty().lowercase()
            val sourceLower = item.sourceLabel.orEmpty().lowercase()
            val descLower = item.movie.description.orEmpty().lowercase()

            val allMatch = terms.all { term ->
                titleLower.contains(term) ||
                    playlistLower.contains(term) ||
                    sourceLower.contains(term) ||
                    descLower.contains(term)
            }
            if (!allMatch) continue

            val score = when {
                titleLower == fullQuery -> 0
                titleLower.startsWith(fullQuery) -> 1
                terms.all { titleLower.contains(it) } -> 2
                terms.any { titleLower.contains(it) } -> 3
                playlistLower.contains(fullQuery) || sourceLower.contains(fullQuery) -> 4
                else -> 5
            }
            scored.add(score to item)
        }

        scored.sortWith(compareBy<Pair<Int, SearchableItem>> { it.first }.thenBy { it.second.movie.title.lowercase() })

        return SearchOutcome(
            matches = scored.take(limit).map { it.second },
            totalMatchCount = scored.size
        )
    }
}
