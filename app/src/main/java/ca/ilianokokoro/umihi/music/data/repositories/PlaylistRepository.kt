package ca.ilianokokoro.umihi.music.data.repositories

import android.content.Context
import ca.ilianokokoro.umihi.music.R
import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.helpers.LogHelper.printe
import ca.ilianokokoro.umihi.music.data.datasources.PlaylistDataSource
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalPlaylistDataSource
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalSongDataSource
import ca.ilianokokoro.umihi.music.data.datasources.local.PlaybackHistoryDao
import ca.ilianokokoro.umihi.music.extensions.toException
import ca.ilianokokoro.umihi.music.models.AddToPlaylistOption
import ca.ilianokokoro.umihi.music.models.Playlist
import ca.ilianokokoro.umihi.music.models.PlaylistDownloadState
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.PlaylistSongCrossRef
import ca.ilianokokoro.umihi.music.models.PlaylistType
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.models.enums.Privacy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class PlaylistRepository(
    private val context: Context,
    private val playlistDataSource: PlaylistDataSource,
    private val localPlaylistDataSource: LocalPlaylistDataSource,
    private val localSongDataSource: LocalSongDataSource,
    private val historyDao: PlaybackHistoryDao,
) {

    suspend fun getDownloadedSongsCount(): Int =
        localSongDataSource.countDownloadedSongs()

    suspend fun getHistoryCount(): Int = historyDao.count()

    suspend fun clearHistory() = historyDao.clearAll()

    fun getDownloadedSongsCountFlow(): Flow<Int> =
        localSongDataSource.countDownloadedSongsFlow()

    fun retrieveAll(settings: UmihiSettings): Flow<ApiResult<List<PlaylistInfo>>> {
        return flow {
            emit(ApiResult.Loading)
            val localOnlyPlaylists = try {
                withTimeout(10.seconds) {
                    localPlaylistDataSource
                        .fetchLocalPlaylists()
                        .map { playlist ->
                            playlist.info.copy(downloadState = playlist.downloadState)
                                .apply { songCount = playlist.songs.size }
                        }
                }
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) {
                    throw e
                }
                printe(message = "Failed to fetch local playlists", exception = e)
                emptyList()
            }

            if (settings.offlineMode) {
                val downloadedPlaylists = try {
                    withTimeout(10.seconds) {
                        localPlaylistDataSource
                            .fetchVisiblePlaylists()
                            .filter { it.info.type != PlaylistType.LOCAL && it.songs.any { s -> s.downloaded } }
                            .map { it.toLocalPlaylistInfo() }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException && e !is TimeoutCancellationException) {
                        throw e
                    }
                    printe(message = "Failed to fetch offline playlists", exception = e)
                    emptyList()
                }
                emit(ApiResult.Success(localOnlyPlaylists + downloadedPlaylists))
                return@flow
            }
            try {
                val remotePlaylists = if (settings.cookies.isEmpty()) {
                    emptyList()
                } else {
                    withTimeout(15.seconds) {
                        playlistDataSource.retrieveAll(settings)
                    }
                }
                val localPlaylistInfos = try {
                    withTimeout(10.seconds) {
                        localPlaylistDataSource.fetchPlaylistInfos()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException && e !is TimeoutCancellationException) {
                        throw e
                    }
                    printe(message = "Failed to fetch local playlist infos", exception = e)
                    emptyList()
                }
                val hiddenIds = localPlaylistInfos
                    .filter { it.hidden }
                    .map { it.id }
                    .toSet()
                val downloadStates = localPlaylistInfos.associate { it.id to it.downloadState }
                val remoteMapped = remotePlaylists
                    .filter { it.id !in hiddenIds }
                    .map { playlist ->
                        playlist.withDownloadState(
                            downloadStates[playlist.id]
                                ?: PlaylistDownloadState.NOT_DOWNLOADED
                        )
                    }
                emit(ApiResult.Success(localOnlyPlaylists + remoteMapped))
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) {
                    throw e
                }
                val localPlaylists = try {
                    withTimeout(10.seconds) {
                        localPlaylistDataSource
                            .fetchVisiblePlaylists()
                            .filter { it.info.type != PlaylistType.LOCAL }
                            .map { it.toLocalPlaylistInfo() }
                    }
                } catch (dbEx: Exception) {
                    if (dbEx is CancellationException && dbEx !is TimeoutCancellationException) {
                        throw dbEx
                    }
                    printe(message = "Failed to fetch cached visible playlists", exception = dbEx)
                    emptyList()
                }
                emit(ApiResult.Success(localOnlyPlaylists + localPlaylists))
            }
        }.flowOn(Dispatchers.IO)
    }

    fun retrieveOne(
        playlist: Playlist,
        settings: UmihiSettings,
        onProgress: (Int) -> Unit = {}
    ): Flow<ApiResult<Playlist>> {
        return flow {
            emit(ApiResult.Loading)

            if (playlist.info.id == Constants.Downloads.DOWNLOADED_PLAYLIST_ID) {
                val downloadedSongs = localSongDataSource.getDownloadedSongs()
                emit(ApiResult.Success(Playlist(info = playlist.info, songs = downloadedSongs)))
                return@flow
            }

            if (playlist.info.isHistoryPlaylist) {
                val historySongs = historyDao.getRecent(100).map { entry ->
                    val local = localSongDataSource.getSong(entry.youtubeId)
                    entry.toSong().copy(
                        thumbnailPath = local?.thumbnailPath,
                        audioFilePath = local?.audioFilePath
                    )
                }
                emit(ApiResult.Success(Playlist(info = playlist.info, songs = historySongs)))
                return@flow
            }

            if (playlist.info.isLocalPlaylist) {
                val localPlaylist = localPlaylistDataSource.getPlaylistById(playlist.info.id)
                if (localPlaylist != null) {
                    emit(
                        ApiResult.Success(
                            if (settings.offlineMode) {
                                localPlaylist.copy(songs = localPlaylist.songs.filter { it.downloaded })
                            } else {
                                localPlaylist
                            }
                        )
                    )
                } else {
                    emit(ApiResult.Error(Exception(context.getString(R.string.no_playlists_found))))
                }
                return@flow
            }

            if (settings.offlineMode) {
                val localPlaylist = localPlaylistDataSource.getPlaylistById(playlist.info.id)
                if (localPlaylist != null) {
                    emit(
                        ApiResult.Success(
                            localPlaylist.copy(
                                songs = localPlaylist.songs.filter { it.downloaded }
                            )
                        )
                    )
                } else {
                    emit(
                        ApiResult.Error(
                            Exception(context.getString(R.string.playlist_not_downloaded))
                        )
                    )
                }
                return@flow
            }

            try {
                val remotePlaylist = playlistDataSource.retrieveOne(playlist, settings, onProgress)
                val localPlaylist = localPlaylistDataSource.getPlaylistById(playlist.info.id)
                val mergedPlaylist = updateDownloadState(
                    mergeWithLocal(remotePlaylist, localPlaylist),
                    localPlaylist
                )
                if (localPlaylist != null && localPlaylist.info.shouldBeDownloaded) {
                    try {
                        syncLocalPlaylist(mergedPlaylist)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        printe(message = "Error syncing local playlist", exception = e)
                    }
                }
                emit(ApiResult.Success(mergedPlaylist))
            } catch (e: Exception) {
                if (e is CancellationException) {
                    throw e
                }
                val localPlaylist = localPlaylistDataSource.getPlaylistById(playlist.info.id)
                if (localPlaylist != null) {
                    emit(
                        ApiResult.Success(
                            localPlaylist.copy(songs = localPlaylist.songs.filter { it.downloaded })
                        )
                    )
                } else {
                    emit(ApiResult.Error(e.toException()))
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    fun create(
        title: String,
        description: String,
        privacy: Privacy,
        settings: UmihiSettings,
        songs: List<Song> = emptyList(),
    ): Flow<ApiResult<PlaylistInfo?>> {
        return flow {
            emit(ApiResult.Loading)
            emit(
                ApiResult.Success(
                    playlistDataSource.create(title, description, privacy, songs, settings)
                )
            )
        }.flowOn(Dispatchers.IO)
    }

    suspend fun createLocalPlaylist(
        title: String,
        songs: List<Song> = emptyList(),
    ): PlaylistInfo = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val id = "${Constants.LocalPlaylists.ID_PREFIX}${Uuid.random()}"
        val coverHref = songs.firstOrNull()?.let { it.thumbnailPath ?: it.thumbnailHref }.orEmpty()
        val info = PlaylistInfo(
            id = id,
            title = title,
            coverHref = coverHref,
            type = PlaylistType.LOCAL,
        ).apply {
            songCount = songs.size
        }
        val existingMap = if (songs.isNotEmpty()) {
            localSongDataSource.getSongsByYoutubeIds(songs.map { it.youtubeId })
                .associateBy { it.youtubeId }
        } else {
            emptyMap()
        }
        val mergedSongs = songs.distinctBy { it.youtubeId }.map { song ->
            existingMap[song.youtubeId]?.let { local ->
                song.copy(
                    thumbnailPath = local.thumbnailPath ?: song.thumbnailPath,
                    audioFilePath = local.audioFilePath ?: song.audioFilePath,
                    streamUrl = local.streamUrl ?: song.streamUrl,
                    isLiked = local.isLiked ?: song.isLiked,
                )
            } ?: song
        }
        localPlaylistDataSource.insertPlaylistWithSongs(Playlist(info = info, songs = mergedSongs))
        info
    }

    suspend fun updateLocalPlaylistTitle(playlistId: String, title: String) =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            localPlaylistDataSource.updateTitle(playlistId, title)
        }

    suspend fun deleteLocalOnlyPlaylist(playlistId: String) =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            localPlaylistDataSource.deleteFullPlaylist(playlistId)
        }

    fun retrieveAddToPlaylistOptions(
        videoId: String,
        settings: UmihiSettings
    ): Flow<ApiResult<List<AddToPlaylistOption>>> {
        return flow {
            emit(ApiResult.Loading)
            val localOptions = localPlaylistDataSource.fetchLocalPlaylists().map { playlist ->
                AddToPlaylistOption(
                    playlistId = playlist.info.id,
                    title = playlist.info.title,
                    subtitle = context.getString(R.string.local_playlist_label),
                    thumbnailUrl = (playlist.info.coverPath ?: playlist.info.coverHref)
                        .takeIf { it.isNotBlank() },
                )
            }
            val remoteOptions = if (settings.cookies.isEmpty() || settings.offlineMode) {
                emptyList()
            } else {
                runCatching {
                    playlistDataSource.retrieveAddToPlaylistOptions(videoId, settings)
                }.getOrDefault(emptyList())
            }
            emit(ApiResult.Success(localOptions + remoteOptions))
        }.flowOn(Dispatchers.IO)
    }

    fun toggleSongInPlaylist(
        playlistId: String,
        song: Song,
        settings: UmihiSettings,
        currentlyContains: Boolean,
    ): Flow<ApiResult<Unit>> {
        return flow {
            emit(ApiResult.Loading)
            if (playlistId.startsWith(Constants.LocalPlaylists.ID_PREFIX)) {
                if (currentlyContains) {
                    localPlaylistDataSource.deleteCrossRef(playlistId, song.youtubeId)
                } else {
                    val existing = localSongDataSource.getSong(song.youtubeId)
                    val merged = existing?.let {
                        song.copy(
                            thumbnailPath = it.thumbnailPath ?: song.thumbnailPath,
                            audioFilePath = it.audioFilePath ?: song.audioFilePath,
                            streamUrl = it.streamUrl ?: song.streamUrl,
                            isLiked = it.isLiked ?: song.isLiked,
                        )
                    } ?: song
                    localSongDataSource.create(merged)
                    localPlaylistDataSource.insertCrossRefs(
                        listOf(PlaylistSongCrossRef(playlistId = playlistId, songId = song.youtubeId))
                    )
                }
                emit(ApiResult.Success(Unit))
                return@flow
            }
            if (currentlyContains) {
                val setVideoId = song.setVideoId
                    ?: playlistDataSource.findSetVideoId(playlistId, song.youtubeId, settings)
                playlistDataSource.edit(
                    playlistId = playlistId,
                    settings = settings,
                    videosToRemove = listOf(song.youtubeId to setVideoId),
                )
            } else {
                playlistDataSource.edit(
                    playlistId = playlistId,
                    settings = settings,
                    videoIdsToAdd = listOf(song.youtubeId),
                )
            }
            emit(ApiResult.Success(Unit))
        }.flowOn(Dispatchers.IO)
    }

    fun delete(
        playlist: PlaylistInfo,
        settings: UmihiSettings
    ): Flow<ApiResult<Unit>> {
        return flow {
            emit(ApiResult.Loading)
            emit(ApiResult.Success(playlistDataSource.delete(playlist, settings)))
        }.flowOn(Dispatchers.IO)
    }

    fun removeFromLibrary(
        playlist: PlaylistInfo,
        settings: UmihiSettings
    ): Flow<ApiResult<Unit>> {
        return flow {
            emit(ApiResult.Loading)
            emit(ApiResult.Success(playlistDataSource.removeFromLibrary(playlist, settings)))
        }.flowOn(Dispatchers.IO)
    }

    fun hidePlaylist(playlist: PlaylistInfo): Flow<ApiResult<Unit>> {
        return flow {
            emit(ApiResult.Loading)

            localPlaylistDataSource.insertPlaylist(
                playlist.copy(
                    hidden = true,
                    coverPath = playlist.coverPath ?: getStoredCoverPath(playlist.id)
                )
            )

            emit(ApiResult.Success(Unit))
        }.flowOn(Dispatchers.IO)
    }

    fun unhidePlaylist(playlist: PlaylistInfo): Flow<ApiResult<Unit>> {
        return flow {
            emit(ApiResult.Loading)

            localPlaylistDataSource.insertPlaylist(
                playlist.copy(
                    hidden = false,
                    coverPath = playlist.coverPath ?: getStoredCoverPath(playlist.id)
                )
            )

            emit(ApiResult.Success(Unit))
        }.flowOn(Dispatchers.IO)
    }

    private suspend fun getStoredCoverPath(playlistId: String): String? =
        localPlaylistDataSource.getPlaylistById(playlistId)?.info?.coverPath

    fun edit(
        playlistId: String,
        settings: UmihiSettings,
        title: String? = null,
        description: String? = null,
        privacy: Privacy? = null,
        videoIdsToAdd: List<String>? = null,
        videosToRemove: List<Pair<String, String?>>? = null,
    ): Flow<ApiResult<Unit>> {
        return flow {
            emit(ApiResult.Loading)
            emit(
                ApiResult.Success(
                    playlistDataSource.edit(
                        playlistId = playlistId,
                        settings = settings,
                        title = title,
                        description = description,
                        privacy = privacy,
                        videoIdsToAdd = videoIdsToAdd,
                        videosToRemove = videosToRemove,
                    )
                )
            )
        }.flowOn(Dispatchers.IO)
    }

    private fun Playlist.toLocalPlaylistInfo(): PlaylistInfo =
        info.copy(downloadState = downloadState)
            .apply { songCount = songs.count { it.downloaded } }

    private suspend fun updateDownloadState(
        playlist: Playlist,
        localPlaylist: Playlist?
    ): Playlist {
        val downloadState = playlist.downloadState
        if (localPlaylist != null && localPlaylist.info.downloadState != downloadState) {
            localPlaylistDataSource.updateDownloadState(playlist.info.id, downloadState)
        }
        return playlist.copy(info = playlist.info.withDownloadState(downloadState))
    }

    private fun PlaylistInfo.withDownloadState(
        downloadState: PlaylistDownloadState
    ): PlaylistInfo {
        val info = copy(downloadState = downloadState)
        info.songCount = songCount
        return info
    }

    private fun mergeWithLocal(remotePlaylist: Playlist, localPlaylist: Playlist?): Playlist {
        if (localPlaylist == null) {
            return remotePlaylist
        }
        val localMap = localPlaylist.songs.associateBy { it.youtubeId }
        val mergedSongs = remotePlaylist.songs.map { remoteSong ->
            val localCopy = localMap[remoteSong.youtubeId]?.copy(uid = Uuid.random().toString())
            if (localCopy != null) {
                remoteSong.setVideoId?.let { localCopy.setVideoId = it }
                localCopy
            } else {
                remoteSong
            }
        }
        return remotePlaylist.copy(
            info = remotePlaylist.info.copy(
                hidden = localPlaylist.info.hidden,
                shouldBeDownloaded = localPlaylist.info.shouldBeDownloaded,
                downloadState = localPlaylist.info.downloadState,
                coverPath = localPlaylist.info.coverPath ?: remotePlaylist.info.coverPath
            ).apply { songCount = remotePlaylist.info.songCount },
            songs = mergedSongs
        )
    }

    private suspend fun syncLocalPlaylist(playlist: Playlist) {
        val mergedSongs = playlist.songs
        if (mergedSongs.isEmpty()) {
            localPlaylistDataSource.syncPlaylistWithSongs(playlist)
            return
        }

        val savedSongs = localSongDataSource
            .getSongsByYoutubeIds(mergedSongs.map { it.youtubeId })
            .associateBy { it.youtubeId }

        val preservedSongs = mergedSongs.map { song ->
            val saved = savedSongs[song.youtubeId] ?: return@map song
            song.copy(
                thumbnailPath = saved.thumbnailPath ?: song.thumbnailPath,
                audioFilePath = saved.audioFilePath ?: song.audioFilePath,
                streamUrl = saved.streamUrl ?: song.streamUrl,
                isLiked = saved.isLiked ?: song.isLiked,
            )
        }

        localPlaylistDataSource.syncPlaylistWithSongs(playlist.copy(songs = preservedSongs))
    }
}
