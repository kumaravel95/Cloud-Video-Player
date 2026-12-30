package me.kumaravel.cloudvideoplayer.ui.screens

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.kumaravel.cloudvideoplayer.R
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.data.repository.M3uRepository
import me.kumaravel.cloudvideoplayer.ui.components.AppIconButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv
import me.kumaravel.cloudvideoplayer.util.GlobalSearchEngine
import me.kumaravel.cloudvideoplayer.util.PlaybackProgress
import me.kumaravel.cloudvideoplayer.util.PlaybackProgressPolicy
import me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder
import me.kumaravel.cloudvideoplayer.util.PlaylistBrowser
import me.kumaravel.cloudvideoplayer.util.SearchOutcome
import me.kumaravel.cloudvideoplayer.util.SearchableItem
import me.kumaravel.cloudvideoplayer.util.StreamMimeType

@Composable
fun SearchScreen(
    feedMovies: List<Movie>,
    m3uRepository: M3uRepository,
    queueHolder: PlaybackQueueHolder,
    progressMap: Map<String, PlaybackProgress>,
    allowLocalM3u: Boolean = false,
    onMovieClick: (Movie, List<Movie>) -> Unit,
    onBack: () -> Unit
) {
    val isTv = LocalIsTv.current
    var query by rememberSaveable { mutableStateOf("") }
    var indexedItems by remember { mutableStateOf<List<SearchableItem>>(emptyList()) }
    var loadedPlaylists by remember { mutableIntStateOf(0) }
    var totalPlaylists by remember { mutableIntStateOf(0) }
    var isIndexing by remember { mutableStateOf(true) }
    var searchOutcome by remember { mutableStateOf(SearchOutcome(emptyList(), 0)) }
    var didHandleInitialFocus by remember { mutableStateOf(false) }

    val inputFocusRequester = remember { FocusRequester() }
    val firstResultFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    // Index direct items immediately, then append channels from every external .m3u playlist.
    LaunchedEffect(feedMovies, allowLocalM3u) {
        val directItems = feedMovies
            .filter { !StreamMimeType.isM3uPlaylistUrl(it.url) }
            .map { SearchableItem(movie = it, sourceLabel = it.playlist) }
        val m3uEntries = feedMovies.filter { StreamMimeType.isM3uPlaylistUrl(it.url) }

        indexedItems = directItems
        loadedPlaylists = 0
        totalPlaylists = m3uEntries.size
        isIndexing = m3uEntries.isNotEmpty()

        if (m3uEntries.isNotEmpty()) {
            val combined = directItems.toMutableList()
            for (playlistEntry in m3uEntries) {
                val fetched = runCatching {
                    m3uRepository.fetchPlaylist(
                        url = playlistEntry.url,
                        allowLocal = allowLocalM3u
                    )
                }.getOrDefault(emptyList())

                combined.addAll(
                    fetched.map { channel ->
                        SearchableItem(
                            movie = channel,
                            sourceLabel = playlistEntry.title,
                            isLive = PlaylistBrowser.isMovieLive(channel)
                        )
                    }
                )
                loadedPlaylists++
                indexedItems = combined.toList()
            }
            isIndexing = false
        }
    }

    // Run debounced search off the main thread so 11,000+ channels remain smooth.
    LaunchedEffect(query, indexedItems) {
        if (query.isBlank()) {
            searchOutcome = SearchOutcome(emptyList(), 0)
            return@LaunchedEffect
        }
        delay(120L)
        searchOutcome = withContext(Dispatchers.Default) {
            GlobalSearchEngine.search(indexedItems, query)
        }
    }

    val resultRequesters = remember(searchOutcome.matches) {
        List(searchOutcome.matches.size) { index ->
            if (index == 0) firstResultFocusRequester else FocusRequester()
        }
    }

    // Restore focus to last played result when coming back from PlayerScreen, else focus search input.
    LaunchedEffect(searchOutcome.matches.size) {
        if (didHandleInitialFocus) return@LaunchedEffect
        val returnUrl = queueHolder.peekLastPlayedUrl()
        if (returnUrl != null && searchOutcome.matches.isNotEmpty()) {
            val matchIdx = searchOutcome.matches.indexOfFirst { it.movie.url == returnUrl }
            if (matchIdx >= 0) {
                queueHolder.consumeLastPlayedUrl()
                didHandleInitialFocus = true
                listState.scrollToItem(matchIdx)
                repeat(3) {
                    withFrameNanos { }
                    if (runCatching { resultRequesters[matchIdx].requestFocus() }.isSuccess) {
                        return@LaunchedEffect
                    }
                }
            }
        } else if (returnUrl == null) {
            didHandleInitialFocus = true
            withFrameNanos { }
            runCatching { inputFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    text = stringResource(R.string.search_title),
                    style = if (isTv) {
                        androidx.tv.material3.MaterialTheme.typography.headlineLarge
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.width(12.dp))
                val statusLabel = if (isIndexing) {
                    stringResource(R.string.search_indexing, loadedPlaylists, totalPlaylists)
                } else {
                    "${indexedItems.size} items indexed"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    AppText(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AppOutlinedButton(onClick = onBack) {
                AppText(text = stringResource(R.string.action_back))
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Search input
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(inputFocusRequester)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                        keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
                        searchOutcome.matches.isNotEmpty()
                    ) {
                        runCatching { firstResultFocusRequester.requestFocus() }
                        true
                    } else {
                        false
                    }
                },
            placeholder = { Text(text = stringResource(R.string.search_placeholder)) },
            leadingIcon = {
                androidx.compose.material3.Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.search_clear),
                        onClick = {
                            query = ""
                            runCatching { inputFocusRequester.requestFocus() }
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (searchOutcome.matches.isNotEmpty()) {
                        runCatching { firstResultFocusRequester.requestFocus() }
                    }
                }
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (query.isNotBlank() && searchOutcome.totalMatchCount > 0) {
            val summary = if (searchOutcome.totalMatchCount > searchOutcome.matches.size) {
                "Showing top ${searchOutcome.matches.size} of ${searchOutcome.totalMatchCount} matches — keep typing to narrow down"
            } else {
                "${searchOutcome.totalMatchCount} match${if (searchOutcome.totalMatchCount == 1) "" else "es"}"
            }
            AppText(
                text = summary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Body
        when {
            query.isBlank() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isIndexing) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        AppText(
                            text = stringResource(R.string.search_empty_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            searchOutcome.matches.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isIndexing) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            AppText(
                                text = "Still loading playlists…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            AppText(
                                text = stringResource(R.string.search_no_results, query.trim()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            else -> {
                val matchedMovies = remember(searchOutcome.matches) {
                    searchOutcome.matches.map { it.movie }
                }
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = searchOutcome.matches,
                        key = { idx, item -> "$idx:${item.movie.url}" }
                    ) { idx, item ->
                        SearchResultRow(
                            index = idx,
                            item = item,
                            progress = progressMap[item.movie.url],
                            modifier = Modifier
                                .focusRequester(resultRequesters[idx])
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                                        idx == 0
                                    ) {
                                        runCatching { inputFocusRequester.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                },
                            onClick = { onMovieClick(item.movie, matchedMovies) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    index: Int,
    item: SearchableItem,
    progress: PlaybackProgress?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    var imageFailed by remember(item.movie.poster) { mutableStateOf(false) }
    val resumeMs = if (!item.isLive && progress != null) {
        PlaybackProgressPolicy.computeResumePositionMs(progress.positionMs, progress.durationMs)
    } else {
        0L
    }
    val fraction = if (resumeMs > 0L && progress != null) {
        PlaybackProgressPolicy.progressFraction(progress)
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) Color(0xFF262B36) else Color(0xFF1A1D24))
            .border(
                width = if (isFocused) 2.5.dp else 0.dp,
                color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .focusable()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AppText(
                text = (index + 1).toString(),
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.End,
                modifier = Modifier.width(28.dp)
            )

            Box(
                modifier = Modifier
                    .width(88.dp)
                    .height(50.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!item.movie.poster.isNullOrBlank() && !imageFailed) {
                    AsyncImage(
                        model = item.movie.poster,
                        contentDescription = item.movie.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true }
                    )
                } else {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppText(
                    text = item.movie.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (item.isLive) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFFE50914))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            AppText(
                                text = stringResource(R.string.badge_live),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (resumeMs > 0L) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            AppText(
                                text = "${stringResource(R.string.badge_resume)} · ${PlaybackProgressPolicy.formatTimestamp(resumeMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    val sourceMeta = listOfNotNull(
                        item.sourceLabel?.takeIf { it.isNotBlank() },
                        item.movie.playlist?.takeIf { it.isNotBlank() && it != item.sourceLabel }
                    ).joinToString("  ›  ")

                    if (sourceMeta.isNotEmpty()) {
                        AppText(
                            text = sourceMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}
