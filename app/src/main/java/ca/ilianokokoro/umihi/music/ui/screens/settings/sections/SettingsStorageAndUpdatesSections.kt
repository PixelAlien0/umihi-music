package ca.ilianokokoro.umihi.music.ui.screens.settings.sections

import android.app.Application
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ca.ilianokokoro.umihi.music.BuildConfig
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.helpers.UmihiHelper.usedFraction
import ca.ilianokokoro.umihi.music.extensions.folderDisplayPath
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.ui.icons.autorenew
import ca.ilianokokoro.umihi.music.ui.icons.cloud_download
import ca.ilianokokoro.umihi.music.ui.icons.cloud_off
import ca.ilianokokoro.umihi.music.ui.icons.delete
import ca.ilianokokoro.umihi.music.ui.icons.folder
import ca.ilianokokoro.umihi.music.ui.icons.image
import ca.ilianokokoro.umihi.music.ui.icons.memory
import ca.ilianokokoro.umihi.music.ui.icons.system_update
import ca.ilianokokoro.umihi.music.ui.icons.update
import ca.ilianokokoro.umihi.music.ui.screens.settings.CacheType
import ca.ilianokokoro.umihi.music.ui.screens.settings.SettingsState
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.BooleanSettingItem
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingSpacer
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingsItem
import ca.ilianokokoro.umihi.music.ui.screens.settings.components.SettingsSection

@Composable
fun DataAndStorageSection(
    application: Application,
    settings: UmihiSettings,
    uiState: SettingsState,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleDownloadOnMetered: (Boolean) -> Unit,
    onToggleAutoSyncDownloads: (Boolean) -> Unit,
    onOpenDownloadLocation: () -> Unit,
    onOpenDeleteDownloadsConfirm: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.data_and_storage)
    ) {
        BooleanSettingItem(
            title = stringResource(R.string.offline_mode_title),
            subtitle = stringResource(R.string.offline_mode_description),
            leadingIcon = cloud_off,
            value = settings.offlineMode,
            onToggle = onToggleOfflineMode
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.download_on_metered_title),
            subtitle = stringResource(R.string.download_on_metered_description),
            leadingIcon = cloud_download,
            value = settings.downloadOnMetered,
            onToggle = onToggleDownloadOnMetered
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.auto_sync_downloads_title),
            subtitle = stringResource(R.string.auto_sync_downloads_description),
            leadingIcon = autorenew,
            value = settings.autoSyncDownloads,
            onToggle = onToggleAutoSyncDownloads
        )
        SettingSpacer()
        val downloadLocation =
            runCatching { settings.downloadLocation?.folderDisplayPath() }.getOrNull()
                ?: stringResource(R.string.internal)
        SettingsItem(
            title = stringResource(R.string.change_download_location),
            subtitle = if (uiState.isMovingDownloads) {
                stringResource(R.string.moving_downloads)
            } else {
                stringResource(
                    R.string.current_location,
                    downloadLocation
                )
            },
            leadingIcon = folder,
            indeterminateProgress = uiState.isMovingDownloads,
            enabled = !uiState.isMovingDownloads,
            onClick = onOpenDownloadLocation
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.delete_downloads),
            subtitle = stringResource(
                R.string.downloads_audio_used,
                Formatter.formatShortFileSize(
                    application,
                    uiState.downloadsUsage.audioBytes
                )
            ) + " ${stringResource(R.string.dot)} " + stringResource(
                R.string.downloads_images_used,
                Formatter.formatShortFileSize(
                    application,
                    uiState.downloadsUsage.imageBytes
                )
            ),
            leadingIcon = delete,
            onClick = onOpenDeleteDownloadsConfirm
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.export_backup),
            subtitle = stringResource(R.string.export_backup_description),
            leadingIcon = folder,
            onClick = onExportBackup
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.import_backup),
            subtitle = stringResource(R.string.import_backup_description),
            leadingIcon = folder,
            onClick = onImportBackup
        )
    }
}

@Composable
fun CacheManagementSection(
    application: Application,
    settings: UmihiSettings,
    uiState: SettingsState,
    onOpenCacheSizeInput: (CacheType) -> Unit,
    onOpenCacheClearConfirm: () -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.cache_management)
    ) {
        SettingsItem(
            title = stringResource(R.string.exoplayer_cache_title),
            subtitle = stringResource(
                R.string.cache_used_state,
                Formatter.formatShortFileSize(
                    application,
                    uiState.audioCacheUsed
                ),
                settings.exoPlayerCacheSizeMB
            ),
            leadingIcon = memory,
            progress = usedFraction(
                usedBytes = uiState.audioCacheUsed,
                limitMB = settings.exoPlayerCacheSizeMB
            ),
            onClick = { onOpenCacheSizeInput(CacheType.AUDIO) }
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.thumbnail_cache_title),
            subtitle = stringResource(
                R.string.cache_used_state,
                Formatter.formatShortFileSize(
                    application,
                    uiState.thumbnailCacheUsed
                ),
                settings.thumbnailCacheSizeMB
            ),
            leadingIcon = image,
            progress = usedFraction(
                usedBytes = uiState.thumbnailCacheUsed,
                limitMB = settings.thumbnailCacheSizeMB
            ),
            onClick = { onOpenCacheSizeInput(CacheType.THUMBNAIL) }
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.clear_cache),
            subtitle = stringResource(R.string.clear_cache_message),
            leadingIcon = delete,
            onClick = onOpenCacheClearConfirm
        )
    }
}

@Composable
fun UpdatesSection(
    settings: UmihiSettings,
    onCheckForUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onOpenUpdateChannel: () -> Unit,
) {
    if (!BuildConfig.UPDATER_ENABLED) {
        return
    }

    SettingsSection(
        title = stringResource(R.string.updates)
    ) {
        SettingsItem(
            title = stringResource(R.string.check_for_updates),
            subtitle = stringResource(R.string.check_update_setting_description),
            leadingIcon = update,
            onClick = onCheckForUpdates
        )
        SettingSpacer()
        BooleanSettingItem(
            title = stringResource(R.string.auto_update_title),
            subtitle = stringResource(R.string.auto_update_subtitle),
            leadingIcon = autorenew,
            value = settings.updateChecking,
            onToggle = onToggleAutoUpdate
        )
        SettingSpacer()
        SettingsItem(
            title = stringResource(R.string.change_update_channel),
            subtitle = stringResource(
                R.string.current_update_channel_body,
                settings.updateChannel
            ),
            leadingIcon = system_update,
            onClick = onOpenUpdateChannel
        )
    }
}
