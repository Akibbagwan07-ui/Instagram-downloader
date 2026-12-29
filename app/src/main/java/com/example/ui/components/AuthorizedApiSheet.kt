package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ApiConnectionState
import com.example.data.model.AuthMode
import com.example.data.model.BackendConnectionState
import com.example.data.model.GraphHost

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthorizedApiSheet(
    authMode: AuthMode,
    backendConnection: BackendConnectionState,
    backendUrlInput: String,
    backendSessionTokenInput: String,
    connectionState: ApiConnectionState,
    selectedHost: GraphHost,
    tokenInput: String,
    igUserIdInput: String,
    onAuthModeChange: (AuthMode) -> Unit,
    onBackendUrlChange: (String) -> Unit,
    onBackendSessionTokenChange: (String) -> Unit,
    onVerifyAndConnectBackend: () -> Unit,
    onDisconnectBackend: () -> Unit,
    onHostChange: (GraphHost) -> Unit,
    onTokenChange: (String) -> Unit,
    onIgUserIdChange: (String) -> Unit,
    onVerifyAndConnectApi: () -> Unit,
    onDisconnectApi: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showToken by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(20.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.api_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Minimal 2-tab switch: Secure Backend (Recommended) vs Direct Graph API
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
                    SheetModeTab(
                        label = stringResource(R.string.auth_tab_backend),
                        icon = Icons.Rounded.CloudDone,
                        selected = authMode == AuthMode.SECURE_BACKEND,
                        onClick = { onAuthModeChange(AuthMode.SECURE_BACKEND) },
                        testTag = "auth_mode_backend_tab",
                        modifier = Modifier.weight(1f)
                    )
                    SheetModeTab(
                        label = stringResource(R.string.auth_tab_graph),
                        icon = Icons.Rounded.Key,
                        selected = authMode == AuthMode.DIRECT_GRAPH_API,
                        onClick = { onAuthModeChange(AuthMode.DIRECT_GRAPH_API) },
                        testTag = "auth_mode_graph_tab",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (authMode == AuthMode.SECURE_BACKEND) {
                Text(
                    text = stringResource(R.string.backend_sheet_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (backendConnection) {
                    is BackendConnectionState.Connected -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = backendConnection.authorizedUsername?.let { "Backend authorized for @$it" }
                                            ?: "Connected to secure backend",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = backendConnection.baseUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    is BackendConnectionState.Error -> {
                        ErrorInfoStrip(backendConnection.message)
                    }

                    else -> Unit
                }

                OutlinedTextField(
                    value = backendUrlInput,
                    onValueChange = onBackendUrlChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backend_url_input"),
                    label = { Text(stringResource(R.string.backend_url_label)) },
                    placeholder = { Text(stringResource(R.string.backend_url_placeholder)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    colors = sheetTextFieldColors()
                )

                OutlinedTextField(
                    value = backendSessionTokenInput,
                    onValueChange = onBackendSessionTokenChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backend_session_token_input"),
                    label = { Text(stringResource(R.string.backend_session_label)) },
                    placeholder = { Text(stringResource(R.string.backend_session_placeholder)) },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.cd_toggle_token_visibility)
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = sheetTextFieldColors()
                )

                Text(
                    text = stringResource(R.string.backend_contract_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val isVerifying = backendConnection is BackendConnectionState.Verifying
                Button(
                    onClick = onVerifyAndConnectBackend,
                    enabled = !isVerifying && backendUrlInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("backend_verify_connect_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Verifying…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(stringResource(R.string.btn_verify_connect), style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (backendConnection is BackendConnectionState.Connected) {
                    OutlinedButton(
                        onClick = onDisconnectBackend,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("backend_disconnect_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_disconnect), style = MaterialTheme.typography.labelLarge)
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.api_sheet_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (connectionState) {
                    is ApiConnectionState.Connected -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Connected as @${connectionState.username}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = "${connectionState.host.label} · ${connectionState.accountType ?: "Authorized"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    is ApiConnectionState.Error -> {
                        ErrorInfoStrip(connectionState.message)
                    }

                    else -> Unit
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Official API host",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GraphHost.entries.forEach { host ->
                            FilterChip(
                                selected = selectedHost == host,
                                onClick = { onHostChange(host) },
                                label = { Text(host.label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("api_host_${host.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = onTokenChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("api_token_input"),
                    label = { Text(stringResource(R.string.api_token_label)) },
                    placeholder = { Text(stringResource(R.string.api_token_placeholder)) },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.cd_toggle_token_visibility)
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = sheetTextFieldColors()
                )

                if (selectedHost == GraphHost.FACEBOOK) {
                    OutlinedTextField(
                        value = igUserIdInput,
                        onValueChange = onIgUserIdChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_ig_user_id_input"),
                        label = { Text(stringResource(R.string.api_ig_user_id_label)) },
                        placeholder = { Text(stringResource(R.string.api_ig_user_id_placeholder)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        colors = sheetTextFieldColors()
                    )
                }

                val isVerifying = connectionState is ApiConnectionState.Verifying
                Button(
                    onClick = onVerifyAndConnectApi,
                    enabled = !isVerifying && tokenInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("api_verify_connect_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Verifying…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(stringResource(R.string.btn_verify_connect), style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (connectionState is ApiConnectionState.Connected) {
                    OutlinedButton(
                        onClick = onDisconnectApi,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("api_disconnect_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.btn_disconnect), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SheetModeTab(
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
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ErrorInfoStrip(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun sheetTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
)
