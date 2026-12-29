package me.kumaravel.cloudvideoplayer

import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import me.kumaravel.cloudvideoplayer.ui.MovieViewModel
import me.kumaravel.cloudvideoplayer.ui.UIState
import me.kumaravel.cloudvideoplayer.ui.screens.HomeScreen
import me.kumaravel.cloudvideoplayer.ui.screens.PlayerScreen
import me.kumaravel.cloudvideoplayer.ui.screens.SearchScreen
import me.kumaravel.cloudvideoplayer.ui.screens.SettingsScreen
import me.kumaravel.cloudvideoplayer.ui.theme.CloudVideoPlayerTheme
import me.kumaravel.cloudvideoplayer.util.DataSource
import me.kumaravel.cloudvideoplayer.util.PlaylistBrowser
import me.kumaravel.cloudvideoplayer.util.UrlValidator

@Serializable
private data object HomeRoute

@Serializable
private data object SearchRoute

@Serializable
private data object SettingsRoute

@Serializable
private data class PlayerRoute(
    val encodedUrl: String,
    val title: String = "",
    val isLive: Boolean = false
)

private fun encodeRouteUrl(url: String): String {
    return Base64.encodeToString(
        url.toByteArray(Charsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    )
}

private fun decodeRouteUrl(encoded: String): String {
    return try {
        String(
            Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
            Charsets.UTF_8
        )
    } catch (_: IllegalArgumentException) {
        ""
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as CloudVideoPlayerApp
        handleDeepLink(intent, app)

        setContent {
            CloudVideoPlayerTheme {
                val navController = rememberNavController()
                val viewModel: MovieViewModel = viewModel(factory = app.movieViewModelFactory)
                val uiState by viewModel.uiState.collectAsState()
                val activeSource by viewModel.activeSource.collectAsState()
                val progressMap by app.playbackProgressStore.progressMap.collectAsState(initial = emptyMap())
                val peers by app.lanSyncManager.peers.collectAsState()
                val syncStatus by app.lanSyncManager.status.collectAsState()

                NavHost(navController = navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        HomeScreen(
                            uiState = uiState,
                            activeSource = activeSource,
                            peerCount = peers.size,
                            syncStatus = syncStatus,
                            progressMap = progressMap,
                            m3uRepository = app.m3uRepository,
                            queueHolder = app.playbackQueueHolder,
                            onRefresh = {
                                if (activeSource == DataSource.LOCAL_LIBRARY) {
                                    app.lanSyncManager.syncNow()
                                } else {
                                    app.m3uRepository.clearCache()
                                    viewModel.fetchMovies()
                                }
                            },
                            onMovieClick = { movie, queue ->
                                app.playbackQueueHolder.setQueue(queue)
                                navController.navigate(
                                    PlayerRoute(
                                        encodedUrl = encodeRouteUrl(movie.url),
                                        title = movie.title,
                                        isLive = PlaylistBrowser.isMovieLive(movie)
                                    )
                                )
                            },
                            onSearchClick = {
                                app.playbackQueueHolder.consumeLastPlayedUrl()
                                navController.navigate(SearchRoute)
                            },
                            onSettingsClick = {
                                navController.navigate(SettingsRoute)
                            }
                        )
                    }
                    composable<SearchRoute> {
                        val feedMovies = (uiState as? UIState.Success)?.movies.orEmpty()
                        SearchScreen(
                            feedMovies = feedMovies,
                            m3uRepository = app.m3uRepository,
                            queueHolder = app.playbackQueueHolder,
                            progressMap = progressMap,
                            onMovieClick = { movie, queue ->
                                app.playbackQueueHolder.setQueue(queue)
                                navController.navigate(
                                    PlayerRoute(
                                        encodedUrl = encodeRouteUrl(movie.url),
                                        title = movie.title,
                                        isLive = PlaylistBrowser.isMovieLive(movie)
                                    )
                                )
                            },
                            onBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            settingsManager = app.settingsManager,
                            localLibraryStore = app.localLibraryStore,
                            lanSyncManager = app.lanSyncManager,
                            movieRepository = app.movieRepository,
                            onBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                    composable<PlayerRoute> { backStackEntry ->
                        val route = backStackEntry.toRoute<PlayerRoute>()
                        PlayerScreen(
                            videoUrl = decodeRouteUrl(route.encodedUrl),
                            videoTitle = route.title,
                            isLiveHint = route.isLive,
                            queueHolder = app.playbackQueueHolder,
                            progressStore = app.playbackProgressStore,
                            persistenceScope = app.applicationScope,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as CloudVideoPlayerApp).lanSyncManager.start()
    }

    override fun onStop() {
        super.onStop()
        (application as CloudVideoPlayerApp).lanSyncManager.stop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent, application as CloudVideoPlayerApp)
    }

    private fun handleDeepLink(intent: Intent?, app: CloudVideoPlayerApp) {
        val data = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        if (data.scheme != "cloudvideoplayer" || data.host != "set-url") return

        val feedUrl = data.getQueryParameter("url")?.trim().orEmpty()
        if (!UrlValidator.isValidHttpUrl(feedUrl)) {
            Toast.makeText(this, getString(R.string.settings_url_invalid), Toast.LENGTH_LONG).show()
            return
        }

        lifecycleScope.launch {
            app.settingsManager.saveDataSource(DataSource.CLOUD_URL)
            app.settingsManager.saveConfigUrl(feedUrl)
            Toast.makeText(this@MainActivity, getString(R.string.settings_qr_received), Toast.LENGTH_SHORT).show()
        }
    }
}
