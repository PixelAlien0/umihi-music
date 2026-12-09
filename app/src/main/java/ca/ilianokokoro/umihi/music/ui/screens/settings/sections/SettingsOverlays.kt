package ca.ilianokokoro.umihi.music.ui.screens.settings.sections

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.DiagnosticLog
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.ui.components.bottomsheet.AudioQualityBottomSheet
import ca.ilianokokoro.umihi.music.ui.components.bottomsheet.CacheSizeInputBottomSheet
import ca.ilianokokoro.umihi.music.ui.components.bottomsheet.DiagnosticsLogBottomSheet
import ca.ilianokokoro.umihi.music.ui.components.bottomsheet.HiddenPlaylistsBottomSheet
import ca.ilianokokoro.umihi.music.ui.components.bottomsheet.ThemeSelectorBottomSheet
import ca.ilianokokoro.umihi.music.ui.components.bottomsheet.UpdateChannelBottomSheet
import ca.ilianokokoro.umihi.music.ui.components.dialog.ConfirmDialog
import ca.ilianokokoro.umihi.music.ui.components.dialog.DownloadLocationDialog
import ca.ilianokokoro.umihi.music.ui.screens.settings.CacheType
import ca.ilianokokoro.umihi.music.ui.screens.settings.SettingsState
import ca.ilianokokoro.umihi.music.ui.screens.settings.SettingsViewModel

@Composable
fun SettingsOverlays(
    application: Application,
    settings: UmihiSettings,
    uiState: SettingsState,
    settingsViewModel: SettingsViewModel,
    onLaunchFolderPicker: (Uri?) -> Unit,
) {
    if (uiState.showThemeSelectorSheet) {
        ThemeSelectorBottomSheet(
            selectedOption = settings.themeMode,
            onChange = {
                settingsViewModel.updateSetting(
                    PreferenceKeys.THEME_MODE,
                    it.name
                )
            },
            onClose = {
                settingsViewModel.updateShowThemeSelectorSheet(false)
            }
        )
    } else if (uiState.showAudioQualitySheet) {
        AudioQualityBottomSheet(
            selectedOption = settings.audioQuality,
            onChange = {
                settingsViewModel.updateSetting(
                    PreferenceKeys.AUDIO_QUALITY,
                    it.name
                )
            },
            onClose = {
                settingsViewModel.updateShowAudioQualitySheet(false)
            }
        )
    } else if (uiState.showUpdateChannelSheet) {
        UpdateChannelBottomSheet(
            selectedOption = settings.updateChannel,
            onChange = {
                settingsViewModel.updateSetting(
                    PreferenceKeys.UPDATE_CHANNEL,
                    it.toString()
                )
            },
            onClose = {
                settingsViewModel.updateShowUpdateChannelSheet(false)
            }
        )
    } else if (uiState.showDownloadDeleteConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.download_clear_confirm_title),
            text = stringResource(R.string.download_clear_confirm_text),
            onConfirm = {
                settingsViewModel.clearDownloads()
                settingsViewModel.updateShowDownloadDeleteConfirm(false)
            },
            onDismiss = {
                settingsViewModel.updateShowDownloadDeleteConfirm(false)
            }
        )
    } else if (uiState.showCacheSizeInputSheet) {
        val initialSize = when (uiState.cacheTypeForInput) {
            CacheType.AUDIO -> settings.exoPlayerCacheSizeMB
            CacheType.THUMBNAIL -> settings.thumbnailCacheSizeMB
        }
        CacheSizeInputBottomSheet(
            cacheType = uiState.cacheTypeForInput,
            initialSizeMB = initialSize,
            onConfirm = { sizeMB ->
                settingsViewModel.saveCacheSize(
                    sizeMB,
                    uiState.cacheTypeForInput
                )
            }
        )
    } else if (uiState.showCacheClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.clear_cache),
            text = stringResource(R.string.clear_cache_message),
            onConfirm = {
                settingsViewModel.clearCache()
                settingsViewModel.updateShowCacheClearConfirm(false)
            },
            onDismiss = {
                settingsViewModel.updateShowCacheClearConfirm(false)
            }
        )
    } else if (uiState.showLoginClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.clear_login_info),
            text = stringResource(R.string.clear_login_confirm_message),
            onConfirm = {
                settingsViewModel.clearLogins()
                settingsViewModel.updateShowLoginClearConfirm(false)
            },
            onDismiss = {
                settingsViewModel.updateShowLoginClearConfirm(false)
            }
        )
    } else if (uiState.showHiddenPlaylistsSheet) {
        HiddenPlaylistsBottomSheet(
            playlists = uiState.hiddenPlaylists,
            onUnhidePlaylist = { settingsViewModel.unhidePlaylist(it) },
            onDismiss = { settingsViewModel.updateShowHiddenPlaylistsSheet(false) }
        )
    } else if (uiState.showDiagnosticsLogsSheet) {
        DiagnosticsLogBottomSheet(
            onExport = { DiagnosticLog.share(application) },
            onClear = { DiagnosticLog.clear() },
            onDismiss = {
                settingsViewModel.updateShowDiagnosticsLogsSheet(false)
            }
        )
    } else if (uiState.showDownloadLocationDialog) {
        DownloadLocationDialog(
            onConfirm = {
                onLaunchFolderPicker(settings.downloadLocation)
                settingsViewModel.updateShowDownloadLocationDialog(false)
            },
            onReset = {
                settingsViewModel.resetDownloadLocation()
                settingsViewModel.updateShowDownloadLocationDialog(false)
            },
            onDismiss = {
                settingsViewModel.updateShowDownloadLocationDialog(false)
            }
        )
    }
}
