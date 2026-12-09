package ca.ilianokokoro.umihi.music.ui.screens.playlist


import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.work.WorkInfo
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.core.appContainer
import ca.ilianokokoro.umihi.music.core.helpers.ConnectivityHelper
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printd
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.core.managers.PlayerManager
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalPlaylistDataSource
import ca.ilianokokoro.umihi.music.data.repositories.DatastoreRepository
import ca.ilianokokoro.umihi.music.data.repositories.DownloadRepository
import ca.ilianokokoro.umihi.music.data.repositories.PlaylistRepository
import ca.ilianokokoro.umihi.music.models.Playlist
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.PlaylistType
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.enums.PlaylistSortOrder
import ca.ilianokokoro.umihi.music.models.enums.Privacy
import ca.ilianokokoro.umihi.music.ui.navigation.viewmodels.SharedViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

class PlaylistViewModel(
    private val playlistInfo: PlaylistInfo,
    private val sharedViewModel: SharedViewModel,
    private val application: Application,
    private val playlistRepository: PlaylistRepository,
    private val localPlaylistRepository: LocalPlaylistDataSource,
    private val datastoreRepository: DatastoreRepository,
    private val downloadRepository: DownloadRepository,
) :
    AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        PlaylistState(
            screenState = ScreenState.Loading(playlistInfo)
        )
    )
    val uiState = _uiState.asStateFlow()

    val isUserEditablePlaylist: Boolean
        get() = playlistInfo.type == PlaylistType.CREATED_BY_USER || playlistInfo.isLocalPlaylist

    fun setSortOrder(order: PlaylistSortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun showSearch() {
        _uiState.update { it.copy(showingSearch = true) }
    }

    fun hideSearch() {
        _uiState.update { it.copy(showingSearch = false, searchQuery = "") }
    }

    fun setOptionsExtended(extended: Boolean) {
        _uiState.update { it.copy(optionsExtended = extended) }
    }

    init {
        observeSongDownloads()
        observeLoginState()
        viewModelScope.launch {
            getPlaylistInfoAsync()
            downloadPlaylistIfNeeded()
            observerDownloadJob()
        }
    }

    private fun observeLoginState() {
        viewModelScope.launch {
            datastoreRepository.cookies.collect { cookies ->
                _uiState.update { it.copy(isLoggedIn = cookies.isNotEmpty()) }
            }
        }
    }

    private fun observeSongDownloads() {
        viewModelScope.launch {
            localPlaylistRepository.observePlaylistById(playlistInfo.id).collect { localPlaylist ->
                if (localPlaylist != null) {
                    _uiState.update { currentState ->
                        val screenState = currentState.screenState
                        if (screenState is ScreenState.Success) {
                            currentState.copy(
                                screenState = screenState.copy(
                                    playlist = updatePlaylistFrom(
                                        screenState.playlist,
                                        localPlaylist
                                    )
                                )
                            )
                        } else {
                            currentState
                        }
                    }
                }
            }

        }
    }

    suspend fun observerDownloadJob() {
        val playlist = getPlaylist() ?: return
        val existingJobFlow = downloadRepository.getExistingJobFlow(playlist)

        existingJobFlow.collect { workInfos ->
            val workInfo = workInfos.firstOrNull() ?: return@collect

            _uiState.update {
                it.copy(
                    isDownloading =
                        workInfo.state == WorkInfo.State.ENQUEUED ||
                                workInfo.state == WorkInfo.State.RUNNING ||
                                workInfo.state == WorkInfo.State.BLOCKED
                )
            }

            when (workInfo.state) {
                WorkInfo.State.SUCCEEDED -> {
                    printd("Download finished for ${playlist.info.title}")
                }

                WorkInfo.State.FAILED,
                WorkInfo.State.CANCELLED -> {
                    printd("Download failed or cancelled for ${playlist.info.title}")
                }

                else -> {}
            }
        }
    }

    fun refreshPlaylistInfo() {
        viewModelScope.launch {
            _uiState.update {
                _uiState.value.copy(
                    isRefreshing = true
                )
            }
            getPlaylistInfoAsync()
            _uiState.update {
                _uiState.value.copy(
                    isRefreshing = false
                )
            }
        }

    }

    fun getPlaylistInfo() {
        viewModelScope.launch {
            getPlaylistInfoAsync()
        }
    }

    fun playPlaylist(startingSong: Song? = null) {
        val playlist = getPlaylist() ?: return
        val sortedSongs = _uiState.value.sortOrder.sort(playlist.songs)
        val sortedPlaylist = playlist.copy(songs = sortedSongs)
        viewModelScope.launch {
            PlayerManager.playPlaylist(
                sortedPlaylist,
                startingSong?.let { sortedSongs.indexOf(it) } ?: 0
            )
        }
    }

    fun shufflePlaylist() {
        val playlist = getPlaylist() ?: return
        viewModelScope.launch {
            PlayerManager.shufflePlaylist(playlist)
        }
    }

    fun downloadPlaylist() {
        val playlist = getPlaylist() ?: return
        viewModelScope.launch {
            if (playlist.downloaded) {
                return@launch
            }

            val settings = datastoreRepository.getSettings()
            downloadRepository.downloadPlaylist(playlist, settings.downloadOnMetered)
        }
    }

    private fun downloadPlaylistIfNeeded() {
        viewModelScope.launch {
            val settings = datastoreRepository.getSettings()
            if (!settings.autoSyncDownloads || settings.offlineMode) {
                return@launch
            }
            if (!settings.downloadOnMetered && ConnectivityHelper.isMeteredNetwork(application)) {
                return@launch
            }
            val localPlaylist = localPlaylistRepository
                .getPlaylistById(playlistInfo.id)
                ?: return@launch
            if (localPlaylist.info.shouldBeDownloaded &&
                localPlaylist.songs.any { it.isAvailable && !it.downloaded }
            ) {
                downloadPlaylist()
            }
        }
    }

    fun editPlaylist(title: String, description: String, privacy: Privacy) {
        viewModelScope.launch {
            try {
                if (playlistInfo.isLocalPlaylist) {
                    playlistRepository.updateLocalPlaylistTitle(playlistInfo.id, title)
                    _uiState.update { current ->
                        val screen = current.screenState
                        if (screen is ScreenState.Success) {
                            current.copy(
                                screenState = screen.copy(
                                    playlist = screen.playlist.copy(
                                        info = screen.playlist.info.copy(title = title).apply {
                                            songCount = screen.playlist.info.songCount
                                        }
                                    )
                                )
                            )
                        } else current
                    }
                    sharedViewModel.requestPlaylistRefresh()
                    return@launch
                }

                val settings = datastoreRepository.getSettings()
                if (settings.cookies.isEmpty()) {
                    throw Exception(application.getString(R.string.failed_get_to_login_cookies))
                }
                playlistRepository.edit(
                    playlistId = playlistInfo.id,
                    settings = settings,
                    title = title,
                    description = description,
                    privacy = privacy,
                ).collect { apiResult ->
                    if (apiResult is ApiResult.Success) {
                        sharedViewModel.requestPlaylistRefresh()
                        getPlaylistInfoAsync()
                    }
                }
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
            }
        }
    }

    fun clearHistory(onBack: () -> Unit) {
        viewModelScope.launch {
            playlistRepository.clearHistory()
            sharedViewModel.requestPlaylistRefresh()
            onBack()
        }
    }

    fun deletePlaylist(onBack: () -> Unit) {
        viewModelScope.launch {
            try {
                if (playlistInfo.isLocalPlaylist) {
                    playlistRepository.deleteLocalOnlyPlaylist(playlistInfo.id)
                    onBack()
                    sharedViewModel.markPlaylistDeleted(playlistInfo)
                    return@launch
                }

                val settings = datastoreRepository.getSettings()
                if (settings.cookies.isEmpty()) {
                    throw Exception(application.getString(R.string.failed_get_to_login_cookies))
                }

                playlistRepository.delete(playlistInfo, settings)
                    .collect { apiResult ->
                        _uiState.update { _ ->
                            _uiState.value.copy(
                                screenState = when (apiResult) {
                                    is ApiResult.Error -> {
                                        ScreenState.Error(Exception(application.getString(R.string.failed_delete_playlist)))
                                    }

                                    ApiResult.Loading -> ScreenState.Loading(playlistInfo)
                                    is ApiResult.Success -> {
                                        onBack()
                                        sharedViewModel.markPlaylistDeleted(
                                            playlistInfo
                                        )
                                        ScreenState.Success(Playlist(PlaylistInfo()))
                                    }
                                }
                            )
                        }
                    }

            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
                _uiState.update {
                    _uiState.value.copy(
                        screenState = ScreenState.Error(ex)
                    )
                }
            }
        }
    }

    fun deleteSongDownload(song: Song) {
        if (!song.downloaded) {
            return
        }
        viewModelScope.launch {
            downloadRepository.deleteSong(song)
        }
    }
    fun removeFromLibrary(onBack: () -> Unit) {
        viewModelScope.launch {
            try {
                val settings = datastoreRepository.getSettings()
                if (settings.cookies.isEmpty()) {
                    throw Exception(application.getString(R.string.failed_get_to_login_cookies))
                }

                playlistRepository.removeFromLibrary(playlistInfo, settings)
                    .collect { apiResult ->
                        _uiState.update { _ ->
                            _uiState.value.copy(
                                screenState = when (apiResult) {
                                    is ApiResult.Error -> {
                                        ScreenState.Error(Exception(application.getString(R.string.failed_remove_from_library)))
                                    }

                                    ApiResult.Loading -> ScreenState.Loading(playlistInfo)
                                    is ApiResult.Success -> {
                                        onBack()
                                        sharedViewModel.markPlaylistDeleted(
                                            playlistInfo
                                        )
                                        ScreenState.Success(Playlist(PlaylistInfo()))
                                    }
                                }
                            )
                        }
                    }

            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
                _uiState.update {
                    _uiState.value.copy(
                        screenState = ScreenState.Error(ex)
                    )
                }
            }
        }
    }

    fun deleteLocalPlaylist(context: Context) {
        val playlist = getPlaylist() ?: return
        viewModelScope.launch {
            downloadRepository.deletePlaylist(context, playlist)
            getPlaylistInfoAsync()
        }
    }

    fun unhidePlaylist() {
        val info = getCurrentPlaylistInfo() ?: return

        viewModelScope.launch {
            playlistRepository.unhidePlaylist(info).collect { result ->
                if (result is ApiResult.Success) {
                    sharedViewModel.requestPlaylistRefresh()
                    getPlaylistInfoAsync()
                }
            }
        }
    }

    fun hidePlaylist(onBack: () -> Unit) {
        val info = getCurrentPlaylistInfo() ?: return

        viewModelScope.launch {
            playlistRepository.hidePlaylist(info).collect { result ->
                if (result is ApiResult.Success) {
                    onBack()
                    sharedViewModel.requestPlaylistRefresh()
                }
            }
        }
    }

    fun cancelDownload() {
        if (!uiState.value.isDownloading) {
            return
        }
        val playlist = getPlaylist() ?: return
        viewModelScope.launch {
            downloadRepository.cancelPlaylistDownload(playlist)
        }
    }


    fun downloadSong(song: Song) {
        val playlist = getPlaylist() ?: return
        if (song.downloaded) {
            return
        }
        viewModelScope.launch {
            val settings = datastoreRepository.getSettings()
            downloadRepository.downloadSong(playlist, song, settings.downloadOnMetered)
        }
    }

    fun removeSongFromPlaylist(song: Song) {
        removeSongLocally(song)
        viewModelScope.launch {
            try {
                val settings = datastoreRepository.getSettings()
                if (!playlistInfo.isLocalPlaylist && settings.cookies.isEmpty()) {
                    throw Exception(application.getString(R.string.failed_get_to_login_cookies))
                }

                val result = playlistRepository.toggleSongInPlaylist(
                    playlistId = playlistInfo.id,
                    song = song,
                    settings = settings,
                    currentlyContains = true,
                ).firstOrNull { it is ApiResult.Success }

                if (result == null) {
                    throw Exception(application.getString(R.string.failed_remove_song_from_playlist))
                }

                sharedViewModel.requestPlaylistRefresh()
            } catch (ex: Exception) {
                printe(message = ex.toString(), exception = ex)
                _uiState.update { currentState ->
                    currentState.copy(screenState = ScreenState.Error(ex))
                }
            }
        }
    }

    private fun removeSongLocally(song: Song) {
        _uiState.update { currentState ->
            val screenState = currentState.screenState
            if (screenState is ScreenState.Success) {
                currentState.copy(
                    screenState = screenState.copy(
                        playlist = screenState.playlist.copy(
                            songs = screenState.playlist.songs.filterNot { it.uid == song.uid }
                        )
                    )
                )
            } else {
                currentState
            }
        }
    }

    private suspend fun getPlaylistInfoAsync() {
        try {
            val settings = datastoreRepository.getSettings()

            _uiState.update { currentState ->
                currentState.copy(
                    isLoggedIn = settings.cookies.isNotEmpty()
                )
            }

            playlistRepository.retrieveOne(
                Playlist(playlistInfo),
                settings,
                onProgress = { loadedCount ->
                    _uiState.update { currentState ->
                        currentState.copy(loadedSongsCount = loadedCount)
                    }
                }
            ).collect { apiResult ->
                _uiState.update { currentState ->
                    currentState.copy(
                        loadedSongsCount = when (apiResult) {
                            is ApiResult.Error -> currentState.loadedSongsCount
                            ApiResult.Loading -> 0
                            is ApiResult.Success -> apiResult.data.songs.size
                        },
                        screenState = when (apiResult) {
                            is ApiResult.Error -> {
                                ScreenState.Error(apiResult.exception)
                            }

                            ApiResult.Loading -> {
                                ScreenState.Loading(playlistInfo)
                            }

                            is ApiResult.Success -> {
                                ScreenState.Success(
                                    playlist = apiResult.data
                                )
                            }
                        }
                    )
                }
            }
        } catch (ex: Exception) {
            printe(message = ex.toString(), exception = ex)
            _uiState.update {
                _uiState.value.copy(
                    screenState = ScreenState.Error(ex)
                )
            }
        }

    }

    private fun updatePlaylistFrom(oldPlaylist: Playlist, updatedPlaylist: Playlist?): Playlist {
        if (updatedPlaylist == null) {
            return oldPlaylist
        }
        val localMap = updatedPlaylist.songs.associateBy { it.youtubeId }
        val mergedSongs = oldPlaylist.songs.map { remoteSong ->
            localMap[remoteSong.youtubeId]?.let { localSong ->
                val merged = remoteSong.copy(
                    audioFilePath = localSong.audioFilePath,
                    thumbnailPath = localSong.thumbnailPath
                )
                if (merged.audioFilePath == remoteSong.audioFilePath &&
                    merged.thumbnailPath == remoteSong.thumbnailPath
                ) {
                    remoteSong
                } else {
                    merged.copy(uid = Uuid.random().toString())
                }
            } ?: remoteSong
        }
        return oldPlaylist.copy(songs = mergedSongs)
    }

    private fun getPlaylist(): Playlist? {
        val screenState = _uiState.value.screenState
        if (screenState !is ScreenState.Success) {
            return null
        }
        return screenState.playlist
    }

    private fun getCurrentPlaylistInfo(): PlaylistInfo? {
        return when (val screenState = _uiState.value.screenState) {
            is ScreenState.Success -> screenState.playlist.info
            is ScreenState.Loading -> screenState.playlistInfo
            is ScreenState.Error -> null
        }
    }

    companion object {
        fun Factory(
            playlistInfo: PlaylistInfo,
            sharedViewModel: SharedViewModel,
            application: Application
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    val container = application.appContainer
                    PlaylistViewModel(
                        playlistInfo = playlistInfo,
                        sharedViewModel = sharedViewModel,
                        application = application,
                        playlistRepository = container.playlistRepository,
                        localPlaylistRepository = container.database.playlistRepository(),
                        datastoreRepository = container.datastoreRepository,
                        downloadRepository = container.downloadRepository,
                    )
                }
            }
    }
}