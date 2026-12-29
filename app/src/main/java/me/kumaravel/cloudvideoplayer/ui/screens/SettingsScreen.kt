package me.kumaravel.cloudvideoplayer.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kumaravel.cloudvideoplayer.R
import me.kumaravel.cloudvideoplayer.ui.components.AppButton
import me.kumaravel.cloudvideoplayer.ui.components.AppOutlinedButton
import me.kumaravel.cloudvideoplayer.ui.components.AppText
import me.kumaravel.cloudvideoplayer.ui.theme.LocalIsTv
import me.kumaravel.cloudvideoplayer.util.LocalConfigServer
import me.kumaravel.cloudvideoplayer.util.QrCodeGenerator
import me.kumaravel.cloudvideoplayer.util.SettingsManager
import me.kumaravel.cloudvideoplayer.util.UrlValidator

@Composable
fun SettingsScreen(
    settingsManager: SettingsManager,
    onBack: () -> Unit
) {
    var textState by remember { mutableStateOf("") }
    var isInitialized by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var setupUrl by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var receivedFromPhone by remember { mutableStateOf(false) }
    var serverUnavailable by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val saveButtonFocusRequester = remember { FocusRequester() }
    val fieldFocusRequester = remember { FocusRequester() }
    val invalidUrlMessage = stringResource(R.string.settings_url_invalid)
    val clipboardEmptyMessage = stringResource(R.string.settings_clipboard_empty)
    val isTv = LocalIsTv.current

    fun saveAndClose(urlToSave: String) {
        val trimmed = urlToSave.trim()
        if (!UrlValidator.isValidHttpUrl(trimmed)) {
            validationError = invalidUrlMessage
            return
        }
        validationError = null
        scope.launch {
            settingsManager.saveConfigUrl(trimmed)
            onBack()
        }
    }

    fun pasteFromClipboard() {
        val pasted = clipboardManager.getText()?.text?.trim().orEmpty()
        if (pasted.isEmpty()) {
            validationError = clipboardEmptyMessage
            return
        }
        textState = pasted
        validationError = null
    }

    // Load stored URL once and start embedded local HTTP server for phone QR setup.
    LaunchedEffect(Unit) {
        if (!isInitialized) {
            textState = settingsManager.configUrl.first()
            isInitialized = true
            // On TV, focus Save so the soft keyboard doesn't cover the QR code immediately.
            runCatching {
                if (isTv) {
                    saveButtonFocusRequester.requestFocus()
                } else {
                    fieldFocusRequester.requestFocus()
                }
            }
        }
    }

    DisposableEffect(isInitialized) {
        if (!isInitialized) {
            return@DisposableEffect onDispose { }
        }
        val server = LocalConfigServer(
            initialUrl = textState,
            onUrlReceived = { receivedUrl ->
                scope.launch {
                    textState = receivedUrl
                    validationError = null
                    receivedFromPhone = true
                    settingsManager.saveConfigUrl(receivedUrl)
                    onBack()
                }
            }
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
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        val useTwoColumns = maxWidth >= 700.dp

        if (useTwoColumns) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                SettingsFormSection(
                    textState = textState,
                    validationError = validationError,
                    isTv = isTv,
                    fieldFocusRequester = fieldFocusRequester,
                    saveButtonFocusRequester = saveButtonFocusRequester,
                    onTextChange = {
                        textState = it
                        if (validationError != null) validationError = null
                    },
                    onSave = { saveAndClose(textState) },
                    onPaste = ::pasteFromClipboard,
                    onCancel = onBack,
                    modifier = Modifier.weight(1.2f)
                )

                QrSetupCard(
                    setupUrl = setupUrl,
                    qrBitmap = qrBitmap,
                    receivedFromPhone = receivedFromPhone,
                    serverUnavailable = serverUnavailable,
                    modifier = Modifier.weight(0.8f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Top,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                SettingsFormSection(
                    textState = textState,
                    validationError = validationError,
                    isTv = isTv,
                    fieldFocusRequester = fieldFocusRequester,
                    saveButtonFocusRequester = saveButtonFocusRequester,
                    onTextChange = {
                        textState = it
                        if (validationError != null) validationError = null
                    },
                    onSave = { saveAndClose(textState) },
                    onPaste = ::pasteFromClipboard,
                    onCancel = onBack,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(24.dp))
                QrSetupCard(
                    setupUrl = setupUrl,
                    qrBitmap = qrBitmap,
                    receivedFromPhone = receivedFromPhone,
                    serverUnavailable = serverUnavailable,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingsFormSection(
    textState: String,
    validationError: String?,
    isTv: Boolean,
    fieldFocusRequester: FocusRequester,
    saveButtonFocusRequester: FocusRequester,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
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

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = textState,
            onValueChange = onTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fieldFocusRequester),
            label = {
                Text(text = stringResource(R.string.settings_url_label))
            },
            singleLine = true,
            isError = validationError != null,
            supportingText = validationError?.let { errorMsg ->
                { Text(text = errorMsg) }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { onSave() }
            )
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppButton(
                onClick = onSave,
                modifier = Modifier.focusRequester(saveButtonFocusRequester)
            ) {
                AppText(text = stringResource(R.string.action_save_reload))
            }
            Spacer(modifier = Modifier.width(12.dp))
            AppOutlinedButton(onClick = onPaste) {
                AppText(text = stringResource(R.string.action_paste))
            }
            Spacer(modifier = Modifier.width(12.dp))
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
    receivedFromPhone: Boolean,
    serverUnavailable: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(20.dp),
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
            text = if (receivedFromPhone) {
                stringResource(R.string.settings_qr_received)
            } else if (serverUnavailable) {
                stringResource(R.string.settings_qr_unavailable)
            } else {
                stringResource(R.string.settings_qr_subtitle)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (receivedFromPhone) {
                Color(0xFF6EE7B7)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center
        )

        if (qrBitmap != null && setupUrl != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .padding(8.dp)
            ) {
                Image(
                    bitmap = qrBitmap,
                    contentDescription = stringResource(R.string.settings_qr_title),
                    modifier = Modifier.size(180.dp)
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
