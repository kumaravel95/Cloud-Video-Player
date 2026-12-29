package me.kumaravel.cloudvideoplayer.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import me.kumaravel.cloudvideoplayer.R
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.ui.GridDirection
import me.kumaravel.cloudvideoplayer.ui.GridNavTarget
import me.kumaravel.cloudvideoplayer.ui.UIState
import me.kumaravel.cloudvideoplayer.ui.components.AppButton
import me.kumaravel.cloudvideoplayer.ui.components.AppIconButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.resolveGridTarget
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv

@Composable
fun HomeScreen(
    uiState: UIState,
    onRefresh: () -> Unit,
    onSettingsClick: () -> Unit,
    onMovieClick: (Movie) -> Unit
) {
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val refreshFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var focusedMovieIndex by remember { mutableIntStateOf(0) }

    val movies = (uiState as? UIState.Success)?.movies.orEmpty()
    val hasMovies = movies.isNotEmpty()
    val itemFocusRequesters = remember(movies) {
        List(movies.size) { FocusRequester() }
    }

    fun focusMovieAt(index: Int) {
        if (index !in movies.indices) return
        val isVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (isVisible) {
            runCatching { itemFocusRequesters[index].requestFocus() }
        } else {
            scope.launch {
                gridState.scrollToItem(index)
                withFrameNanos { }
                runCatching { itemFocusRequesters[index].requestFocus() }
            }
        }
    }

    // Focus the first movie when available; otherwise focus Refresh by default.
    LaunchedEffect(uiState) {
        withFrameNanos { }
        if (hasMovies) {
            focusMovieAt(0)
        } else {
            runCatching { refreshFocusRequester.requestFocus() }
        }
    }

    val focusedMovie = if (hasMovies) {
        movies.getOrNull(focusedMovieIndex.coerceIn(0, movies.lastIndex))
    } else {
        null
    }

    val topBarKeyModifier = { isRefresh: Boolean ->
        Modifier.onPreviewKeyEvent { keyEvent ->
            if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                return@onPreviewKeyEvent false
            }
            when (keyEvent.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (hasMovies) {
                        focusMovieAt(movies.lastIndex)
                        true
                    } else {
                        false
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (hasMovies) {
                        focusMovieAt(0)
                        true
                    } else {
                        false
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val target = if (isRefresh) settingsFocusRequester else refreshFocusRequester
                    runCatching { target.requestFocus() }
                    true
                }
                else -> false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    text = stringResource(R.string.app_name),
                    style = if (isTv) {
                        androidx.tv.material3.MaterialTheme.typography.headlineLarge
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .focusRequester(refreshFocusRequester)
                            .then(topBarKeyModifier(true))
                    ) {
                        AppText(text = stringResource(R.string.action_refresh))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AppIconButton(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        onClick = onSettingsClick,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .focusRequester(settingsFocusRequester)
                            .then(topBarKeyModifier(false))
                    )
                }
            }

            val description = focusedMovie?.description?.takeIf { it.isNotBlank() }
            if (isTv && description != null) {
                Spacer(modifier = Modifier.height(8.dp))
                AppText(
                    text = description,
                    style = androidx.tv.material3.MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (uiState) {
                is UIState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(12.dp))
                            AppText(
                                text = stringResource(R.string.state_loading),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }

                is UIState.NeedsConfig -> {
                    EmptyOrErrorState(
                        message = stringResource(R.string.state_needs_config),
                        isError = false,
                        onOpenSettings = onSettingsClick
                    )
                }

                is UIState.Success -> {
                    MovieGrid(
                        movies = uiState.movies,
                        gridState = gridState,
                        itemFocusRequesters = itemFocusRequesters,
                        onFocusMovieAt = ::focusMovieAt,
                        onFocusTopBar = { runCatching { refreshFocusRequester.requestFocus() } },
                        onMovieFocused = { focusedMovieIndex = it },
                        onMovieClick = onMovieClick
                    )
                }

                is UIState.Empty -> {
                    EmptyOrErrorState(
                        message = stringResource(R.string.state_empty),
                        isError = false,
                        onOpenSettings = onSettingsClick
                    )
                }

                is UIState.Error -> {
                    EmptyOrErrorState(
                        message = stringResource(R.string.state_error_prefix, uiState.message),
                        isError = true,
                        onOpenSettings = onSettingsClick
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyOrErrorState(
    message: String,
    isError: Boolean,
    onOpenSettings: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            AppText(
                text = message,
                color = if (isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(16.dp))
            AppOutlinedButton(onClick = onOpenSettings) {
                AppText(text = stringResource(R.string.action_open_settings))
            }
        }
    }
}

@Composable
private fun MovieGrid(
    movies: List<Movie>,
    gridState: LazyGridState,
    itemFocusRequesters: List<FocusRequester>,
    onFocusMovieAt: (Int) -> Unit,
    onFocusTopBar: () -> Unit,
    onMovieFocused: (Int) -> Unit,
    onMovieClick: (Movie) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columnCount = (maxWidth / 210.dp).toInt().coerceIn(2, 4)

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(columnCount),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(
                items = movies,
                key = { index, movie -> "$index:${movie.url}" }
            ) { index, movie ->
                MovieCard(
                    movie = movie,
                    modifier = Modifier
                        .focusRequester(itemFocusRequesters[index])
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                onMovieFocused(index)
                            }
                        }
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                                return@onPreviewKeyEvent false
                            }

                            when (keyEvent.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> {
                                    onFocusTopBar()
                                    true
                                }

                                else -> {
                                    val direction = when (keyEvent.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> GridDirection.RIGHT
                                        KeyEvent.KEYCODE_DPAD_LEFT -> GridDirection.LEFT
                                        KeyEvent.KEYCODE_DPAD_UP -> GridDirection.UP
                                        KeyEvent.KEYCODE_DPAD_DOWN -> GridDirection.DOWN
                                        else -> null
                                    } ?: return@onPreviewKeyEvent false

                                    val target = resolveGridTarget(
                                        currentIndex = index,
                                        itemCount = movies.size,
                                        columnCount = columnCount,
                                        direction = direction
                                    ) ?: return@onPreviewKeyEvent false

                                    when (target) {
                                        GridNavTarget.TopBar -> onFocusTopBar()
                                        is GridNavTarget.Item -> {
                                            if (target.index != index) {
                                                onFocusMovieAt(target.index)
                                            }
                                        }
                                    }
                                    true
                                }
                            }
                        },
                    onClick = { onMovieClick(movie) }
                )
            }
        }
    }
}

@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun MovieCard(
    movie: Movie,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    if (LocalIsTv.current) {
        androidx.tv.material3.Card(
            onClick = onClick,
            modifier = modifier
                .aspectRatio(16f / 9f)
                .fillMaxWidth(),
            shape = androidx.tv.material3.CardDefaults.shape(shape = shape),
            border = androidx.tv.material3.CardDefaults.border(
                focusedBorder = androidx.tv.material3.Border(
                    border = BorderStroke(3.dp, MaterialTheme.colorScheme.primary),
                    shape = shape
                )
            ),
            scale = androidx.tv.material3.CardDefaults.scale(focusedScale = 1.06f)
        ) {
            MovieCardContent(movie = movie)
        }
    } else {
        androidx.compose.material3.Card(
            onClick = onClick,
            modifier = modifier
                .aspectRatio(16f / 9f)
                .fillMaxWidth(),
            shape = shape
        ) {
            MovieCardContent(movie = movie)
        }
    }
}

@Composable
private fun MovieCardContent(movie: Movie) {
    var imageLoadFailed by remember(movie.poster) { mutableStateOf(false) }
    val showPoster = !movie.poster.isNullOrBlank() && !imageLoadFailed

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (showPoster) {
            AsyncImage(
                model = movie.poster,
                contentDescription = movie.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { imageLoadFailed = true }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                        )
                    )
                    .padding(8.dp)
            ) {
                AppText(
                    text = movie.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                AppText(
                    text = movie.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
