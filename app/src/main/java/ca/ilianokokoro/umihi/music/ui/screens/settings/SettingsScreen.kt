package ca.ilianokokoro.umihi.music.ui.screens.settings

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository.PreferenceKeys
import ca.ilianokokoro.umihi.music.ui.components.ErrorMessage
import ca.ilianokokoro.umihi.music.ui.components.LoadingAnimation
import ca.ilianokokoro.umihi.music.ui.components.ScreenHeader
import ca.ilianokokoro.umihi.music.ui.navigation.LocalBottomContentPadding
import ca.ilianokokoro.umihi.music.ui.navigation.viewmodels.SharedViewModel
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.AccountSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.AppInfoSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.CacheManagementSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.DataAndStorageSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.DiagnosticsSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.GeneralSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.PlaybackSection
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.SettingsOverlays
import ca.ilianokokoro.umihi.music.ui.screens.settings.sections.UpdatesSection

@Composable
fun SettingsScreen(
    openAuthScreen: () -> Unit,
    onBack: () -> Unit,
    application: Application,
    sharedViewModel: SharedViewModel,
    settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(sharedViewModel, application)
    )
) {
    val uiState = settingsViewModel.uiState.collectAsStateWithLifecycle().value

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                settingsViewModel.getSettings()
                settingsViewModel.getHiddenPlaylists()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> settingsViewModel.onDownloadFolderPicked(uri) }
    val exportBackupPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> settingsViewModel.exportBackup(uri) }
    val importBackupPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> settingsViewModel.importBackup(uri) }

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    ScreenHeader(
                        title = stringResource(R.string.settings),
                        onBack = onBack
                    )
                },
                scrollBehavior = scrollBehavior
            )
        },
        contentWindowInsets = WindowInsets(0.dp)
    ) { paddingValues ->
        when (val screenState = uiState.screenState) {
            ScreenState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingAnimation()
                }
            }

            is ScreenState.Error -> {
                ErrorMessage(
                    ex = screenState.exception,
                    onRetry = settingsViewModel::getSettings
                )
            }

            is ScreenState.Success -> {
                val settings = screenState.settings

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = paddingValues.calculateTopPadding() + 8.dp,
                            bottom = LocalBottomContentPadding.current + paddingValues.calculateBottomPadding()
                        ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AppInfoSection()

                    DiagnosticsSection(
                        onShowLogs = { settingsViewModel.updateShowDiagnosticsLogsSheet(true) }
                    )

                    AccountSection(
                        isLoggedIn = settingsViewModel.isLoggedIn(),
                        onLogOut = settingsViewModel::logOut,
                        onLogIn = openAuthScreen,
                        onClearLoginInfo = { settingsViewModel.updateShowLoginClearConfirm(true) }
                    )

                    GeneralSection(
                        settings = settings,
                        onOpenThemeSelector = { settingsViewModel.updateShowThemeSelectorSheet(true) },
                        onOpenHiddenPlaylists = { settingsViewModel.updateShowHiddenPlaylistsSheet(true) },
                        onToggleKeepScreenOn = settingsViewModel::updateKeepScreenOnSetting,
                        onToggleSendPlaybackData = {
                            settingsViewModel.updateSetting(PreferenceKeys.SEND_PLAYBACK_DATA, it)
                        },
                        onClearHistory = settingsViewModel::clearHistory
                    )

                    PlaybackSection(
                        application = application,
                        settings = settings,
                        onOpenAudioQuality = { settingsViewModel.updateShowAudioQualitySheet(true) },
                        onToggleSkipSilence = settingsViewModel::updateSkipSilenceSetting,
                        onToggleAudioOffload = settingsViewModel::updateAudioOffloadSetting
                    )

                    DataAndStorageSection(
                        application = application,
                        settings = settings,
                        uiState = uiState,
                        onToggleOfflineMode = settingsViewModel::updateOfflineModeSetting,
                        onToggleDownloadOnMetered = {
                            settingsViewModel.updateSetting(PreferenceKeys.DOWNLOAD_ON_METERED, it)
                        },
                        onToggleAutoSyncDownloads = {
                            settingsViewModel.updateSetting(PreferenceKeys.AUTO_SYNC_DOWNLOADS, it)
                        },
                        onOpenDownloadLocation = { settingsViewModel.updateShowDownloadLocationDialog(true) },
                        onOpenDeleteDownloadsConfirm = { settingsViewModel.updateShowDownloadDeleteConfirm(true) },
                        onExportBackup = { exportBackupPicker.launch("umihi-music-backup.json") },
                        onImportBackup = { importBackupPicker.launch(arrayOf("application/json")) }
                    )

                    CacheManagementSection(
                        application = application,
                        settings = settings,
                        uiState = uiState,
                        onOpenCacheSizeInput = { type ->
                            settingsViewModel.updateShowCacheSizeInputSheet(true, type)
                        },
                        onOpenCacheClearConfirm = { settingsViewModel.updateShowCacheClearConfirm(true) }
                    )

                    UpdatesSection(
                        settings = settings,
                        onCheckForUpdates = settingsViewModel::checkForUpdates,
                        onToggleAutoUpdate = {
                            settingsViewModel.updateSetting(PreferenceKeys.AUTO_UPDATE, it)
                        },
                        onOpenUpdateChannel = { settingsViewModel.updateShowUpdateChannelSheet(true) }
                    )

                    SettingsOverlays(
                        application = application,
                        settings = settings,
                        uiState = uiState,
                        settingsViewModel = settingsViewModel,
                        onLaunchFolderPicker = { location -> folderPicker.launch(location) }
                    )
                }
            }
        }
    }
}
