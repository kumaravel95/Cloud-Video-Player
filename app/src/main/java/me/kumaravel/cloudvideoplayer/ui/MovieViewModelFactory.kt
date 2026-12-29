package me.kumaravel.cloudvideoplayer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import me.kumaravel.cloudvideoplayer.data.repository.MovieRepository
import me.kumaravel.cloudvideoplayer.util.ConfigUrlStore
import me.kumaravel.cloudvideoplayer.util.LocalLibraryStore

class MovieViewModelFactory(
    private val repository: MovieRepository,
    private val configUrlStore: ConfigUrlStore,
    private val localLibraryStore: LocalLibraryStore? = null
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MovieViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MovieViewModel(repository, configUrlStore, localLibraryStore) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
