package me.kumaravel.cloudvideoplayer.data.repository

import kotlinx.coroutines.flow.first
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.data.remote.MovieApi
import me.kumaravel.cloudvideoplayer.util.ConfigUrlStore

open class MovieRepository(
    private val api: MovieApi,
    private val configUrlStore: ConfigUrlStore
) {
    open suspend fun getMovies(url: String? = null): List<Movie> {
        val targetUrl = url ?: configUrlStore.configUrl.first()
        return api.getMovies(targetUrl).movies
    }
}
