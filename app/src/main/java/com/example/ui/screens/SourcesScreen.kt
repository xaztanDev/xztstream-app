package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.remote.StreamApiService
import com.example.domain.model.NetworkStatus
import com.example.ui.components.OfflineBanner
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.MonoTimecodeStyle
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.BackendHealthUi
import com.example.ui.viewmodel.ProviderItemUi
import com.example.ui.viewmodel.SourcesViewModel

@Composable
fun SourcesScreen(
    viewModel: SourcesViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    var showImportDialog by remember { mutableStateOf(false) }
    var showBaseUrlDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("sources_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = strings.sourcesTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            OutlinedButton(
                onClick = { showImportDialog = true },
                border = BorderStroke(1.dp, colorScheme.outline),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("import_manifest_button")
            ) {
                Icon(
                    imageVector = Icons.Default.AddLink,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = strings.importManifest,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
            }
        }

        if (uiState.isImporting || uiState.healthStatus is BackendHealthUi.Checking) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = colorScheme.primary,
                trackColor = colorScheme.surfaceVariant
            )
        }

        OfflineBanner(
            visible = uiState.networkStatus == NetworkStatus.OFFLINE,
            queuedActionsCount = 0
        )

        val bannerText = uiState.errorMessage ?: uiState.statusMessage
        if (bannerText != null) {
            val isErr = uiState.errorMessage != null
            Surface(
                color = colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (isErr) colorScheme.primary else StatusOnline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { viewModel.dismissBannerMessage() },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = strings.cancelAction,
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "default_base_api_card") {
                DefaultBaseApiCard(
                    baseApiUrl = uiState.baseApiUrl,
                    healthStatus = uiState.healthStatus,
                    isLoading = uiState.isImporting,
                    onEditUrl = { showBaseUrlDialog = true },
                    onCheckHealth = { viewModel.checkBackendHealth() },
                    onSyncManifest = { viewModel.syncManifestFromDefaultSource() }
                )
            }

            items(
                items = uiState.providers,
                key = { it.entity.value }
            ) { item ->
                CleanProviderRow(
                    item = item,
                    onToggleEnabled = { viewModel.toggleProviderEnabled(item.entity.value) },
                    onSetActive = { viewModel.setActiveProvider(item.entity.value) }
                )
            }
        }
    }

    if (showImportDialog) {
        ManifestImportDialog(
            onDismiss = { showImportDialog = false },
            onImportUrl = { url ->
                viewModel.importManifestFromUrl(url)
                showImportDialog = false
            },
            onImportJson = { raw ->
                viewModel.importManifestFromJson(raw)
                showImportDialog = false
            }
        )
    }

    if (showBaseUrlDialog) {
        BaseApiUrlDialog(
            currentUrl = uiState.baseApiUrl,
            onDismiss = { showBaseUrlDialog = false },
            onConfirm = { newUrl ->
                viewModel.updateBaseApiUrl(newUrl)
                showBaseUrlDialog = false
            },
            onResetDefault = {
                viewModel.resetBaseApiUrl()
                showBaseUrlDialog = false
            }
        )
    }
}

@Composable
private fun DefaultBaseApiCard(
    baseApiUrl: String,
    healthStatus: BackendHealthUi,
    isLoading: Boolean,
    onEditUrl: () -> Unit,
    onCheckHealth: () -> Unit,
    onSyncManifest: () -> Unit
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    val (dotColor, healthLabel) = when (healthStatus) {
        is BackendHealthUi.Healthy -> StatusOnline to strings.healthHealthy
        is BackendHealthUi.Checking -> colorScheme.primary to strings.healthChecking
        is BackendHealthUi.Unreachable -> StatusOffline to strings.healthError
        BackendHealthUi.Idle -> TextMuted to "/health"
    }

    Surface(
        color = colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("default_base_api_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "XZTstream Main • ${strings.baseApiUrlLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = baseApiUrl,
                        style = MonoTimecodeStyle,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("base_api_url_text")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = healthLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    IconButton(
                        onClick = onEditUrl,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_base_api_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = strings.editBaseUrlTitle,
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCheckHealth,
                    enabled = healthStatus !is BackendHealthUi.Checking,
                    border = BorderStroke(1.dp, colorScheme.outline),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("check_health_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.HealthAndSafety,
                        contentDescription = null,
                        tint = StatusOnline,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.checkHealthLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onSyncManifest,
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("sync_manifest_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.syncManifestLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanProviderRow(
    item: ProviderItemUi,
    onToggleEnabled: () -> Unit,
    onSetActive: () -> Unit
) {
    val provider = item.entity
    val isEnabled = !provider.disabled
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        color = colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (provider.isActive) colorScheme.primary else colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("provider_card_${provider.value}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = provider.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = if (isEnabled) TextPrimary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (provider.isActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = strings.activeLabel,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = strings.activeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary
                        )
                    }
                } else if (isEnabled) {
                    OutlinedButton(
                        onClick = onSetActive,
                        border = BorderStroke(1.dp, colorScheme.outline),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("provider_activate_${provider.value}")
                    ) {
                        Text(
                            text = strings.useSource,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                }

                Switch(
                    checked = isEnabled,
                    onCheckedChange = { onToggleEnabled() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = TextPrimary,
                        checkedTrackColor = colorScheme.primary,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = colorScheme.surfaceVariant,
                        uncheckedBorderColor = colorScheme.outline
                    ),
                    modifier = Modifier.testTag("provider_switch_${provider.value}")
                )
            }
        }
    }
}

@Composable
private fun BaseApiUrlDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onResetDefault: () -> Unit
) {
    var urlText by remember(currentUrl) { mutableStateOf(currentUrl) }
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = strings.editBaseUrlTitle,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = StreamApiService.DEFAULT_BASE_API_URL,
                            color = TextMuted
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colorScheme.background,
                        unfocusedContainerColor = colorScheme.background,
                        focusedBorderColor = colorScheme.primary,
                        unfocusedBorderColor = colorScheme.outline,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("base_api_url_input")
                )
                TextButton(
                    onClick = onResetDefault,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(text = strings.resetDefaultLabel, color = colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(urlText) },
                enabled = urlText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
            ) {
                Text(text = strings.confirmAction, color = TextPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = strings.cancelAction, color = TextSecondary)
            }
        }
    )
}

@Composable
private fun ManifestImportDialog(
    onDismiss: () -> Unit,
    onImportUrl: (String) -> Unit,
    onImportJson: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val isJsonInput = inputText.trim().startsWith("[")
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = strings.importManifest,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = "${StreamApiService.DEFAULT_BASE_API_URL}/manifest.json",
                        color = TextMuted
                    )
                },
                minLines = 3,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colorScheme.background,
                    unfocusedContainerColor = colorScheme.background,
                    focusedBorderColor = colorScheme.primary,
                    unfocusedBorderColor = colorScheme.outline,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manifest_import_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isJsonInput) onImportJson(inputText) else onImportUrl(inputText)
                },
                enabled = inputText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
            ) {
                Text(text = strings.confirmAction, color = TextPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = strings.cancelAction, color = TextSecondary)
            }
        }
    )
}
