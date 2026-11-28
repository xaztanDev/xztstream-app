package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.DefaultStreamQuality
import com.example.data.preferences.LocalAccount
import com.example.data.preferences.ThemeAccent
import com.example.provider.ProviderStepStatus
import com.example.provider.ProviderSuiteReport
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PendingDestructiveAction {
    CLEAR_HISTORY,
    CLEAR_WATCHLIST,
    RESET_CACHE
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showAccountDialog by remember { mutableStateOf(false) }
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var pendingDestructive by remember { mutableStateOf<PendingDestructiveAction?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val json = viewModel.buildBackupJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output stream")
                }
            }.onSuccess {
                viewModel.notifyBackupExported(true)
            }.onFailure { err ->
                viewModel.notifyBackupExported(false, err.localizedMessage)
            }
        }
    }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Cannot read selected file")
                }
            }.onSuccess { rawJson ->
                viewModel.restoreFromJson(rawJson)
            }.onFailure { err ->
                viewModel.notifyBackupExported(false, err.localizedMessage)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("settings_screen")
    ) {
        Text(
            text = strings.settingsTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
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
                    .padding(horizontal = 16.dp, vertical = 4.dp)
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
                        onClick = { viewModel.dismissBanner() },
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Account Section
            item(key = "section_account") {
                SettingsSectionBlock(title = strings.sectionAccount) {
                    val account = settings.activeAccount
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.primary.copy(alpha = 0.16f))
                                    .border(1.dp, colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (account != null) {
                                    Text(
                                        text = account.name.take(2).uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.AccountCircle,
                                        contentDescription = null,
                                        tint = TextSecondary
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = account?.name ?: strings.guestMode,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = account?.handle ?: strings.guestSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showAccountDialog = true },
                                border = BorderStroke(1.dp, colorScheme.outline),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_switch_account_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = null,
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (account != null) strings.switchAccount else strings.signInAction,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                            }

                            if (account != null) {
                                OutlinedButton(
                                    onClick = { showSignOutDialog = true },
                                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_sign_out_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = strings.signOut,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Appearance & Language Section
            item(key = "section_appearance") {
                SettingsSectionBlock(title = strings.sectionAppearance) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = strings.languageLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppLanguage.entries.forEach { lang ->
                                    val selected = settings.language == lang
                                    ChoiceChipButton(
                                        label = lang.label,
                                        selected = selected,
                                        onClick = { viewModel.setLanguage(lang) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_lang_${lang.code}")
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colorScheme.outline)

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = strings.themeColorLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ThemeAccent.entries.forEach { accent ->
                                    val selected = settings.themeAccent == accent
                                    val swatchColor = Color(accent.hex)
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { viewModel.setThemeAccent(accent) }
                                            .padding(vertical = 4.dp)
                                            .testTag("settings_accent_${accent.name}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(swatchColor)
                                                .border(
                                                    width = if (selected) 2.5.dp else 1.dp,
                                                    color = if (selected) TextPrimary else colorScheme.outline,
                                                    shape = CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = TextPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (settings.language == AppLanguage.INDONESIAN) {
                                                accent.labelId.substringBefore(" ")
                                            } else {
                                                accent.labelEn.substringBefore(" ")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) TextPrimary else TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = colorScheme.outline)

                        SettingsToggleRow(
                            title = strings.pureOledLabel,
                            subtitle = strings.pureOledSubtitle,
                            checked = settings.pureOledBlack,
                            onCheckedChange = { viewModel.setPureOledBlack(it) },
                            testTag = "settings_oled_switch"
                        )
                    }
                }
            }

            // 3. Playback & Network Section
            item(key = "section_playback") {
                SettingsSectionBlock(title = strings.sectionPlayback) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = strings.defaultQualityLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DefaultStreamQuality.entries.forEach { quality ->
                                    ChoiceChipButton(
                                        label = quality.label,
                                        selected = settings.defaultQuality == quality,
                                        onClick = { viewModel.setDefaultQuality(quality) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_quality_${quality.name}")
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colorScheme.outline)

                        SettingsToggleRow(
                            title = strings.autoResumeLabel,
                            subtitle = strings.autoResumeSubtitle,
                            checked = settings.autoResumeEnabled,
                            onCheckedChange = { viewModel.setAutoResumeEnabled(it) },
                            testTag = "settings_auto_resume_switch"
                        )

                        HorizontalDivider(color = colorScheme.outline)

                        SettingsToggleRow(
                            title = strings.subtitlesDefaultLabel,
                            subtitle = strings.subtitlesDefaultSubtitle,
                            checked = settings.subtitlesDefaultOn,
                            onCheckedChange = { viewModel.setSubtitlesDefaultOn(it) },
                            testTag = "settings_subtitles_switch"
                        )

                        HorizontalDivider(color = colorScheme.outline)

                        SettingsToggleRow(
                            title = strings.wifiOnlyLabel,
                            subtitle = strings.wifiOnlySubtitle,
                            checked = settings.wifiOnlyStreaming,
                            onCheckedChange = { viewModel.setWifiOnlyStreaming(it) },
                            testTag = "settings_wifi_only_switch"
                        )
                    }
                }
            }

            // 4. Backup & App Data Section
            item(key = "section_backup") {
                SettingsSectionBlock(title = strings.sectionBackupData) {
                    Column {
                        SettingsActionRow(
                            icon = Icons.Default.Backup,
                            title = strings.exportBackupLabel,
                            subtitle = strings.exportBackupSubtitle,
                            onClick = {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                exportBackupLauncher.launch("xztstream_backup_$stamp.json")
                            },
                            testTag = "settings_export_backup"
                        )
                        HorizontalDivider(color = colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Default.Restore,
                            title = strings.restoreBackupLabel,
                            subtitle = strings.restoreBackupSubtitle,
                            onClick = {
                                restoreBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            testTag = "settings_restore_backup"
                        )
                        HorizontalDivider(color = colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Default.DeleteSweep,
                            title = strings.clearHistoryLabel,
                            subtitle = "${uiState.progressCount}",
                            onClick = { pendingDestructive = PendingDestructiveAction.CLEAR_HISTORY },
                            testTag = "settings_clear_history"
                        )
                        HorizontalDivider(color = colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Default.BookmarkRemove,
                            title = strings.clearWatchlistLabel,
                            subtitle = "${uiState.watchlistCount}",
                            onClick = { pendingDestructive = PendingDestructiveAction.CLEAR_WATCHLIST },
                            testTag = "settings_clear_watchlist"
                        )
                        HorizontalDivider(color = colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Default.Refresh,
                            title = strings.resetCacheLabel,
                            subtitle = "${uiState.catalogCount}",
                            onClick = { pendingDestructive = PendingDestructiveAction.RESET_CACHE },
                            testTag = "settings_reset_cache"
                        )
                        HorizontalDivider(color = colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Default.VerifiedUser,
                            title = strings.sourceDiagnosticsLabel,
                            subtitle = strings.sourceDiagnosticsSubtitle,
                            onClick = { viewModel.runSourceDiagnostics() },
                            testTag = "settings_source_diagnostics"
                        )
                    }
                }
            }

            // 5. About Section
            item(key = "section_about") {
                SettingsSectionBlock(title = strings.sectionAbout) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "XZTstream",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${strings.appVersionLabel} v0.0.0.0",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showAccountDialog) {
        SwitchAccountDialog(
            accounts = settings.savedAccounts,
            activeAccountId = settings.activeAccount?.id,
            onSelect = { accountId ->
                viewModel.switchAccount(accountId)
                showAccountDialog = false
            },
            onOpenAdd = {
                showAccountDialog = false
                showAddAccountDialog = true
            },
            onDismiss = { showAccountDialog = false }
        )
    }

    if (showAddAccountDialog) {
        AddAccountDialog(
            onConfirm = { name, handle ->
                viewModel.addAndSwitchAccount(name, handle)
                showAddAccountDialog = false
            },
            onDismiss = { showAddAccountDialog = false }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            containerColor = colorScheme.surface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(text = strings.signOut) },
            text = {
                Text(
                    text = if (settings.language == AppLanguage.INDONESIAN) {
                        "Anda akan keluar dari akun aktif. Daftar tonton dan riwayat lokal tetap tersimpan."
                    } else {
                        "Sign out of the active profile? Your local watchlist and progress remain saved."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.signOut()
                        showSignOutDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
                ) {
                    Text(text = strings.signOut, color = TextPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) {
                    Text(text = strings.cancelAction, color = TextSecondary)
                }
            }
        )
    }

    pendingDestructive?.let { action ->
        val actionTitle = when (action) {
            PendingDestructiveAction.CLEAR_HISTORY -> strings.clearHistoryLabel
            PendingDestructiveAction.CLEAR_WATCHLIST -> strings.clearWatchlistLabel
            PendingDestructiveAction.RESET_CACHE -> strings.resetCacheLabel
        }
        AlertDialog(
            onDismissRequest = { pendingDestructive = null },
            containerColor = colorScheme.surface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(text = actionTitle) },
            text = {
                Text(
                    text = if (settings.language == AppLanguage.INDONESIAN) {
                        "Lanjutkan tindakan ini?"
                    } else {
                        "Proceed with this action?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (action) {
                            PendingDestructiveAction.CLEAR_HISTORY -> viewModel.clearPlaybackHistory()
                            PendingDestructiveAction.CLEAR_WATCHLIST -> viewModel.clearWatchlist()
                            PendingDestructiveAction.RESET_CACHE -> viewModel.resetCatalogCache()
                        }
                        pendingDestructive = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colorScheme.primary)
                ) {
                    Text(text = strings.confirmAction, color = TextPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDestructive = null }) {
                    Text(text = strings.cancelAction, color = TextSecondary)
                }
            }
        )
    }

    if (uiState.isRunningDiagnostics || uiState.diagnosticsReport != null) {
        SourceDiagnosticsDialog(
            isRunning = uiState.isRunningDiagnostics,
            report = uiState.diagnosticsReport,
            onDismiss = { viewModel.dismissDiagnostics() }
        )
    }
}

@Composable
private fun SettingsSectionBlock(
    title: String,
    content: @Composable () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            color = colorScheme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
private fun ChoiceChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = if (selected) colorScheme.primary else colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (selected) colorScheme.primary else colorScheme.outline),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextPrimary,
                checkedTrackColor = colorScheme.primary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = colorScheme.surfaceVariant,
                uncheckedBorderColor = colorScheme.outline
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .minimumInteractiveComponentSize()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SwitchAccountDialog(
    accounts: List<LocalAccount>,
    activeAccountId: String?,
    onSelect: (String) -> Unit,
    onOpenAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text(text = strings.switchAccount) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { account ->
                    val selected = account.id == activeAccountId
                    Surface(
                        color = if (selected) colorScheme.surfaceVariant else colorScheme.background,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) colorScheme.primary else colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(account.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = account.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = account.handle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = strings.activeLabel,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onOpenAdd,
                    border = BorderStroke(1.dp, colorScheme.outline),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = strings.addAccount, color = TextPrimary)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = strings.cancelAction, color = TextSecondary)
            }
        }
    )
}

@Composable
private fun AddAccountDialog(
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text(text = strings.addAccount) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text(text = "Nama / Name", color = TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colorScheme.background,
                        unfocusedContainerColor = colorScheme.background,
                        focusedBorderColor = colorScheme.primary,
                        unfocusedBorderColor = colorScheme.outline,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it },
                    singleLine = true,
                    placeholder = { Text(text = "@username", color = TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colorScheme.background,
                        unfocusedContainerColor = colorScheme.background,
                        focusedBorderColor = colorScheme.primary,
                        unfocusedBorderColor = colorScheme.outline,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, handle) },
                enabled = name.isNotBlank(),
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
private fun SourceDiagnosticsDialog(
    isRunning: Boolean,
    report: ProviderSuiteReport?,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = strings.sourceDiagnosticsLabel,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            if (isRunning || report == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    CircularProgressIndicator(
                        color = colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(text = "XZTstream...", color = TextSecondary)
                }
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${report.passedProviders}/${report.reports.size} OK • ${report.totalDurationMs}ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (report.failedProviders == 0) StatusOnline else colorScheme.primary
                    )
                    report.reports.forEach { item ->
                        Surface(
                            color = colorScheme.background,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.providerName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "${item.passedCount}/${item.steps.size} • ${item.totalDurationMs}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.isOverallPassed) StatusOnline else colorScheme.primary
                                    )
                                }
                                item.steps.forEach { step ->
                                    val dotColor = when (step.status) {
                                        ProviderStepStatus.PASSED -> StatusOnline
                                        ProviderStepStatus.FAILED -> colorScheme.primary
                                        ProviderStepStatus.SKIPPED -> StatusOffline
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Text(
                                            text = "${step.step.label}: ${step.detail.ifBlank { step.status.name }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = strings.confirmAction, color = colorScheme.primary)
            }
        }
    )
}

