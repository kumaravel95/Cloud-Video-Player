package me.kumaravel.cloudvideoplayer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.data.repository.MovieRepository
import me.kumaravel.cloudvideoplayer.util.ConfigUrlStore
import me.kumaravel.cloudvideoplayer.util.UrlValidator
import retrofit2.HttpException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed class UIState {
    object Loading : UIState()
    object NeedsConfig : UIState()
    data class Success(val movies: List<Movie>) : UIState()
    data class Error(val message: String) : UIState()
    object Empty : UIState()
}

class MovieViewModel(
    private val repository: MovieRepository,
    private val configUrlStore: ConfigUrlStore
) : ViewModel() {

    private val _uiState = MutableStateFlow<UIState>(UIState.Loading)
    val uiState: StateFlow<UIState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var latestUrl: String? = null

    init {
        viewModelScope.launch {
            configUrlStore.configUrl
                .distinctUntilChanged()
                .collect { url ->
                    latestUrl = url
                    fetchMovies(url)
                }
        }
    }

    fun fetchMovies(url: String? = latestUrl) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val targetUrl = url?.trim()
            if (targetUrl != null && UrlValidator.isPlaceholderOrBlank(targetUrl)) {
                _uiState.value = UIState.NeedsConfig
                return@launch
            }
            if (targetUrl != null && !UrlValidator.isValidHttpUrl(targetUrl)) {
                _uiState.value = UIState.Error("Invalid URL. Please enter a valid http:// or https:// URL in Settings.")
                return@launch
            }

            _uiState.value = UIState.Loading
            try {
                val movies = repository.getMovies(targetUrl)
                _uiState.value = if (movies.isEmpty()) {
                    UIState.Empty
                } else {
                    UIState.Success(movies)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = UIState.Error(formatErrorMessage(e))
            }
        }
    }

    private fun formatErrorMessage(error: Exception): String {
        return when (error) {
            is UnknownHostException -> "Could not reach server. Check the URL and network connection."
            is SocketTimeoutException -> "Request timed out. Please try again."
            is HttpException -> "Server returned HTTP ${error.code()}."
            is SerializationException -> "Invalid movies JSON format."
            else -> error.message?.takeIf { it.isNotBlank() } ?: "Unknown error"
        }
    }
}
