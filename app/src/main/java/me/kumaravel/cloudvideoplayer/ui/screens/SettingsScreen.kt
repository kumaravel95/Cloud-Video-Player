package me.kumaravel.cloudvideoplayer.ui.screens

import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.kumaravel.cloudvideoplayer.R
import me.kumaravel.cloudvideoplayer.data.repository.M3uRepository
import me.kumaravel.cloudvideoplayer.data.repository.MovieRepository
import me.kumaravel.cloudvideoplayer.ui.components.AppButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv
import me.kumaravel.cloudvideoplayer.util.CloudImportHelper
import me.kumaravel.cloudvideoplayer.util.CloudImportResult
import me.kumaravel.cloudvideoplayer.util.DataSource
import me.kumaravel.cloudvideoplayer.util.LanSyncManager
import me.kumaravel.cloudvideoplayer.util.LocalConfigServer
import me.kumaravel.cloudvideoplayer.util.LocalLibraryStore
import me.kumaravel.cloudvideoplayer.util.LocalM3uStore
import me.kumaravel.cloudvideoplayer.util.LocalM3uUrl
import me.kumaravel.cloudvideoplayer.util.LocalMovie
import me.kumaravel.cloudvideoplayer.util.M3uParser
import me.kumaravel.cloudvideoplayer.util.QrCodeGenerator
import me.kumaravel.cloudvideoplayer.util.StreamMimeType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import me.kumaravel.cloudvideoplayer.util.SettingsManager
import me.kumaravel.cloudvideoplayer.util.SyncPeer
import me.kumaravel.cloudvideoplayer.util.SyncStatus
import me.kumaravel.cloudvideoplayer.util.UrlValidator

@Composable
fun SettingsScreen(
    settingsManager: SettingsManager,
    localLibraryStore: LocalLibraryStore,
    localM3uStore: LocalM3uStore,
    lanSyncManager: LanSyncManager,
    movieRepository: MovieRepository,
    m3uRepository: M3uRepository,
    onBack: () -> Unit
) {
    val activeSource by settingsManager.dataSource.collectAsState(initial = DataSource.CLOUD_URL)
    val localEntries by localLibraryStore.entriesFlow.collectAsState(initial = emptyList())
    val activeLocalMovies = remember(localEntries) {
        localEntries.filter { !it.deleted }.sortedByDescending { it.updatedAtMs }
    }
    val peers by lanSyncManager.peers.collectAsState()
    val syncStatus by lanSyncManager.status.collectAsState()

    var urlText by remember { mutableStateOf("") }
    var syncKeyText by remember { mutableStateOf("") }
    var isInitialized by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }
    var syncKeyMessage by remember { mutableStateOf<String?>(null) }
    var syncKeyIsError by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var isImporting by remember { mutableStateOf(false) }

    var showMovieForm by remember { mutableStateOf(false) }
    var editingMovie by remember { mutableStateOf<LocalMovie?>(null) }

    var setupUrl by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var phoneNotice by remember { mutableStateOf<String?>(null) }
    var serverUnavailable by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val initialFocusRequester = remember { FocusRequester() }
    val isTv = LocalIsTv.current
    val isLocalSource = activeSource == DataSource.LOCAL_LIBRARY

    val invalidUrlMessage = stringResource(R.string.settings_url_invalid)
    val clipboardEmptyMessage = stringResource(R.string.settings_clipboard_empty)
    val syncKeyInvalidMessage = stringResource(R.string.local_sync_key_invalid)
    val phoneSavedMessage = stringResource(R.string.settings_qr_received)
    val importResultTemplate = stringResource(R.string.local_import_result)
    val importFailedTemplate = stringResource(R.string.local_import_failed)
    val m3uLoadedTemplate = stringResource(R.string.local_m3u_loaded)
    val m3uFailedTemplate = stringResource(R.string.local_m3u_failed)
    val m3uEmptyMessage = stringResource(R.string.local_m3u_empty)
    val m3uNoPickerMessage = stringResource(R.string.local_m3u_no_picker)

    suspend fun storeLocalM3uPlaylist(
        title: String,
        playlist: String?,
        bytes: ByteArray
    ): Result<Int> {
        return runCatching {
            if (bytes.size > LocalM3uUrl.MAX_PLAYLIST_BYTES) {
                throw IllegalArgumentException("Playlist file is too large (over 5 MB).")
            }
            val text = bytes.toString(Charsets.UTF_8)
            val channels = M3uParser.parse(text)
            if (channels.isEmpty()) {
                throw IllegalArgumentException(m3uEmptyMessage)
            }
            val id = UUID.randomUUID().toString()
            withContext(Dispatchers.IO) {
                localM3uStore.saveBytes(id, bytes)
            }
            val count = channels.size
            localLibraryStore.upsertMovie(
                id = null,
                title = title.trim().ifBlank { "Local Playlist" },
                url = LocalM3uUrl.buildUrl(id),
                description = "$count channel${if (count == 1) "" else "s"} · Local .m3u file",
                playlist = playlist?.trim()?.takeIf { it.isNotBlank() }
            )
            count
        }
    }

    val m3uFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isImporting = true
        importMessage = null
        scope.launch {
            try {
                val (fileName, fileBytes) = withContext(Dispatchers.IO) {
                    var displayName: String? = null
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                val size = cursor.getLong(sizeIdx)
                                if (size > LocalM3uUrl.MAX_PLAYLIST_BYTES) {
                                    throw IllegalArgumentException("Playlist file is too large (over 5 MB).")
                                }
                            }
                        }
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                        LocalM3uUrl.readBoundedBytes(stream, LocalM3uUrl.MAX_PLAYLIST_BYTES)
                    } ?: throw IllegalArgumentException("Could not read selected file.")
                    displayName to bytes
                }
                val playlistTitle = LocalM3uUrl.titleFromFileName(fileName)
                val result = storeLocalM3uPlaylist(
                    title = playlistTitle,
                    playlist = null,
                    bytes = fileBytes
                )
                importMessage = result.fold(
                    onSuccess = { count -> m3uLoadedTemplate.format(playlistTitle, count) },
                    onFailure = { err -> m3uFailedTemplate.format(err.message ?: "Unknown error") }
                )
            } catch (e: Exception) {
                importMessage = m3uFailedTemplate.format(e.message ?: "Unknown error")
            } finally {
                isImporting = false
            }
        }
    }

    fun openM3uFilePicker() {
        try {
            m3uFilePicker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            importMessage = m3uNoPickerMessage
        }
    }

    fun saveCloudUrlAndClose(urlToSave: String) {
        val trimmed = urlToSave.trim()
        if (!UrlValidator.isValidHttpUrl(trimmed)) {
            urlError = invalidUrlMessage
            return
        }
        urlError = null
        scope.launch {
            settingsManager.saveDataSource(DataSource.CLOUD_URL)
            settingsManager.saveConfigUrl(trimmed)
            onBack()
        }
    }

    fun pasteFromClipboard() {
        val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
        if (pasted.isEmpty()) {
            urlError = clipboardEmptyMessage
            return
        }
        urlText = pasted
        urlError = null
    }

    fun applySyncKey() {
        val cleaned = syncKeyText.trim().uppercase()
        if (cleaned.length < 4) {
            syncKeyIsError = true
            syncKeyMessage = syncKeyInvalidMessage
            return
        }
        syncKeyIsError = false
        syncKeyText = cleaned
        scope.launch {
            settingsManager.saveSyncKey(cleaned)
            syncKeyMessage = "Sync Key applied ($cleaned). Syncing…"
            lanSyncManager.syncNow()
        }
    }

    fun importFromCloud() {
        val cloudUrl = urlText.trim()
        if (!UrlValidator.isValidHttpUrl(cloudUrl) || UrlValidator.isPlaceholderOrBlank(cloudUrl)) {
            importMessage = importFailedTemplate.format("Set a valid Cloud JSON URL first.")
            return
        }
        isImporting = true
        importMessage = null
        scope.launch {
            try {
                val result = CloudImportHelper.importIfConfigured(
                    cloudUrl = cloudUrl,
                    fetchMovies = { movieRepository.getMovies(it) },
                    importMovies = { localLibraryStore.importFromMovies(it) }
                )
                importMessage = when (result) {
                    CloudImportResult.NotConfigured -> importFailedTemplate.format("Set a valid Cloud JSON URL first.")
                    is CloudImportResult.Imported -> importResultTemplate.format(result.addedCount)
                    is CloudImportResult.Failed -> importFailedTemplate.format(result.message)
                }
            } finally {
                isImporting = false
            }
        }
    }

    fun syncNowWithOptionalImport() {
        if (isImporting) return
        val cloudUrl = urlText.trim()
        if (UrlValidator.isPlaceholderOrBlank(cloudUrl) || !UrlValidator.isValidHttpUrl(cloudUrl)) {
            lanSyncManager.syncNow()
            return
        }
        isImporting = true
        importMessage = null
        scope.launch {
            try {
                val result = CloudImportHelper.importIfConfigured(
                    cloudUrl = cloudUrl,
                    fetchMovies = { movieRepository.getMovies(it) },
                    importMovies = { localLibraryStore.importFromMovies(it) }
                )
                importMessage = when (result) {
                    CloudImportResult.NotConfigured -> null
                    is CloudImportResult.Imported -> importResultTemplate.format(result.addedCount)
                    is CloudImportResult.Failed -> importFailedTemplate.format(result.message)
                }
            } finally {
                isImporting = false
                lanSyncManager.syncNow()
            }
        }
    }

    // Load initial config once so DataStore emissions never overwrite active typing.
    LaunchedEffect(Unit) {
        if (!isInitialized) {
            urlText = settingsManager.configUrl.first()
            syncKeyText = settingsManager.ensureSyncKey()
            isInitialized = true
            runCatching { initialFocusRequester.requestFocus() }
        }
    }

    // Restart embedded setup server when initialized, sync key, or data source changes.
    DisposableEffect(isInitialized, syncKeyText.takeIf { it.length >= 4 }, isLocalSource) {
        if (!isInitialized) {
            return@DisposableEffect onDispose { }
        }
        val m3uUploadHandler: ((String, String?, String?, ByteArray) -> Result<Int>)? =
            if (isLocalSource) {
                { title, playlist, _, bytes ->
                    val res = runBlocking {
                        storeLocalM3uPlaylist(title = title, playlist = playlist, bytes = bytes)
                    }
                    res.onSuccess { count ->
                        scope.launch {
                            phoneNotice = m3uLoadedTemplate.format(title, count)
                        }
                    }
                    res
                }
            } else {
                null
            }
        val server = LocalConfigServer(
            initialUrl = urlText,
            syncKey = syncKeyText.trim().uppercase(),
            onUrlReceived = { receivedUrl ->
                scope.launch {
                    urlText = receivedUrl
                    urlError = null
                    phoneNotice = "$phoneSavedMessage (Cloud URL updated)"
                    settingsManager.saveDataSource(DataSource.CLOUD_URL)
                    settingsManager.saveConfigUrl(receivedUrl)
                    onBack()
                }
            },
            onLocalMovieReceived = { title, movieUrl, poster, description, playlist ->
                scope.launch {
                    localLibraryStore.upsertMovie(
                        id = null,
                        title = title,
                        url = movieUrl,
                        poster = poster,
                        description = description,
                        playlist = playlist
                    )
                    phoneNotice = "Added \"$title\" to Local Library!"
                }
            },
            onLocalM3uReceived = m3uUploadHandler
        )
        scope.launch {
            val startedUrl = withContext(Dispatchers.IO) { server.start() }
            if (startedUrl != null) {
                setupUrl = startedUrl
                qrBitmap = withContext(Dispatchers.Default) {
                    QrCodeGenerator.generate(startedUrl, sizePx = 420)
                }
            } else {
                serverUnavailable = true
            }
        }
        onDispose {
            server.stop()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        val useTwoColumns = maxWidth >= 720.dp

        val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Column(
                modifier = contentModifier,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with Back button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppText(
                        text = stringResource(R.string.settings_title),
                        style = if (isTv) {
                            androidx.tv.material3.MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineSmall
                        },
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    AppOutlinedButton(onClick = onBack) {
                        AppText(text = stringResource(R.string.action_back))
                    }
                }

                // Data source switcher
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppText(
                        text = stringResource(R.string.settings_source_heading),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isCloud = activeSource == DataSource.CLOUD_URL
                        if (isCloud) {
                            AppButton(
                                onClick = { scope.launch { settingsManager.saveDataSource(DataSource.CLOUD_URL) } },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(initialFocusRequester)
                            ) {
                                AppText(
                                    text = stringResource(R.string.settings_source_cloud),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            AppOutlinedButton(
                                onClick = { scope.launch { settingsManager.saveDataSource(DataSource.LOCAL_LIBRARY) } },
                                modifier = Modifier.weight(1f)
                            ) {
                                AppText(
                                    text = stringResource(R.string.settings_source_local),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            AppOutlinedButton(
                                onClick = { scope.launch { settingsManager.saveDataSource(DataSource.CLOUD_URL) } },
                                modifier = Modifier.weight(1f)
                            ) {
                                AppText(
                                    text = stringResource(R.string.settings_source_cloud),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            AppButton(
                                onClick = { scope.launch { settingsManager.saveDataSource(DataSource.LOCAL_LIBRARY) } },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(initialFocusRequester)
                            ) {
                                AppText(
                                    text = stringResource(R.string.settings_source_local),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    AppText(
                        text = if (activeSource == DataSource.CLOUD_URL) {
                            stringResource(R.string.settings_source_cloud_desc)
                        } else {
                            stringResource(R.string.settings_source_local_desc)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (activeSource == DataSource.CLOUD_URL) {
                    CloudSourceSection(
                        urlText = urlText,
                        urlError = urlError,
                        onTextChange = {
                            urlText = it
                            if (urlError != null) urlError = null
                        },
                        onSave = { saveCloudUrlAndClose(urlText) },
                        onPaste = ::pasteFromClipboard,
                        onCancel = onBack
                    )
                } else {
                    LocalLibrarySection(
                        deviceName = settingsManager.deviceName,
                        syncKeyText = syncKeyText,
                        syncKeyMessage = syncKeyMessage,
                        syncKeyIsError = syncKeyIsError,
                        peers = peers,
                        syncStatus = syncStatus,
                        movies = activeLocalMovies,
                        showMovieForm = showMovieForm,
                        editingMovie = editingMovie,
                        importMessage = importMessage,
                        isImporting = isImporting,
                        onSyncKeyChange = {
                            syncKeyText = it.uppercase()
                            syncKeyMessage = null
                            syncKeyIsError = false
                        },
                        onApplySyncKey = ::applySyncKey,
                        onSyncNow = ::syncNowWithOptionalImport,
                        onAddMovieClick = {
                            editingMovie = null
                            showMovieForm = true
                        },
                        onEditMovieClick = { movie ->
                            editingMovie = movie
                            showMovieForm = true
                        },
                        onDeleteMovieClick = { movie ->
                            scope.launch {
                                LocalM3uUrl.extractId(movie.url)?.let { id ->
                                    withContext(Dispatchers.IO) { localM3uStore.delete(id) }
                                    m3uRepository.invalidate(movie.url)
                                }
                                localLibraryStore.deleteMovie(movie.id)
                            }
                        },
                        onLoadM3uFileClick = ::openM3uFilePicker,
                        onImportCloudClick = ::importFromCloud,
                        onSaveMovie = { id, title, url, poster, desc, playlist ->
                            scope.launch {
                                localLibraryStore.upsertMovie(id, title, url, poster, desc, playlist)
                                showMovieForm = false
                                editingMovie = null
                            }
                        },
                        onCancelMovieForm = {
                            showMovieForm = false
                            editingMovie = null
                        }
                    )
                }
            }
        }

        if (useTwoColumns) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top
            ) {
                mainContent(
                    Modifier
                        .weight(1.35f)
                        .verticalScroll(rememberScrollState())
                )
                QrSetupCard(
                    setupUrl = setupUrl,
                    qrBitmap = qrBitmap,
                    syncKey = syncKeyText.trim().uppercase(),
                    phoneNotice = phoneNotice,
                    serverUnavailable = serverUnavailable,
                    modifier = Modifier
                        .weight(0.65f)
                        .verticalScroll(rememberScrollState())
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                mainContent(Modifier.fillMaxWidth())
                QrSetupCard(
                    setupUrl = setupUrl,
                    qrBitmap = qrBitmap,
                    syncKey = syncKeyText.trim().uppercase(),
                    phoneNotice = phoneNotice,
                    serverUnavailable = serverUnavailable,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CloudSourceSection(
    urlText: String,
    urlError: String?,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onPaste: () -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = urlText,
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.settings_url_label)) },
            singleLine = true,
            isError = urlError != null,
            supportingText = urlError?.let { msg -> { Text(text = msg) } },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onSave() })
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppButton(onClick = onSave) {
                AppText(text = stringResource(R.string.action_save_reload))
            }
            AppOutlinedButton(onClick = onPaste) {
                AppText(text = stringResource(R.string.action_paste))
            }
            AppOutlinedButton(onClick = onCancel) {
                AppText(text = stringResource(R.string.action_cancel))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalLibrarySection(
    deviceName: String,
    syncKeyText: String,
    syncKeyMessage: String?,
    syncKeyIsError: Boolean,
    peers: List<SyncPeer>,
    syncStatus: SyncStatus,
    movies: List<LocalMovie>,
    showMovieForm: Boolean,
    editingMovie: LocalMovie?,
    importMessage: String?,
    isImporting: Boolean,
    onSyncKeyChange: (String) -> Unit,
    onApplySyncKey: () -> Unit,
    onSyncNow: () -> Unit,
    onAddMovieClick: () -> Unit,
    onLoadM3uFileClick: () -> Unit,
    onEditMovieClick: (LocalMovie) -> Unit,
    onDeleteMovieClick: (LocalMovie) -> Unit,
    onImportCloudClick: () -> Unit,
    onSaveMovie: (id: String?, title: String, url: String, poster: String?, desc: String?, playlist: String?) -> Unit,
    onCancelMovieForm: () -> Unit
) {
    // 1. Clear step-by-step instructions
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A2330))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AppText(
            text = stringResource(R.string.local_instructions_title),
            style = MaterialTheme.typography.titleSmall,
            color = Color(0xFF93C5FD),
            fontWeight = FontWeight.Bold
        )
        AppText(
            text = stringResource(R.string.local_instructions_body),
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFE2E8F0)
        )
    }

    // 2. LAN Sync Controls & Peer Status
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppText(
            text = stringResource(R.string.local_sync_heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        AppText(
            text = stringResource(R.string.local_sync_device_label, deviceName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val statusLine = when (syncStatus) {
            SyncStatus.Idle -> stringResource(R.string.local_sync_status_idle)
            SyncStatus.Syncing -> stringResource(R.string.local_sync_status_syncing)
            is SyncStatus.Synced -> stringResource(
                R.string.local_sync_status_synced,
                SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(syncStatus.timestampMs)),
                syncStatus.peerCount
            )
            is SyncStatus.Error -> "Sync error: ${syncStatus.message}"
        }
        AppText(
            text = statusLine,
            style = MaterialTheme.typography.bodySmall,
            color = when (syncStatus) {
                is SyncStatus.Synced -> Color(0xFF6EE7B7)
                is SyncStatus.Error -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )

        AppText(
            text = if (peers.isEmpty()) {
                stringResource(R.string.local_sync_peers_none)
            } else {
                stringResource(
                    R.string.local_sync_peers_count,
                    peers.size,
                    peers.joinToString(", ") { it.deviceName }
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (peers.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF6EE7B7)
        )

        OutlinedTextField(
            value = syncKeyText,
            onValueChange = onSyncKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.local_sync_key_label)) },
            singleLine = true,
            isError = syncKeyIsError,
            supportingText = syncKeyMessage?.let { msg -> { Text(text = msg) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onApplySyncKey() })
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppButton(onClick = onApplySyncKey) {
                AppText(text = stringResource(R.string.action_apply_key))
            }
            AppOutlinedButton(onClick = onSyncNow, enabled = !isImporting) {
                AppText(text = stringResource(R.string.action_sync_now))
            }
        }
    }

    // 3. Local Movies Manager
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppText(
            text = stringResource(R.string.local_movies_heading, movies.size),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppButton(onClick = onAddMovieClick) {
                AppText(text = "+ ${stringResource(R.string.action_add_movie)}")
            }
            AppOutlinedButton(onClick = onLoadM3uFileClick, enabled = !isImporting) {
                AppText(
                    text = if (isImporting) "Loading…" else stringResource(R.string.action_load_m3u_file),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppOutlinedButton(onClick = onImportCloudClick, enabled = !isImporting) {
                AppText(
                    text = if (isImporting) "Importing…" else stringResource(R.string.action_import_cloud),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        importMessage?.let { msg ->
            AppText(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (showMovieForm) {
            MovieEditorCard(
                existing = editingMovie,
                onSave = onSaveMovie,
                onCancel = onCancelMovieForm
            )
        }

        if (movies.isEmpty()) {
            AppText(
                text = stringResource(R.string.local_movies_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                movies.forEach { movie ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val isLocalM3u = LocalM3uUrl.isLocalM3uUrl(movie.url)
                            val tags = buildList {
                                if (isLocalM3u) {
                                    add("LOCAL M3U")
                                } else if (StreamMimeType.isM3uPlaylistUrl(movie.url)) {
                                    add("M3U PLAYLIST")
                                } else if (StreamMimeType.isLiveStream(movie.url)) {
                                    add("LIVE")
                                }
                                movie.playlist?.takeIf { it.isNotBlank() }?.let { add(it) }
                            }.joinToString(" · ")
                            AppText(
                                text = if (tags.isNotEmpty()) "${movie.title}  [$tags]" else movie.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            AppText(
                                text = if (isLocalM3u) {
                                    movie.description?.takeIf { it.isNotBlank() }
                                        ?: stringResource(R.string.local_m3u_subtitle)
                                } else {
                                    movie.url
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AppOutlinedButton(onClick = { onEditMovieClick(movie) }) {
                                AppText(text = stringResource(R.string.action_edit))
                            }
                            AppOutlinedButton(onClick = { onDeleteMovieClick(movie) }) {
                                AppText(text = stringResource(R.string.action_delete))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieEditorCard(
    existing: LocalMovie?,
    onSave: (id: String?, title: String, url: String, poster: String?, desc: String?, playlist: String?) -> Unit,
    onCancel: () -> Unit
) {
    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var url by remember(existing?.id) { mutableStateOf(existing?.url.orEmpty()) }
    var playlist by remember(existing?.id) { mutableStateOf(existing?.playlist.orEmpty()) }
    var poster by remember(existing?.id) { mutableStateOf(existing?.poster.orEmpty()) }
    var description by remember(existing?.id) { mutableStateOf(existing?.description.orEmpty()) }
    var error by remember(existing?.id) { mutableStateOf<String?>(null) }

    val isLocalM3u = existing != null && LocalM3uUrl.isLocalM3uUrl(existing.url)
    val missingTitleMsg = stringResource(R.string.movie_form_error_title)
    val invalidUrlMsg = stringResource(R.string.settings_url_invalid)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF141414))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppText(
            text = if (existing == null) {
                stringResource(R.string.movie_form_add_title)
            } else {
                stringResource(R.string.movie_form_edit_title)
            },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold
        )
        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                error = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.movie_form_title_label)) },
            singleLine = true
        )
        if (isLocalM3u) {
            OutlinedTextField(
                value = stringResource(R.string.local_m3u_subtitle),
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                enabled = false,
                label = { Text(text = stringResource(R.string.local_m3u_managed_label)) },
                singleLine = true
            )
        } else {
            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(text = stringResource(R.string.movie_form_url_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )
        }
        OutlinedTextField(
            value = playlist,
            onValueChange = { playlist = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.movie_form_playlist_label)) },
            singleLine = true
        )
        OutlinedTextField(
            value = poster,
            onValueChange = {
                poster = it
                error = null
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.movie_form_poster_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(text = stringResource(R.string.movie_form_desc_label)) },
            singleLine = true
        )

        error?.let { msg ->
            AppText(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppButton(onClick = {
                val cleanTitle = title.trim()
                val cleanUrl = if (isLocalM3u) existing!!.url else url.trim()
                val cleanPoster = poster.trim().takeIf { it.isNotBlank() }
                when {
                    cleanTitle.isEmpty() -> error = missingTitleMsg
                    !isLocalM3u && !UrlValidator.isValidHttpUrl(cleanUrl) -> error = invalidUrlMsg
                    cleanPoster != null && !UrlValidator.isValidHttpUrl(cleanPoster) -> error = "Poster URL must be a valid http:// or https:// URL."
                    else -> onSave(
                        existing?.id,
                        cleanTitle,
                        cleanUrl,
                        cleanPoster,
                        description.trim().takeIf { it.isNotBlank() },
                        playlist.trim().takeIf { it.isNotBlank() }
                    )
                }
            }) {
                AppText(text = stringResource(R.string.action_save))
            }
            AppOutlinedButton(onClick = onCancel) {
                AppText(text = stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
private fun QrSetupCard(
    setupUrl: String?,
    qrBitmap: ImageBitmap?,
    syncKey: String,
    phoneNotice: String?,
    serverUnavailable: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppText(
            text = stringResource(R.string.settings_qr_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        AppText(
            text = if (phoneNotice != null) {
                phoneNotice
            } else if (serverUnavailable) {
                stringResource(R.string.settings_qr_unavailable)
            } else {
                stringResource(R.string.settings_qr_subtitle)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (phoneNotice != null) {
                Color(0xFF6EE7B7)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center
        )

        if (syncKey.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF121212))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                AppText(
                    text = "Sync Key: $syncKey",
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (qrBitmap != null && setupUrl != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .padding(8.dp)
            ) {
                Image(
                    bitmap = qrBitmap,
                    contentDescription = stringResource(R.string.settings_qr_title),
                    modifier = Modifier.size(164.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            AppText(
                text = setupUrl,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
