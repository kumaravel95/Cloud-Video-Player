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
import me.kumaravel.cloudvideoplayer.ui.screens.HomeScreen
import me.kumaravel.cloudvideoplayer.ui.screens.PlayerScreen
import me.kumaravel.cloudvideoplayer.ui.screens.SettingsScreen
import me.kumaravel.cloudvideoplayer.ui.theme.CloudVideoPlayerTheme
import me.kumaravel.cloudvideoplayer.util.UrlValidator

@Serializable
private data object HomeRoute

@Serializable
private data object SettingsRoute

@Serializable
private data class PlayerRoute(val encodedUrl: String)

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

                NavHost(navController = navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        HomeScreen(
                            uiState = uiState,
                            onRefresh = { viewModel.fetchMovies() },
                            onMovieClick = { movie ->
                                navController.navigate(PlayerRoute(encodeRouteUrl(movie.url)))
                            },
                            onSettingsClick = {
                                navController.navigate(SettingsRoute)
                            }
                        )
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            settingsManager = app.settingsManager,
                            onBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                    composable<PlayerRoute> { backStackEntry ->
                        val route = backStackEntry.toRoute<PlayerRoute>()
                        PlayerScreen(
                            videoUrl = decodeRouteUrl(route.encodedUrl),
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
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
            app.settingsManager.saveConfigUrl(feedUrl)
            Toast.makeText(this@MainActivity, getString(R.string.settings_qr_received), Toast.LENGTH_SHORT).show()
        }
    }
}
