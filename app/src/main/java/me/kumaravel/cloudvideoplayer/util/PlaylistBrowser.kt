package me.kumaravel.cloudvideoplayer.util

import me.kumaravel.cloudvideoplayer.data.model.Movie

sealed class CatalogEntry {
    abstract val key: String

    data class PlaylistFolder(
        val name: String,
        val path: List<String>,
        val totalVideoCount: Int,
        val liveCount: Int,
        val childPlaylistNames: List<String>,
        val coverPoster: String?
    ) : CatalogEntry() {
        override val key: String = "playlist:${path.joinToString("/")}"
        val isAllLive: Boolean get() = liveCount > 0 && liveCount == totalVideoCount
    }

    data class ExternalPlaylist(
        val movie: Movie
    ) : CatalogEntry() {
        override val key: String = "m3u:${movie.url}"
    }

    data class VideoItem(
        val movie: Movie,
        val isLive: Boolean
    ) : CatalogEntry() {
        override val key: String = "video:${movie.url}"
    }
}

object PlaylistBrowser {
    fun parsePath(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun formatBreadcrumb(path: List<String>): String {
        return path.joinToString("  ›  ")
    }

    fun formatChildSummary(childNames: List<String>, maxNames: Int = 2): String {
        if (childNames.isEmpty()) return ""
        return if (childNames.size <= maxNames) {
            childNames.joinToString(", ")
        } else {
            val shown = childNames.take(maxNames).joinToString(", ")
            "$shown +${childNames.size - maxNames} more"
        }
    }

    fun isMovieLive(movie: Movie): Boolean {
        return movie.isLive ?: StreamMimeType.isLiveStream(movie.url)
    }

    /**
     * Builds the visible grid entries at [currentPath]:
     *  - In-progress non-live videos at this level float first ("Continue Watching").
     *  - Child playlist folders and external .m3u playlists appear next.
     *  - Remaining direct videos / live channels follow in original order.
     */
    fun entriesAt(
        movies: List<Movie>,
        currentPath: List<String>,
        progressMap: Map<String, PlaybackProgress> = emptyMap()
    ): List<CatalogEntry> {
        val directVideos = mutableListOf<CatalogEntry.VideoItem>()
        val externalPlaylists = mutableListOf<CatalogEntry.ExternalPlaylist>()
        val folderBuckets = linkedMapOf<String, MutableList<Pair<Movie, List<String>>>>()

        for (movie in movies) {
            val segments = parsePath(movie.playlist)
            if (!segments.startsWith(currentPath)) continue

            if (segments.size == currentPath.size) {
                if (StreamMimeType.isM3uPlaylistUrl(movie.url)) {
                    externalPlaylists.add(CatalogEntry.ExternalPlaylist(movie))
                } else {
                    directVideos.add(
                        CatalogEntry.VideoItem(
                            movie = movie,
                            isLive = isMovieLive(movie)
                        )
                    )
                }
            } else {
                val nextFolderName = segments[currentPath.size]
                folderBuckets.getOrPut(nextFolderName) { mutableListOf() }
                    .add(movie to segments)
            }
        }

        val (inProgressVideos, otherVideos) = directVideos.partition { item ->
            if (item.isLive) return@partition false
            val p = progressMap[item.movie.url]
            p != null && PlaybackProgressPolicy.computeResumePositionMs(p.positionMs, p.durationMs) > 0L
        }
        val sortedInProgress = inProgressVideos.sortedByDescending {
            progressMap[it.movie.url]?.updatedAtMs ?: 0L
        }

        val folders = folderBuckets.map { (folderName, items) ->
            val folderPath = currentPath + folderName
            val childNames = items
                .mapNotNull { (_, segs) -> segs.getOrNull(folderPath.size) }
                .distinct()
            val liveCount = items.count { (movie, _) -> isMovieLive(movie) }
            val coverPoster = items.firstNotNullOfOrNull { (movie, _) ->
                movie.poster?.takeIf { it.isNotBlank() }
            }
            CatalogEntry.PlaylistFolder(
                name = folderName,
                path = folderPath,
                totalVideoCount = items.size,
                liveCount = liveCount,
                childPlaylistNames = childNames,
                coverPoster = coverPoster
            )
        }

        return sortedInProgress + folders + externalPlaylists + otherVideos
    }

    data class CategorySummary(
        val name: String,
        val count: Int,
        val liveCount: Int,
        val isAll: Boolean = false
    )

    /**
     * Collects all sub-playlist / category names under [basePath] (with an "All" entry first)
     * for the playlist split-panel side menu.
     */
    fun categoriesUnder(
        movies: List<Movie>,
        basePath: List<String> = emptyList()
    ): List<CategorySummary> {
        val scoped = movies.filter { parsePath(it.playlist).startsWith(basePath) && !StreamMimeType.isM3uPlaylistUrl(it.url) }
        val counts = linkedMapOf<String, Pair<Int, Int>>() // name -> (total, live)

        for (movie in scoped) {
            val segments = parsePath(movie.playlist)
            val category = segments.getOrNull(basePath.size) ?: "General"
            val prev = counts[category] ?: (0 to 0)
            val liveAdd = if (isMovieLive(movie)) 1 else 0
            counts[category] = (prev.first + 1) to (prev.second + liveAdd)
        }

        val totalLive = scoped.count { isMovieLive(it) }
        val result = mutableListOf(
            CategorySummary(name = "All", count = scoped.size, liveCount = totalLive, isAll = true)
        )
        counts.forEach { (name, pair) ->
            result.add(CategorySummary(name = name, count = pair.first, liveCount = pair.second))
        }
        return result
    }

    /**
     * Returns all playable items under [basePath], optionally filtered to [selectedCategory]
     * (null or "All" returns everything under [basePath]).
     */
    fun playableItemsUnder(
        movies: List<Movie>,
        basePath: List<String> = emptyList(),
        selectedCategory: String? = null
    ): List<Movie> {
        val filterAll = selectedCategory.isNullOrBlank() || selectedCategory == "All"
        return movies.filter { movie ->
            if (StreamMimeType.isM3uPlaylistUrl(movie.url)) return@filter false
            val segments = parsePath(movie.playlist)
            if (!segments.startsWith(basePath)) return@filter false
            if (filterAll) return@filter true
            val category = segments.getOrNull(basePath.size) ?: "General"
            category.equals(selectedCategory, ignoreCase = true)
        }
    }

    private fun List<String>.startsWith(prefix: List<String>): Boolean {
        if (prefix.size > this.size) return false
        for (i in prefix.indices) {
            if (!this[i].equals(prefix[i], ignoreCase = true)) return false
        }
        return true
    }
}
