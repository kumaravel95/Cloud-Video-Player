package me.kumaravel.cloudvideoplayer.ui.screens

import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kumaravel.cloudvideoplayer.R
import me.kumaravel.cloudvideoplayer.data.model.Movie
import me.kumaravel.cloudvideoplayer.ui.components.AppButton
import me.kumaravel.cloudvideoplayer.ui.components.AppIconButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv
import me.kumaravel.cloudvideoplayer.util.PlaybackProgressPolicy
import me.kumaravel.cloudvideoplayer.util.PlaybackProgressStore
import me.kumaravel.cloudvideoplayer.util.PlaybackQueueHolder
import me.kumaravel.cloudvideoplayer.util.PlaylistBrowser
import me.kumaravel.cloudvideoplayer.util.StreamMimeType

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    videoUrl: String,
    videoTitle: String = "",
    isLiveHint: Boolean = false,
    queueHolder: PlaybackQueueHolder? = null,
    progressStore: PlaybackProgressStore,
    persistenceScope: CoroutineScope,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTv = LocalIsTv.current

    val queue = remember(videoUrl, queueHolder) {
        val holderQueue = queueHolder?.getQueue().orEmpty()
        holderQueue.ifEmpty {
            listOf(
                Movie(
                    title = videoTitle.ifBlank { videoUrl.substringAfterLast('/').substringBefore('?') },
                    url = videoUrl,
                    isLive = isLiveHint
                )
            )
        }
    }
    var currentIndex by rememberSaveable(videoUrl) {
        val found = queue.indexOfFirst { it.url == videoUrl }
        mutableIntStateOf(if (found >= 0) found else 0)
    }
    val currentMovie = queue.getOrNull(currentIndex.coerceIn(0, queue.lastIndex)) ?: Movie(
        title = videoTitle,
        url = videoUrl,
        isLive = isLiveHint
    )
    val currentUrl = currentMovie.url
    val isLive = remember(currentMovie) {
        PlaylistBrowser.isMovieLive(currentMovie) || StreamMimeType.isLiveStream(currentUrl)
    }

    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember(currentUrl) { mutableStateOf<String?>(null) }
    var savedPositionMs by rememberSaveable(currentUrl) { mutableLongStateOf(0L) }
    var hasLoadedStoredProgress by rememberSaveable(currentUrl) { mutableStateOf(false) }
    var isPlaybackCompleted by remember(currentUrl) { mutableStateOf(false) }
    var isPlayerPlaying by remember(currentUrl) { mutableStateOf(false) }
    var resumeBannerText by remember(currentUrl) { mutableStateOf<String?>(null) }

    var showChannelInfo by remember { mutableStateOf(true) }
    var channelInfoVersion by remember { mutableIntStateOf(0) }

    var playerViewInstance by remember { mutableStateOf<PlayerView?>(null) }
    var didRequestInitialFocus by remember(currentUrl) { mutableStateOf(false) }
    val retryFocusRequester = remember { FocusRequester() }
    val invalidVideoMessage = stringResource(R.string.state_playback_error)
    val resumedFromFormat = stringResource(R.string.resumed_from_toast)

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    fun triggerChannelInfo() {
        showChannelInfo = true
        channelInfoVersion++
    }

    fun persistSnapshot(targetUrl: String, targetIsLive: Boolean, positionMs: Long, durationMs: Long) {
        if (targetIsLive || targetUrl.isBlank() || !hasLoadedStoredProgress) return
        val safeDuration = durationMs.takeIf { it > 0L } ?: 0L
        val safePosition = positionMs.coerceAtLeast(0L)
        persistenceScope.launch {
            if (isPlaybackCompleted || PlaybackProgressPolicy.isCompleted(safePosition, safeDuration)) {
                progressStore.clearProgress(targetUrl)
            } else {
                progressStore.saveProgress(targetUrl, safePosition, safeDuration)
            }
        }
    }

    fun switchChannelBy(delta: Int) {
        if (queue.size <= 1) return
        if (exoPlayer.playbackState != Player.STATE_IDLE) {
            persistSnapshot(currentUrl, isLive, exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration)
        }
        val nextIndex = PlaybackQueueHolder.stepIndex(currentIndex, queue.size, delta)
        if (nextIndex >= 0 && nextIndex != currentIndex) {
            currentIndex = nextIndex
            playerViewInstance?.hideController()
            triggerChannelInfo()
        }
    }

    LaunchedEffect(currentUrl) {
        if (currentUrl.isBlank()) {
            playbackError = invalidVideoMessage
            isBuffering = false
            return@LaunchedEffect
        }
        queueHolder?.setLastPlayedUrl(currentUrl)
        playbackError = null
        isBuffering = true
        isPlaybackCompleted = false
        triggerChannelInfo()

        val startPositionMs = if (isLive) {
            hasLoadedStoredProgress = true
            0L
        } else if (!hasLoadedStoredProgress) {
            val saved = progressStore.getProgress(currentUrl)
            hasLoadedStoredProgress = true
            val rewound = PlaybackProgressPolicy.computeResumePositionMs(
                savedPositionMs = saved?.positionMs ?: 0L,
                durationMs = saved?.durationMs ?: 0L
            )
            if (rewound > 0L) {
                resumeBannerText = resumedFromFormat.format(
                    PlaybackProgressPolicy.formatTimestamp(rewound)
                )
            }
            rewound
        } else {
            savedPositionMs
        }

        val mediaItem = buildMediaItem(currentUrl)
        exoPlayer.setMediaItem(mediaItem, startPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Auto-hide Channel Info banner 4 seconds after the latest channel switch or key trigger.
    LaunchedEffect(channelInfoVersion) {
        if (showChannelInfo) {
            delay(4_000L)
            showChannelInfo = false
        }
    }

    // Periodically save playback progress while actively playing (non-live only).
    LaunchedEffect(exoPlayer, currentUrl, isPlayerPlaying, isLive) {
        while (isPlayerPlaying && !isLive) {
            delay(5_000L)
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            savedPositionMs = pos
            persistSnapshot(currentUrl, isLive, pos, exoPlayer.duration)
        }
    }

    DisposableEffect(exoPlayer, currentUrl, isLive) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (!isLive && playbackState == Player.STATE_ENDED) {
                    isPlaybackCompleted = true
                    savedPositionMs = 0L
                    persistenceScope.launch {
                        progressStore.clearProgress(currentUrl)
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayerPlaying = isPlaying
                if (!isPlaying && exoPlayer.playbackState != Player.STATE_IDLE && exoPlayer.playbackState != Player.STATE_ENDED) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    savedPositionMs = pos
                    persistSnapshot(currentUrl, isLive, pos, exoPlayer.duration)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: invalidVideoMessage
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val finalPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
            val finalDuration = exoPlayer.duration
            savedPositionMs = finalPosition
            if (exoPlayer.playbackState != Player.STATE_IDLE) {
                persistSnapshot(currentUrl, isLive, finalPosition, finalDuration)
            }
            exoPlayer.removeListener(listener)
        }
    }

    // Release ExoPlayer only when leaving PlayerScreen entirely.
    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer, currentUrl, isLive) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    savedPositionMs = pos
                    if (exoPlayer.playbackState != Player.STATE_IDLE) {
                        persistSnapshot(currentUrl, isLive, pos, exoPlayer.duration)
                    }
                    exoPlayer.pause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(playbackError) {
        if (playbackError != null) {
            runCatching { retryFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false

                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (queue.size > 1) {
                            switchChannelBy(+1)
                            true
                        } else {
                            triggerChannelInfo()
                            false
                        }
                    }

                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (queue.size > 1) {
                            switchChannelBy(-1)
                            true
                        } else {
                            triggerChannelInfo()
                            false
                        }
                    }

                    KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MENU -> {
                        triggerChannelInfo()
                        true
                    }

                    else -> {
                        if (isWakeControlKey(native.keyCode)) {
                            triggerChannelInfo()
                            playerViewInstance?.showController()
                        }
                        false
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    setBackgroundColor(android.graphics.Color.BLACK)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                    keepScreenOn = true
                    controllerShowTimeoutMs = 5000
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }.also { playerViewInstance = it }
            },
            update = { view ->
                if (!didRequestInitialFocus && playbackError == null) {
                    view.requestFocus()
                    didRequestInitialFocus = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!isTv && playbackError == null) {
            AppIconButton(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                onClick = onBack,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )
        }

        // Channel / Movie Info Overlay
        AnimatedVisibility(
            visible = showChannelInfo,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = if (!isTv) 60.dp else 28.dp, top = 24.dp, end = 28.dp)
        ) {
            ChannelInfoBanner(
                movie = currentMovie,
                isLive = isLive,
                currentNumber = currentIndex + 1,
                totalCount = queue.size,
                resumeText = resumeBannerText,
                showZapHint = isTv && queue.size > 1
            )
        }

        if (isBuffering && playbackError == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        playbackError?.let { errorMsg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AppText(
                        text = currentMovie.title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    AppText(
                        text = errorMsg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (queue.size > 1) {
                        Spacer(modifier = Modifier.height(6.dp))
                        AppText(
                            text = "Press Up / Down to switch channel",
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.Center) {
                        AppButton(
                            onClick = {
                                playbackError = null
                                isBuffering = true
                                exoPlayer.setMediaItem(buildMediaItem(currentUrl), savedPositionMs)
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = true
                                didRequestInitialFocus = false
                            },
                            modifier = Modifier.focusRequester(retryFocusRequester)
                        ) {
                            AppText(text = stringResource(R.string.action_retry))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        AppOutlinedButton(onClick = onBack) {
                            AppText(text = stringResource(R.string.action_back))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelInfoBanner(
    movie: Movie,
    isLive: Boolean,
    currentNumber: Int,
    totalCount: Int,
    resumeText: String?,
    showZapHint: Boolean
) {
    var logoFailed by remember(movie.poster) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!movie.poster.isNullOrBlank() && !logoFailed) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1F2430))
            ) {
                AsyncImage(
                    model = movie.poster,
                    contentDescription = movie.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onError = { logoFailed = true }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppText(
                text = movie.title.ifBlank { "Playing" },
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isLive) {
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
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (totalCount > 1) {
                    AppText(
                        text = "$currentNumber / $totalCount",
                        color = Color(0xFFE2E8F0),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                movie.playlist?.takeIf { it.isNotBlank() }?.let { group ->
                    AppText(
                        text = group,
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isLive && !resumeText.isNullOrBlank()) {
                    AppText(
                        text = resumeText,
                        color = Color(0xFF6EE7B7),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (showZapHint) {
                    AppText(
                        text = "· ▲▼ Switch",
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

private fun buildMediaItem(videoUrl: String): MediaItem {
    val builder = MediaItem.Builder().setUri(videoUrl)
    StreamMimeType.inferFromUrl(videoUrl)?.let { mimeType ->
        builder.setMimeType(mimeType)
    }
    return builder.build()
}

private fun isWakeControlKey(keyCode: Int): Boolean {
    return when (keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_REWIND -> true
        else -> false
    }
}
