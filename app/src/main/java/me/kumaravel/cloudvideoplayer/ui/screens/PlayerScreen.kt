package me.kumaravel.cloudvideoplayer.ui.screens

import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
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
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import me.kumaravel.cloudvideoplayer.R
import me.kumaravel.cloudvideoplayer.util.StreamMimeType
import me.kumaravel.cloudvideoplayer.ui.components.AppButton
import me.kumaravel.cloudvideoplayer.ui.components.AppIconButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    videoUrl: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTv = LocalIsTv.current

    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember(videoUrl) { mutableStateOf<String?>(null) }
    var savedPositionMs by rememberSaveable(videoUrl) { mutableLongStateOf(0L) }
    var playerViewInstance by remember { mutableStateOf<PlayerView?>(null) }
    var didRequestInitialFocus by remember(videoUrl) { mutableStateOf(false) }
    val retryFocusRequester = remember { FocusRequester() }
    val invalidVideoMessage = stringResource(R.string.state_playback_error)

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    LaunchedEffect(videoUrl) {
        if (videoUrl.isBlank()) {
            playbackError = invalidVideoMessage
            isBuffering = false
            return@LaunchedEffect
        }
        playbackError = null
        isBuffering = true
        val mediaItem = buildMediaItem(videoUrl)
        exoPlayer.setMediaItem(mediaItem, savedPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: invalidVideoMessage
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            savedPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    savedPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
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
            modifier = Modifier
                .fillMaxSize()
                .onKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    if (native.action == KeyEvent.ACTION_DOWN && isWakeControlKey(native.keyCode)) {
                        playerViewInstance?.showController()
                    }
                    false
                }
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
                        text = errorMsg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.Center) {
                        AppButton(
                            onClick = {
                                playbackError = null
                                isBuffering = true
                                exoPlayer.setMediaItem(buildMediaItem(videoUrl), savedPositionMs)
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

private fun buildMediaItem(videoUrl: String): MediaItem {
    val builder = MediaItem.Builder().setUri(videoUrl)
    StreamMimeType.inferFromUrl(videoUrl)?.let { mimeType ->
        builder.setMimeType(mimeType)
    }
    return builder.build()
}

private fun isWakeControlKey(keyCode: Int): Boolean {
    return when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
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
