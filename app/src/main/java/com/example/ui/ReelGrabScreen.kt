package com.example.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ApiConnectionState
import com.example.data.model.BackendConnectionState
import com.example.data.model.InputMode
import com.example.data.model.UrlProbeError
import com.example.data.network.ParsedProfileInput
import com.example.data.network.UrlValidator
import com.example.ui.components.ApiLimitationCard
import com.example.ui.components.AuthorizedApiSheet
import com.example.ui.components.DownloadProgressBanner
import com.example.ui.components.ReelCard
import com.example.viewmodel.ReelGrabViewModel

@Composable
fun ReelGrabScreen(
    viewModel: ReelGrabViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current

    // Only Android 9 (API 28) and lower require WRITE_EXTERNAL_STORAGE for public Downloads.
    var pendingLegacyAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingLegacyAction
        pendingLegacyAction = null
        if (granted) {
            action?.invoke()
        } else {
            viewModel.showStoragePermissionError()
        }
    }

    fun runWithStorageCheck(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            action()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                action()
            } else {
                pendingLegacyAction = action
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    if (state.showApiSheet) {
        AuthorizedApiSheet(
            authMode = state.apiSheetAuthMode,
            backendConnection = state.backendConnection,
            backendUrlInput = state.backendUrlInput,
            backendSessionTokenInput = state.backendSessionTokenInput,
            connectionState = state.apiConnection,
            selectedHost = state.apiSheetHost,
            tokenInput = state.apiSheetTokenInput,
            igUserIdInput = state.apiSheetIgUserIdInput,
            onAuthModeChange = viewModel::onAuthModeChange,
            onBackendUrlChange = viewModel::onBackendUrlChange,
            onBackendSessionTokenChange = viewModel::onBackendSessionTokenChange,
            onVerifyAndConnectBackend = viewModel::verifyAndConnectBackend,
            onDisconnectBackend = viewModel::disconnectBackend,
            onHostChange = viewModel::onApiHostChange,
            onTokenChange = viewModel::onApiTokenChange,
            onIgUserIdChange = viewModel::onApiIgUserIdChange,
            onVerifyAndConnectApi = viewModel::verifyAndConnectApi,
            onDisconnectApi = viewModel::disconnectApi,
            onDismiss = viewModel::closeApiSheet
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            AnimatedVisibility(
                visible = state.items.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                StickyDownloadBar(
                    selectedCount = state.selectedCount,
                    isDownloading = state.isBatchDownloading,
                    onDownloadZip = {
                        runWithStorageCheck { viewModel.downloadSelectedAsZip() }
                    },
                    onDownloadSeparate = {
                        runWithStorageCheck { viewModel.downloadSelectedIndividually() }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (state.items.isNotEmpty()) 24.dp else 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Minimal Header (brand mark + optional backend/API status pill, no unnecessary menus)
                item(key = "header") {
                    ReelGrabHeader(
                        backendConnection = state.backendConnection,
                        apiConnection = state.apiConnection,
                        onOpenApiSheet = { viewModel.openApiSheet() }
                    )
                }

                // Segmented Mode Toggle: Profile URL vs Direct URLs
                item(key = "mode_switch") {
                    ModeSegmentedControl(
                        currentMode = state.inputMode,
                        onModeSelected = {
                            focusManager.clearFocus()
                            viewModel.setInputMode(it)
                        }
                    )
                }

                // Input Card + Large Primary Fetch Button
                item(key = "input_section") {
                    InputSectionCard(
                        inputMode = state.inputMode,
                        profileUrl = state.profileUrlInput,
                        directUrls = state.directUrlsInput,
                        isFetching = state.isFetching,
                        inputError = state.inputError,
                        onProfileUrlChange = viewModel::onProfileUrlChange,
                        onDirectUrlsChange = viewModel::onDirectUrlsChange,
                        onPasteClick = {
                            val clipText = clipboardManager.getText()?.text?.trim().orEmpty()
                            if (clipText.isNotEmpty()) {
                                if (state.inputMode == InputMode.PROFILE) {
                                    viewModel.onProfileUrlChange(clipText)
                                } else {
                                    val updated = if (state.directUrlsInput.isBlank()) {
                                        clipText
                                    } else {
                                        "${state.directUrlsInput.trimEnd()}\n$clipText"
                                    }
                                    viewModel.onDirectUrlsChange(updated)
                                }
                            } else {
                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onClearClick = viewModel::clearCurrentInput,
                        onPrimaryAction = {
                            focusManager.clearFocus()
                            if (state.inputMode == InputMode.PROFILE) {
                                viewModel.fetchProfileReels()
                            } else {
                                viewModel.fetchDirectUrls()
                            }
                        }
                    )
                }

                // Dismissible concise status feedback banner
                item(key = "status_banner") {
                    AnimatedVisibility(visible = !state.statusBannerMessage.isNullOrBlank()) {
                        state.statusBannerMessage?.let { msg ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("status_banner"),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = viewModel::dismissStatusBanner) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.btn_dismiss),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Honest Instagram API Limitation Notice Card
                item(key = "limitation_notice") {
                    AnimatedVisibility(
                        visible = state.limitationNotice != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        state.limitationNotice?.let { notice ->
                            ApiLimitationCard(
                                notice = notice,
                                onSwitchToDirectUrls = { viewModel.setInputMode(InputMode.DIRECT_URLS) },
                                onConnectApi = { viewModel.openApiSheet() },
                                onOpenInBrowser = { url -> openUrlInBrowser(context, url) }
                            )
                        }
                    }
                }

                // Direct URL Probe Error Cards
                if (state.probeErrors.isNotEmpty()) {
                    item(key = "probe_errors") {
                        ProbeErrorsCard(
                            errors = state.probeErrors,
                            onDismiss = viewModel::dismissProbeErrors,
                            onOpenInBrowser = { url -> openUrlInBrowser(context, url) },
                            onConnectApi = { viewModel.openApiSheet() }
                        )
                    }
                }

                // Batch Download / ZIP Creation Progress Banner
                item(key = "batch_progress") {
                    DownloadProgressBanner(
                        state = state.batchDownloadState,
                        onCancel = viewModel::cancelBatchDownload,
                        onDismiss = viewModel::dismissBatchState,
                        onOpenUri = { uri, mime -> openSavedUri(context, uri, mime) },
                        onShareUri = { uri, mime -> shareSavedUri(context, uri, mime) }
                    )
                }

                // Select All Bar + Real Media Items List
                if (state.items.isNotEmpty()) {
                    item(key = "select_all_row") {
                        SelectAllRow(
                            selectedCount = state.selectedCount,
                            totalCount = state.items.size,
                            selectedKnownBytes = state.selectedKnownBytes,
                            allSelected = state.allSelected,
                            someSelected = state.someSelected,
                            onToggleSelectAll = viewModel::toggleSelectAll,
                            onClearList = viewModel::clearItems
                        )
                    }

                    items(
                        items = state.items,
                        key = { it.id }
                    ) { item ->
                        ReelCard(
                            item = item,
                            isBatchBusy = state.isBatchDownloading,
                            onToggleSelect = { viewModel.toggleItemSelection(item.id) },
                            onDownloadSingle = {
                                runWithStorageCheck { viewModel.downloadSingleItem(item.id) }
                            },
                            onRemove = { viewModel.removeItem(item.id) },
                            onOpenUri = { uri, mime -> openSavedUri(context, uri, mime) },
                            onShareUri = { uri, mime -> shareSavedUri(context, uri, mime) }
                        )
                    }
                } else if (state.limitationNotice == null && state.probeErrors.isEmpty()) {
                    // Clean, airy empty state with custom minimalist editorial illustration
                    item(key = "empty_state") {
                        EmptyStateSection(inputMode = state.inputMode)
                    }
                }

                // Minimal Footer
                item(key = "footer") {
                    Text(
                        text = stringResource(R.string.privacy_footer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReelGrabHeader(
    backendConnection: BackendConnectionState,
    apiConnection: ApiConnectionState,
    onOpenApiSheet: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Image(
                painter = painterResource(R.drawable.ic_reelgrab_mark),
                contentDescription = stringResource(R.string.cd_logo_mark),
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop
            )
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.subtitle_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val isBackendConnected = backendConnection is BackendConnectionState.Connected
        val isApiConnected = apiConnection is ApiConnectionState.Connected
        val isConnected = isBackendConnected || isApiConnected
        Surface(
            onClick = onOpenApiSheet,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("api_status_button"),
            shape = RoundedCornerShape(24.dp),
            color = if (isConnected) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                1.dp,
                if (isConnected) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                    contentDescription = stringResource(R.string.cd_api_settings),
                    tint = if (isConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = when {
                        isBackendConnected -> stringResource(R.string.backend_connected_badge)
                        isApiConnected -> stringResource(R.string.api_connected_badge)
                        else -> stringResource(R.string.api_connect_label)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isConnected) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ModeSegmentedControl(
    currentMode: InputMode,
    onModeSelected: (InputMode) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModeTabButton(
                label = stringResource(R.string.mode_profile),
                icon = Icons.Rounded.PersonOutline,
                selected = currentMode == InputMode.PROFILE,
                onClick = { onModeSelected(InputMode.PROFILE) },
                testTag = "mode_profile_tab",
                modifier = Modifier.weight(1f)
            )
            ModeTabButton(
                label = stringResource(R.string.mode_direct_urls),
                icon = Icons.Rounded.Link,
                selected = currentMode == InputMode.DIRECT_URLS,
                onClick = { onModeSelected(InputMode.DIRECT_URLS) },
                testTag = "mode_direct_urls_tab",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ModeTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InputSectionCard(
    inputMode: InputMode,
    profileUrl: String,
    directUrls: String,
    isFetching: Boolean,
    inputError: String?,
    onProfileUrlChange: (String) -> Unit,
    onDirectUrlsChange: (String) -> Unit,
    onPasteClick: () -> Unit,
    onClearClick: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val isProfile = inputMode == InputMode.PROFILE
            val value = if (isProfile) profileUrl else directUrls

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (isProfile) {
                        stringResource(R.string.profile_url_label)
                    } else {
                        stringResource(R.string.direct_url_label)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value.isNotEmpty()) {
                        TextButton(
                            onClick = onClearClick,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("clear_input_button")
                        ) {
                            Text(
                                text = stringResource(R.string.btn_clear),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = onPasteClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("paste_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.btn_paste),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            val liveProfileValidation = remember(profileUrl, isProfile) {
                if (isProfile && profileUrl.isNotBlank()) {
                    UrlValidator.parseInstagramProfile(profileUrl)
                } else null
            }
            val detectedDirectCount = remember(directUrls, isProfile) {
                if (!isProfile && directUrls.isNotBlank()) {
                    UrlValidator.extractUrlsFromMultiline(directUrls).size
                } else 0
            }

            OutlinedTextField(
                value = value,
                onValueChange = { if (isProfile) onProfileUrlChange(it) else onDirectUrlsChange(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(if (isProfile) "profile_url_input" else "direct_urls_input"),
                placeholder = {
                    Text(
                        text = if (isProfile) {
                            stringResource(R.string.profile_url_placeholder)
                        } else {
                            stringResource(R.string.direct_url_placeholder)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                },
                singleLine = isProfile,
                minLines = if (isProfile) 1 else 3,
                maxLines = if (isProfile) 1 else 6,
                isError = inputError != null || (isProfile && liveProfileValidation is ParsedProfileInput.Invalid),
                supportingText = when {
                    inputError != null -> {
                        { Text(inputError, color = MaterialTheme.colorScheme.error) }
                    }
                    isProfile && liveProfileValidation is ParsedProfileInput.Valid -> {
                        {
                            Text(
                                text = "Valid profile: @${liveProfileValidation.username}",
                                color = MaterialTheme.colorScheme.tertiary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    isProfile && liveProfileValidation is ParsedProfileInput.Invalid -> {
                        {
                            Text(
                                text = liveProfileValidation.reason,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    !isProfile && detectedDirectCount > 0 -> {
                        {
                            Text(
                                text = "$detectedDirectCount URL${if (detectedDirectCount == 1) "" else "s"} detected",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    else -> null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = if (isProfile) ImeAction.Search else ImeAction.Default
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { if (isProfile) onPrimaryAction() }
                ),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    errorContainerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )

            Button(
                onClick = onPrimaryAction,
                enabled = !isFetching,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag(if (isProfile) "fetch_all_reels_button" else "load_direct_urls_button"),
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (isFetching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.btn_fetching),
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = if (isProfile) Icons.Rounded.Download else Icons.Rounded.Link,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isProfile) {
                            stringResource(R.string.btn_fetch_reels)
                        } else {
                            stringResource(R.string.btn_fetch_media)
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbeErrorsCard(
    errors: List<UrlProbeError>,
    onDismiss: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onConnectApi: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("probe_errors_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (errors.size == 1) "1 URL could not be loaded" else "${errors.size} URLs could not be loaded",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.btn_dismiss),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            errors.take(5).forEach { err ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = err.url,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = err.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    if (err.isInstagramWebpage) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = onConnectApi,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.limitation_action_connect),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            TextButton(
                                onClick = { onOpenInBrowser(err.url) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.btn_open),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectAllRow(
    selectedCount: Int,
    totalCount: Int,
    selectedKnownBytes: Long,
    allSelected: Boolean,
    someSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onClearList: () -> Unit
) {
    val toggleState = when {
        allSelected -> ToggleableState.On
        someSelected -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onToggleSelectAll)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TriStateCheckbox(
            state = toggleState,
            onClick = onToggleSelectAll,
            modifier = Modifier.testTag("select_all_checkbox"),
            colors = CheckboxDefaults.colors(
                checkedColor = MaterialTheme.colorScheme.primary,
                checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                uncheckedColor = MaterialTheme.colorScheme.outline
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (allSelected) {
                    stringResource(R.string.deselect_all)
                } else {
                    stringResource(R.string.select_all)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = if (selectedKnownBytes > 0L) {
                    stringResource(
                        R.string.selection_summary_bytes_fmt,
                        selectedCount,
                        totalCount,
                        UrlValidator.formatBytes(selectedKnownBytes)
                    )
                } else {
                    stringResource(R.string.selection_summary_fmt, selectedCount, totalCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(
            onClick = onClearList,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("clear_list_button")
        ) {
            Text(
                text = stringResource(R.string.btn_clear_list),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StickyDownloadBar(
    selectedCount: Int,
    isDownloading: Boolean,
    onDownloadZip: () -> Unit,
    onDownloadSeparate: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedCount >= 2) {
                        Button(
                            onClick = onDownloadZip,
                            enabled = !isDownloading && selectedCount > 0,
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .testTag("download_zip_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderZip,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.btn_download_zip_fmt, selectedCount),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onDownloadSeparate,
                            enabled = !isDownloading && selectedCount > 0,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("download_separate_button"),
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 16.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_save_separate),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        Button(
                            onClick = onDownloadSeparate,
                            enabled = !isDownloading && selectedCount > 0,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("download_selected_button"),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.btn_download_selected_fmt, selectedCount),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateSection(inputMode: InputMode) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_reels)
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = R.drawable.img_empty_reels,
            contentDescription = stringResource(R.string.cd_empty_illustration),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .aspectRatio(4f / 3f)
        )
        Text(
            text = if (inputMode == InputMode.PROFILE) {
                stringResource(R.string.empty_profile_title)
            } else {
                stringResource(R.string.empty_direct_title)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (inputMode == InputMode.PROFILE) {
                stringResource(R.string.empty_profile_body)
            } else {
                stringResource(R.string.empty_direct_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private fun openUrlInBrowser(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No browser app found.", Toast.LENGTH_SHORT).show()
    }
}

private fun openSavedUri(context: Context, uri: Uri, mimeType: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app available to open this file.", Toast.LENGTH_SHORT).show()
    }
}

private fun shareSavedUri(context: Context, uri: Uri, mimeType: String) {
    try {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app available to share this file.", Toast.LENGTH_SHORT).show()
    }
}
