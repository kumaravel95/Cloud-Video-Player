package me.kumaravel.cloudvideoplayer.ui.screens

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as lazyListItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import me.kumaravel.cloudvideoplayer.data.repository.M3uRepository
import me.kumaravel.cloudvideoplayer.ui.GridDirection
import me.kumaravel.cloudvideoplayer.ui.GridNavTarget
import me.kumaravel.cloudvideoplayer.ui.UIState
import me.kumaravel.cloudvideoplayer.ui.components.AppButton
import me.kumaravel.cloudvideoplayer.ui.components.AppIconButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.resolveGridTarget
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv
import me.kumaravel.cloudvideoplayer.util.CatalogEntry
import me.kumaravel.cloudvideoplayer.util.DataSource
import me.kumaravel.cloudvideoplayer.util.PlaybackProgress
import me.kumaravel.cloudvideoplayer.util.PlaybackProgressPolicy
import me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder
import me.kumaravel.cloudvideoplayer.util.PlaylistBrowser
import me.kumaravel.cloudvideoplayer.util.SyncStatus

private sealed class M3uLoadState {
    data object Loading : M3uLoadState()
    data class Loaded(val channels: List<Movie>) : M3uLoadState()
    data class Error(val message: String) : M3uLoadState()
}

@Composable
fun HomeScreen(
    uiState: UIState,
    activeSource: DataSource = DataSource.CLOUD_URL,
    peerCount: Int = 0,
    syncStatus: SyncStatus = SyncStatus.Idle,
    progressMap: Map<String, PlaybackProgress> = emptyMap(),
    m3uRepository: M3uRepository? = null,
    queueHolder: PlaybackQueueHolder? = null,
    onRefresh: () -> Unit,
    onSearchClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    onMovieClick: (Movie, List<Movie>) -> Unit
) {
    val isTv = LocalIsTv.current
    val scope = rememberCoroutineScope()
    val refreshFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var focusedRootIndex by remember { mutableIntStateOf(0) }

    // Opened playlist state: either an external .m3u playlist or a nested folder playlist
    var activeFolderPathRaw by rememberSaveable { mutableStateOf("") }
    var activeM3uUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var activeM3uTitle by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var m3uReloadToken by remember { mutableIntStateOf(0) }
    var m3uLoadState by remember { mutableStateOf<M3uLoadState>(M3uLoadState.Loading) }

    val activeFolderPath = remember(activeFolderPathRaw) { PlaylistBrowser.parsePath(activeFolderPathRaw) }
    val isInsideM3u = activeM3uUrl != null
    val isInsidePlaylist = isInsideM3u || activeFolderPath.isNotEmpty()

    LaunchedEffect(activeM3uUrl, m3uReloadToken, activeSource) {
        val url = activeM3uUrl ?: return@LaunchedEffect
        val repo = m3uRepository
        if (repo == null) {
            m3uLoadState = M3uLoadState.Error("Playlist loader unavailable.")
            return@LaunchedEffect
        }
        m3uLoadState = M3uLoadState.Loading
        try {
            val channels = repo.fetchPlaylist(
                url = url,
                forceRefresh = m3uReloadToken > 0,
                allowLocal = activeSource == DataSource.LOCAL_LIBRARY
            )
            m3uLoadState = M3uLoadState.Loaded(channels)
        } catch (e: Exception) {
            m3uLoadState = M3uLoadState.Error(e.message?.takeIf { it.isNotBlank() } ?: "Could not load playlist.")
        }
    }

    val rawMovies = (uiState as? UIState.Success)?.movies.orEmpty()
    val rootEntries = remember(rawMovies, progressMap) {
        PlaylistBrowser.entriesAt(rawMovies, emptyList(), progressMap)
    }
    val rootPlayableQueue = remember(rootEntries) {
        rootEntries.filterIsInstance<CatalogEntry.VideoItem>().map { it.movie }
    }
    val rootFocusRequesters = remember(rootEntries) {
        List(rootEntries.size) { FocusRequester() }
    }

    // Items backing the split-panel playlist view
    val playlistSourceMovies = remember(activeM3uUrl, m3uLoadState, rawMovies, activeFolderPath) {
        if (activeM3uUrl != null) {
            (m3uLoadState as? M3uLoadState.Loaded)?.channels.orEmpty()
        } else {
            rawMovies
        }
    }
    val playlistBasePath = if (isInsideM3u) emptyList() else activeFolderPath
    val playlistCategories = remember(playlistSourceMovies, playlistBasePath, isInsidePlaylist) {
        if (isInsidePlaylist) PlaylistBrowser.categoriesUnder(playlistSourceMovies, playlistBasePath) else emptyList()
    }
    val effectiveCategory = remember(playlistCategories, selectedCategory) {
        if (playlistCategories.any { it.name.equals(selectedCategory, ignoreCase = true) }) {
            selectedCategory
        } else {
            "All"
        }
    }
    val playlistItems = remember(playlistSourceMovies, playlistBasePath, effectiveCategory, isInsidePlaylist) {
        if (isInsidePlaylist) {
            PlaylistBrowser.playableItemsUnder(playlistSourceMovies, playlistBasePath, effectiveCategory)
        } else {
            emptyList()
        }
    }

    val firstChannelFocusRequester = remember { FocusRequester() }
    val lastChannelFocusRequester = remember { FocusRequester() }

    val exitPlaylist: () -> Unit = {
        activeM3uUrl = null
        activeM3uTitle = ""
        activeFolderPathRaw = ""
        selectedCategory = "All"
        m3uReloadToken = 0
    }

    BackHandler(enabled = isInsidePlaylist) {
        exitPlaylist()
    }

    fun focusRootAt(index: Int) {
        if (index !in rootEntries.indices) return
        val isVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (isVisible) {
            runCatching { rootFocusRequesters[index].requestFocus() }
        } else {
            scope.launch {
                gridState.scrollToItem(index)
                withFrameNanos { }
                runCatching { rootFocusRequesters[index].requestFocus() }
            }
        }
    }

    // Focus first item (or last played movie when returning from Player) on root.
    LaunchedEffect(uiState, rootEntries.size, isInsidePlaylist) {
        if (isInsidePlaylist) return@LaunchedEffect
        withFrameNanos { }
        if (rootEntries.isNotEmpty()) {
            val returnUrl = queueHolder?.peekLastPlayedUrl()
            val matchIndex = if (returnUrl != null) {
                rootEntries.indexOfFirst { it is CatalogEntry.VideoItem && it.movie.url == returnUrl }
            } else {
                -1
            }
            if (matchIndex >= 0) {
                queueHolder?.consumeLastPlayedUrl()
                focusedRootIndex = matchIndex
                focusRootAt(matchIndex)
            } else {
                focusedRootIndex = 0
                focusRootAt(0)
            }
        } else {
            runCatching { refreshFocusRequester.requestFocus() }
        }
    }

    val focusedRootEntry = if (!isInsidePlaylist && rootEntries.isNotEmpty()) {
        rootEntries.getOrNull(focusedRootIndex.coerceIn(0, rootEntries.lastIndex))
    } else {
        null
    }

    val topBarKeyModifier = { slot: Int ->
        Modifier.onPreviewKeyEvent { keyEvent ->
            if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                return@onPreviewKeyEvent false
            }
            when (keyEvent.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (isInsidePlaylist && playlistItems.isNotEmpty()) {
                        runCatching { lastChannelFocusRequester.requestFocus() }
                        true
                    } else if (!isInsidePlaylist && rootEntries.isNotEmpty()) {
                        focusRootAt(rootEntries.lastIndex)
                        true
                    } else {
                        false
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (isInsidePlaylist && playlistItems.isNotEmpty()) {
                        runCatching { firstChannelFocusRequester.requestFocus() }
                        true
                    } else if (!isInsidePlaylist && rootEntries.isNotEmpty()) {
                        focusRootAt(0)
                        true
                    } else {
                        false
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val target = when (slot) {
                        0 -> searchFocusRequester
                        1 -> settingsFocusRequester
                        else -> refreshFocusRequester
                    }
                    runCatching { target.requestFocus() }
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val target = when (slot) {
                        0 -> settingsFocusRequester
                        1 -> refreshFocusRequester
                        else -> searchFocusRequester
                    }
                    runCatching { target.requestFocus() }
                    true
                }
                else -> false
            }
        }
    }

    val playlistTitle = if (isInsideM3u) {
        activeM3uTitle.ifBlank { "Playlist" }
    } else {
        PlaylistBrowser.formatBreadcrumb(activeFolderPath)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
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
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeSource == DataSource.LOCAL_LIBRARY && !isInsidePlaylist) {
                        Spacer(modifier = Modifier.width(12.dp))
                        val statusText = when {
                            syncStatus is SyncStatus.Syncing -> "Syncing…"
                            peerCount > 0 -> "$peerCount peer${if (peerCount == 1) "" else "s"}"
                            else -> "No peers"
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            AppText(
                                text = "${stringResource(R.string.source_badge_local)} · $statusText",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (peerCount > 0) Color(0xFF6EE7B7) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isInsidePlaylist) {
                        AppOutlinedButton(onClick = exitPlaylist) {
                            AppText(text = stringResource(R.string.action_back))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    AppButton(
                        onClick = {
                            if (isInsideM3u) {
                                m3uReloadToken++
                            } else {
                                onRefresh()
                            }
                        },
                        modifier = Modifier
                            .focusRequester(refreshFocusRequester)
                            .then(topBarKeyModifier(0))
                    ) {
                        AppText(
                            text = if (!isInsideM3u && activeSource == DataSource.LOCAL_LIBRARY) {
                                stringResource(R.string.action_sync_now)
                            } else {
                                stringResource(R.string.action_refresh)
                            }
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AppIconButton(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.action_search),
                        onClick = onSearchClick,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .focusRequester(searchFocusRequester)
                            .then(topBarKeyModifier(1))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    AppIconButton(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        onClick = onSettingsClick,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .focusRequester(settingsFocusRequester)
                            .then(topBarKeyModifier(2))
                    )
                }
            }

            if (isInsidePlaylist) {
                Spacer(modifier = Modifier.height(6.dp))
                AppText(
                    text = "Home  ›  $playlistTitle  ›  $effectiveCategory  (${playlistItems.size})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                val infoLine = when (focusedRootEntry) {
                    is CatalogEntry.PlaylistFolder -> buildList {
                        if (focusedRootEntry.childPlaylistNames.isNotEmpty()) {
                            add("Contains: ${focusedRootEntry.childPlaylistNames.joinToString(", ")}")
                        }
                        val countLabel = if (focusedRootEntry.isAllLive) {
                            "${focusedRootEntry.totalVideoCount} live channel${if (focusedRootEntry.totalVideoCount == 1) "" else "s"}"
                        } else if (focusedRootEntry.liveCount > 0) {
                            "${focusedRootEntry.totalVideoCount} items (${focusedRootEntry.liveCount} live)"
                        } else {
                            "${focusedRootEntry.totalVideoCount} video${if (focusedRootEntry.totalVideoCount == 1) "" else "s"}"
                        }
                        add(countLabel)
                    }.joinToString("  ·  ")

                    is CatalogEntry.ExternalPlaylist -> buildList {
                        add("M3U Channel Playlist — press OK to browse channels")
                        focusedRootEntry.movie.description?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString("  ·  ")

                    is CatalogEntry.VideoItem -> buildList {
                        if (focusedRootEntry.isLive) {
                            add("LIVE Stream")
                        } else {
                            val p = progressMap[focusedRootEntry.movie.url]
                            val resumeMs = p?.let {
                                PlaybackProgressPolicy.computeResumePositionMs(it.positionMs, it.durationMs)
                            } ?: 0L
                            if (resumeMs > 0L) {
                                add(
                                    stringResource(
                                        R.string.resume_from,
                                        PlaybackProgressPolicy.formatTimestamp(resumeMs)
                                    )
                                )
                            }
                        }
                        focusedRootEntry.movie.description?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString("  ·  ")

                    null -> ""
                }

                if (isTv && infoLine.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    AppText(
                        text = infoLine,
                        style = androidx.tv.material3.MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (isInsidePlaylist) {
                if (isInsideM3u) {
                    when (val state = m3uLoadState) {
                        M3uLoadState.Loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    AppText(
                                        text = "Loading channels…",
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                        }
                        is M3uLoadState.Error -> {
                            EmptyOrErrorState(
                                message = stringResource(R.string.state_error_prefix, state.message),
                                isError = true,
                                actionLabel = stringResource(R.string.action_back),
                                onAction = exitPlaylist
                            )
                        }
                        is M3uLoadState.Loaded -> {
                            if (playlistItems.isEmpty() && playlistCategories.size <= 1) {
                                EmptyOrErrorState(
                                    message = "No channels found in this M3U playlist.",
                                    isError = false,
                                    actionLabel = stringResource(R.string.action_back),
                                    onAction = exitPlaylist
                                )
                            } else {
                                PlaylistSplitView(
                                    categories = playlistCategories,
                                    selectedCategory = effectiveCategory,
                                    items = playlistItems,
                                    progressMap = progressMap,
                                    queueHolder = queueHolder,
                                    firstChannelFocusRequester = firstChannelFocusRequester,
                                    lastChannelFocusRequester = lastChannelFocusRequester,
                                    onCategorySelected = { selectedCategory = it },
                                    onMoveToTopBar = { runCatching { refreshFocusRequester.requestFocus() } },
                                    onItemClick = { movie -> onMovieClick(movie, playlistItems) }
                                )
                            }
                        }
                    }
                } else {
                    PlaylistSplitView(
                        categories = playlistCategories,
                        selectedCategory = effectiveCategory,
                        items = playlistItems,
                        progressMap = progressMap,
                        queueHolder = queueHolder,
                        firstChannelFocusRequester = firstChannelFocusRequester,
                        lastChannelFocusRequester = lastChannelFocusRequester,
                        onCategorySelected = { selectedCategory = it },
                        onMoveToTopBar = { runCatching { refreshFocusRequester.requestFocus() } },
                        onItemClick = { movie -> onMovieClick(movie, playlistItems) }
                    )
                }
            } else {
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
                            actionLabel = stringResource(R.string.action_open_settings),
                            onAction = onSettingsClick
                        )
                    }

                    is UIState.Success -> {
                        CatalogGrid(
                            entries = rootEntries,
                            progressMap = progressMap,
                            gridState = gridState,
                            itemFocusRequesters = rootFocusRequesters,
                            onFocusItemAt = ::focusRootAt,
                            onFocusTopBar = { runCatching { refreshFocusRequester.requestFocus() } },
                            onItemFocused = { focusedRootIndex = it },
                            onEntryClick = { entry ->
                                when (entry) {
                                    is CatalogEntry.PlaylistFolder -> {
                                        selectedCategory = "All"
                                        activeFolderPathRaw = entry.path.joinToString("/")
                                    }
                                    is CatalogEntry.ExternalPlaylist -> {
                                        selectedCategory = "All"
                                        activeM3uTitle = entry.movie.title
                                        m3uReloadToken = 0
                                        activeM3uUrl = entry.movie.url
                                    }
                                    is CatalogEntry.VideoItem -> {
                                        onMovieClick(entry.movie, rootPlayableQueue)
                                    }
                                }
                            }
                        )
                    }

                    is UIState.Empty -> {
                        EmptyOrErrorState(
                            message = if (activeSource == DataSource.LOCAL_LIBRARY) {
                                stringResource(R.string.state_empty_local)
                            } else {
                                stringResource(R.string.state_empty)
                            },
                            isError = false,
                            actionLabel = stringResource(R.string.action_open_settings),
                            onAction = onSettingsClick
                        )
                    }

                    is UIState.Error -> {
                        EmptyOrErrorState(
                            message = stringResource(R.string.state_error_prefix, uiState.message),
                            isError = true,
                            actionLabel = stringResource(R.string.action_open_settings),
                            onAction = onSettingsClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistSplitView(
    categories: List<PlaylistBrowser.CategorySummary>,
    selectedCategory: String,
    items: List<Movie>,
    progressMap: Map<String, PlaybackProgress>,
    queueHolder: PlaybackQueueHolder?,
    firstChannelFocusRequester: FocusRequester,
    lastChannelFocusRequester: FocusRequester,
    onCategorySelected: (String) -> Unit,
    onMoveToTopBar: () -> Unit,
    onItemClick: (Movie) -> Unit
) {
    val categoryListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val categoryRequesters = remember(categories) {
        List(categories.size) { FocusRequester() }
    }
    val channelRequesters = remember(items) {
        List(items.size) { index ->
            when {
                items.size == 1 -> firstChannelFocusRequester
                index == 0 -> firstChannelFocusRequester
                index == items.lastIndex -> lastChannelFocusRequester
                else -> FocusRequester()
            }
        }
    }

    var didHandleInitialFocus by remember { mutableStateOf(false) }

    LaunchedEffect(categories.isNotEmpty(), items.size) {
        if (didHandleInitialFocus || categories.isEmpty()) return@LaunchedEffect
        val returnUrl = queueHolder?.peekLastPlayedUrl()
        val matchIdx = if (returnUrl != null) {
            items.indexOfFirst { it.url == returnUrl }
        } else {
            -1
        }
        val selectedCatIdx = categories.indexOfFirst { it.name.equals(selectedCategory, ignoreCase = true) }
            .coerceAtLeast(0)

        if (matchIdx >= 0) {
            queueHolder?.consumeLastPlayedUrl()
            didHandleInitialFocus = true
            // Keep selected sub-list visible in the left panel too.
            categoryListState.scrollToItem(selectedCatIdx)
            channelListState.scrollToItem(matchIdx)
            repeat(3) {
                withFrameNanos { }
                if (runCatching { channelRequesters[matchIdx].requestFocus() }.isSuccess) {
                    return@LaunchedEffect
                }
            }
        } else {
            didHandleInitialFocus = true
            categoryListState.scrollToItem(selectedCatIdx)
            withFrameNanos { }
            runCatching { categoryRequesters[selectedCatIdx].requestFocus() }
        }
    }

    fun focusSelectedCategory() {
        val idx = categories.indexOfFirst { it.name.equals(selectedCategory, ignoreCase = true) }
            .coerceAtLeast(0)
        if (idx !in categories.indices) return
        val visible = categoryListState.layoutInfo.visibleItemsInfo.any { it.index == idx }
        if (visible) {
            runCatching { categoryRequesters[idx].requestFocus() }
        } else {
            scope.launch {
                categoryListState.scrollToItem(idx)
                withFrameNanos { }
                runCatching { categoryRequesters[idx].requestFocus() }
            }
        }
    }

    fun focusChannel(index: Int) {
        if (index !in items.indices) return
        val visible = channelListState.layoutInfo.visibleItemsInfo.any { it.index == index }
        if (visible) {
            runCatching { channelRequesters[index].requestFocus() }
        } else {
            scope.launch {
                channelListState.scrollToItem(index)
                withFrameNanos { }
                runCatching { channelRequesters[index].requestFocus() }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useSplitLayout = maxWidth >= 640.dp

        if (useSplitLayout) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // LEFT SIDE PANEL: Sub-lists / Categories
                Column(
                    modifier = Modifier
                        .width(260.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF181B22))
                        .padding(10.dp)
                ) {
                    AppText(
                        text = "Categories (${(categories.size - 1).coerceAtLeast(0)})",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFF94A3B8),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyColumn(
                        state = categoryListState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        lazyListItemsIndexed(
                            items = categories,
                            key = { _, cat -> cat.name }
                        ) { idx, cat ->
                            val isSelected = cat.name.equals(selectedCategory, ignoreCase = true)
                            var isFocused by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            isFocused -> Color(0xFF272C38)
                                            else -> Color.Transparent
                                        }
                                    )
                                    .border(
                                        width = if (isFocused) 2.dp else 0.dp,
                                        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .focusRequester(categoryRequesters[idx])
                                    .onFocusChanged { state ->
                                        isFocused = state.isFocused
                                        // Only switch category on user-driven focus moves, not initial
                                        // window focus while restoring the last-played channel from Player.
                                        if (didHandleInitialFocus && state.isFocused && !isSelected) {
                                            onCategorySelected(cat.name)
                                            scope.launch { channelListState.scrollToItem(0) }
                                        }
                                    }
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                                            return@onPreviewKeyEvent false
                                        }
                                        when (keyEvent.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                if (items.isNotEmpty()) {
                                                    focusChannel(0)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_UP -> {
                                                if (idx == 0) {
                                                    onMoveToTopBar()
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                if (idx == categories.lastIndex) {
                                                    onMoveToTopBar()
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            else -> false
                                        }
                                    }
                                    .clickable {
                                        onCategorySelected(cat.name)
                                        scope.launch { channelListState.scrollToItem(0) }
                                        if (items.isNotEmpty()) focusChannel(0)
                                    }
                                    .focusable()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppText(
                                    text = cat.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected || isFocused) Color.White else Color(0xFFCBD5E1),
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AppText(
                                    text = cat.count.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) Color.White else Color(0xFF94A3B8)
                                )
                            }
                        }
                    }
                }

                // RIGHT PANEL: List view of all channels / movies in selected sub-list
                LazyColumn(
                    state = channelListState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    lazyListItemsIndexed(
                        items = items,
                        key = { idx, movie -> "$idx:${movie.url}" }
                    ) { idx, movie ->
                        PlaylistChannelRow(
                            index = idx,
                            movie = movie,
                            progress = progressMap[movie.url],
                            showCategory = selectedCategory == "All",
                            modifier = Modifier
                                .focusRequester(channelRequesters[idx])
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                                        return@onPreviewKeyEvent false
                                    }
                                    when (keyEvent.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            focusSelectedCategory()
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            if (idx == 0) {
                                                onMoveToTopBar()
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            if (idx == items.lastIndex) {
                                                onMoveToTopBar()
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        else -> false
                                    }
                                },
                            onClick = { onItemClick(movie) }
                        )
                    }
                }
            }
        } else {
            // Narrow phone layout: horizontal category chips + vertical list
            Column(modifier = Modifier.fillMaxSize()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    lazyListItemsIndexed(
                        items = categories,
                        key = { _, cat -> cat.name }
                    ) { _, cat ->
                        val isSelected = cat.name.equals(selectedCategory, ignoreCase = true)
                        if (isSelected) {
                            AppButton(onClick = { onCategorySelected(cat.name) }) {
                                AppText(text = "${cat.name} (${cat.count})", maxLines = 1)
                            }
                        } else {
                            AppOutlinedButton(onClick = { onCategorySelected(cat.name) }) {
                                AppText(text = "${cat.name} (${cat.count})", maxLines = 1)
                            }
                        }
                    }
                }
                LazyColumn(
                    state = channelListState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    lazyListItemsIndexed(
                        items = items,
                        key = { idx, movie -> "$idx:${movie.url}" }
                    ) { idx, movie ->
                        PlaylistChannelRow(
                            index = idx,
                            movie = movie,
                            progress = progressMap[movie.url],
                            showCategory = selectedCategory == "All",
                            onClick = { onItemClick(movie) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistChannelRow(
    index: Int,
    movie: Movie,
    progress: PlaybackProgress?,
    showCategory: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    var imageFailed by remember(movie.poster) { mutableStateOf(false) }
    val isLive = PlaylistBrowser.isMovieLive(movie)
    val resumeMs = if (!isLive && progress != null) {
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
                if (!movie.poster.isNullOrBlank() && !imageFailed) {
                    AsyncImage(
                        model = movie.poster,
                        contentDescription = movie.title,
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
                    text = movie.title,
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
                    if (isLive) {
                        LiveBadge()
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
                    val meta = buildList {
                        if (showCategory) movie.playlist?.takeIf { it.isNotBlank() }?.let { add(it) }
                        movie.description?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString("  ·  ")
                    if (meta.isNotEmpty()) {
                        AppText(
                            text = meta,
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

@Composable
private fun EmptyOrErrorState(
    message: String,
    isError: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            AppText(
                text = message,
                color = if (isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onBackground
                },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            AppOutlinedButton(onClick = onAction) {
                AppText(text = actionLabel)
            }
        }
    }
}

@Composable
private fun CatalogGrid(
    entries: List<CatalogEntry>,
    progressMap: Map<String, PlaybackProgress>,
    gridState: LazyGridState,
    itemFocusRequesters: List<FocusRequester>,
    onFocusItemAt: (Int) -> Unit,
    onFocusTopBar: () -> Unit,
    onItemFocused: (Int) -> Unit,
    onEntryClick: (CatalogEntry) -> Unit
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
                items = entries,
                key = { index, entry -> "$index:${entry.key}" }
            ) { index, entry ->
                CatalogCard(
                    entry = entry,
                    progressMap = progressMap,
                    modifier = Modifier
                        .focusRequester(itemFocusRequesters[index])
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                onItemFocused(index)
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
                                        itemCount = entries.size,
                                        columnCount = columnCount,
                                        direction = direction
                                    ) ?: return@onPreviewKeyEvent false

                                    when (target) {
                                        GridNavTarget.TopBar -> onFocusTopBar()
                                        is GridNavTarget.Item -> {
                                            if (target.index != index) {
                                                onFocusItemAt(target.index)
                                            }
                                        }
                                    }
                                    true
                                }
                            }
                        },
                    onClick = { onEntryClick(entry) }
                )
            }
        }
    }
}

@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogCard(
    entry: CatalogEntry,
    progressMap: Map<String, PlaybackProgress>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    val content: @Composable () -> Unit = {
        when (entry) {
            is CatalogEntry.PlaylistFolder -> PlaylistFolderCardContent(folder = entry)
            is CatalogEntry.ExternalPlaylist -> ExternalPlaylistCardContent(movie = entry.movie)
            is CatalogEntry.VideoItem -> VideoCardContent(
                movie = entry.movie,
                isLive = entry.isLive,
                progress = if (entry.isLive) null else progressMap[entry.movie.url]
            )
        }
    }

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
            content()
        }
    } else {
        androidx.compose.material3.Card(
            onClick = onClick,
            modifier = modifier
                .aspectRatio(16f / 9f)
                .fillMaxWidth(),
            shape = shape
        ) {
            content()
        }
    }
}

@Composable
private fun LiveBadge(text: String = stringResource(R.string.badge_live)) {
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
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ExternalPlaylistCardContent(movie: Movie) {
    var imageLoadFailed by remember(movie.poster) { mutableStateOf(false) }
    val showCover = !movie.poster.isNullOrBlank() && !imageLoadFailed

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1F2430))
    ) {
        if (showCover) {
            AsyncImage(
                model = movie.poster,
                contentDescription = movie.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { imageLoadFailed = true }
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiveBadge("${stringResource(R.string.badge_live)} · ${stringResource(R.string.badge_playlist)}")
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            androidx.compose.material3.Icon(
                imageVector = Icons.AutoMirrored.Filled.List,
                contentDescription = null,
                tint = Color(0xFF93C5FD),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            AppText(
                text = movie.title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(2.dp))
            AppText(
                text = "Open channel list",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlaylistFolderCardContent(folder: CatalogEntry.PlaylistFolder) {
    var imageLoadFailed by remember(folder.coverPoster) { mutableStateOf(false) }
    val showCover = !folder.coverPoster.isNullOrBlank() && !imageLoadFailed
    val childSummary = remember(folder.childPlaylistNames) {
        PlaylistBrowser.formatChildSummary(folder.childPlaylistNames, maxNames = 2)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1F2430))
    ) {
        if (showCover) {
            AsyncImage(
                model = folder.coverPoster,
                contentDescription = folder.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { imageLoadFailed = true }
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (folder.isAllLive) {
                LiveBadge("${stringResource(R.string.badge_live)} · ${folder.totalVideoCount}")
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF334155).copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    AppText(
                        text = "${stringResource(R.string.badge_playlist)} · ${folder.totalVideoCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (folder.liveCount > 0) {
                    LiveBadge()
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            androidx.compose.material3.Icon(
                imageVector = Icons.AutoMirrored.Filled.List,
                contentDescription = null,
                tint = Color(0xFF93C5FD),
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            AppText(
                text = folder.name,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            if (childSummary.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                AppText(
                    text = childSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun VideoCardContent(
    movie: Movie,
    isLive: Boolean,
    progress: PlaybackProgress?
) {
    var imageLoadFailed by remember(movie.poster) { mutableStateOf(false) }
    val showPoster = !movie.poster.isNullOrBlank() && !imageLoadFailed
    val resumePositionMs = if (!isLive && progress != null) {
        PlaybackProgressPolicy.computeResumePositionMs(progress.positionMs, progress.durationMs)
    } else {
        0L
    }
    val fraction = if (resumePositionMs > 0L && progress != null) {
        PlaybackProgressPolicy.progressFraction(progress)
    } else {
        0f
    }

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
                    .padding(horizontal = 8.dp, vertical = if (fraction > 0f) 10.dp else 8.dp)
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

        if (isLive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                LiveBadge()
            }
        } else if (resumePositionMs > 0L) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                AppText(
                    text = "${stringResource(R.string.badge_resume)} · ${PlaybackProgressPolicy.formatTimestamp(resumePositionMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .align(Alignment.BottomStart)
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
