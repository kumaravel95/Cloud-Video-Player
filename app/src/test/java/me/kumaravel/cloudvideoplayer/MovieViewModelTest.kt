package me.kumaravel.cloudvideoplayer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.data.model.MovieListResponse
import me.kumaravel.cloudvideoplayer.data.remote.MovieApi
import me.kumaravel.cloudvideoplayer.data.repository.MovieRepository
import me.kumaravel.cloudvideoplayer.ui.MovieViewModel
import me.kumaravel.cloudvideoplayer.ui.UIState
import me.kumaravel.cloudvideoplayer.util.ConfigUrlStore
import me.kumaravel.cloudvideoplayer.util.Constants
import me.kumaravel.cloudvideoplayer.util.DataSource
import me.kumaravel.cloudvideoplayer.util.LocalLibraryMerger
import me.kumaravel.cloudvideoplayer.util.LocalLibraryStore
import me.kumaravel.cloudvideoplayer.util.LocalMovie
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MovieViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeConfigUrlStore(
        initial: String,
        initialSource: DataSource = DataSource.CLOUD_URL
    ) : ConfigUrlStore {
        val state = MutableStateFlow(initial)
        val sourceState = MutableStateFlow(initialSource)
        override val configUrl: Flow<String> = state
        override val dataSource: Flow<DataSource> = sourceState
        override suspend fun saveConfigUrl(url: String) {
            state.value = url
        }
        override suspend fun saveDataSource(source: DataSource) {
            sourceState.value = source
        }
    }

    private class FakeLocalLibraryStore(initial: List<LocalMovie> = emptyList()) : LocalLibraryStore {
        val list = MutableStateFlow(initial)
        override val entriesFlow: Flow<List<LocalMovie>> = list
        override val activeMoviesFlow: Flow<List<Movie>> = list.map { LocalLibraryMerger.activeMovies(it) }
        override suspend fun getAllEntries(): List<LocalMovie> = list.value
        override suspend fun upsertMovie(
            id: String?,
            title: String,
            url: String,
            poster: String?,
            description: String?,
            playlist: String?,
            nowMs: Long
        ): LocalMovie {
            val movie = LocalMovie(id ?: "new", title, url, poster, description, playlist, nowMs, false)
            list.value = LocalLibraryMerger.merge(list.value, listOf(movie), nowMs).merged
            return movie
        }
        override suspend fun deleteMovie(id: String, nowMs: Long): Boolean = false
        override suspend fun importFromMovies(movies: List<Movie>, nowMs: Long): Int = 0
        override suspend fun mergeRemote(remote: List<LocalMovie>, nowMs: Long): Boolean = false
    }

    private class FakeMovieApi(
        private val handler: suspend (String) -> MovieListResponse
    ) : MovieApi {
        var callCount = 0
        override suspend fun getMovies(url: String): MovieListResponse {
            callCount++
            return handler(url)
        }
    }

    @Test
    fun placeholderUrlEmitsNeedsConfigWithoutNetworkCall() = runTest {
        val store = FakeConfigUrlStore(Constants.MOVIES_CONFIG_URL)
        val api = FakeMovieApi { error("Should not be called") }
        val viewModel = MovieViewModel(MovieRepository(api, store), store)

        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is UIState.NeedsConfig)
        assertEquals(0, api.callCount)
    }

    @Test
    fun successfulFetchEmitsMovies() = runTest {
        val expected = listOf(Movie(title = "Demo", url = "https://example.com/demo.mp4"))
        val store = FakeConfigUrlStore("https://example.com/movies.json")
        val api = FakeMovieApi { MovieListResponse(expected) }
        val viewModel = MovieViewModel(MovieRepository(api, store), store)

        advanceUntilIdle()

        assertEquals(UIState.Success(expected), viewModel.uiState.value)
        assertEquals(1, api.callCount)
    }

    @Test
    fun emptyListEmitsEmptyState() = runTest {
        val store = FakeConfigUrlStore("https://example.com/movies.json")
        val api = FakeMovieApi { MovieListResponse(emptyList()) }
        val viewModel = MovieViewModel(MovieRepository(api, store), store)

        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is UIState.Empty)
    }

    @Test
    fun invalidUrlEmitsErrorWithoutNetworkCall() = runTest {
        val store = FakeConfigUrlStore("ftp://example.com/movies.json")
        val api = FakeMovieApi { error("Should not be called") }
        val viewModel = MovieViewModel(MovieRepository(api, store), store)

        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is UIState.Error)
        assertEquals(0, api.callCount)
    }

    @Test
    fun newerRequestCancelsStaleRequest() = runTest {
        val slowResponse = CompletableDeferred<MovieListResponse>()
        val fastMovie = listOf(Movie(title = "Fast", url = "https://example.com/fast.mp4"))
        val staleMovie = listOf(Movie(title = "Stale", url = "https://example.com/stale.mp4"))

        val store = FakeConfigUrlStore("https://example.com/slow.json")
        val api = FakeMovieApi { url ->
            if (url.contains("slow")) slowResponse.await() else MovieListResponse(fastMovie)
        }
        val viewModel = MovieViewModel(MovieRepository(api, store), store)

        // Start slow request
        testScheduler.runCurrent()

        // Switch to fast URL before slow finishes
        store.saveConfigUrl("https://example.com/fast.json")
        advanceUntilIdle()

        // Complete slow response afterward; state must remain Fast
        slowResponse.complete(MovieListResponse(staleMovie))
        advanceUntilIdle()

        assertEquals(UIState.Success(fastMovie), viewModel.uiState.value)
    }

    @Test
    fun duplicateUrlEmissionDoesNotRefetch() = runTest {
        val store = FakeConfigUrlStore("https://example.com/movies.json")
        val api = FakeMovieApi { MovieListResponse(emptyList()) }
        MovieViewModel(MovieRepository(api, store), store)

        advanceUntilIdle()
        store.saveConfigUrl("https://example.com/movies.json")
        advanceUntilIdle()

        assertEquals(1, api.callCount)
    }

    @Test
    fun localLibrarySourceSkipsCloudFetchAndUpdatesReactively() = runTest {
        val store = FakeConfigUrlStore(Constants.MOVIES_CONFIG_URL, DataSource.LOCAL_LIBRARY)
        val api = FakeMovieApi { error("Cloud API must not be called in Local Library mode") }
        val localStore = FakeLocalLibraryStore(
            listOf(LocalMovie("1", "Local Demo", "https://example.com/local.mp4", updatedAtMs = 100L))
        )
        val viewModel = MovieViewModel(MovieRepository(api, store), store, localStore)

        advanceUntilIdle()

        assertEquals(0, api.callCount)
        assertEquals(
            UIState.Success(listOf(Movie("Local Demo", "https://example.com/local.mp4"))),
            viewModel.uiState.value
        )

        localStore.upsertMovie("2", "Added Movie", "https://example.com/added.mp4", null, null, nowMs = 200L)
        advanceUntilIdle()

        val current = viewModel.uiState.value as UIState.Success
        assertEquals(listOf("Added Movie", "Local Demo"), current.movies.map { it.title })
    }
}
