package ca.ilianokokoro.umihi.music.data.repositories

import ca.ilianokokoro.umihi.music.core.ApiResult
import ca.ilianokokoro.umihi.music.data.datasources.SongDataSource
import ca.ilianokokoro.umihi.music.data.datasources.local.LocalSongDataSource
import ca.ilianokokoro.umihi.music.extensions.toException
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.enums.SearchFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

class SongRepository(
    private val songDataSource: SongDataSource = SongDataSource(),
    private val datastoreRepository: DatastoreRepository? = null,
    private val localSongDataSource: LocalSongDataSource? = null,
) {

    fun search(
        query: String,
        filter: SearchFilter = SearchFilter.SONGS,
    ): Flow<ApiResult<List<Song>>> {
        return flow {
            emit(ApiResult.Loading)
            val offlineMode = datastoreRepository?.getSettings()?.offlineMode == true
            if (offlineMode) {
                val localSongs = localSongDataSource?.searchDownloaded(query) ?: emptyList()
                emit(ApiResult.Success(localSongs))
            } else {
                val remoteSongs = songDataSource.search(query, filter)
                val localSongs = localSongDataSource
                    ?.getSongsByYoutubeIds(remoteSongs.map { it.youtubeId })
                    .orEmpty()
                val localById = localSongs.associateBy { it.youtubeId }
                emit(
                    ApiResult.Success(
                        remoteSongs.map { song ->
                            localById[song.youtubeId]?.let { local ->
                                song.copy(
                                    thumbnailPath = local.thumbnailPath,
                                    audioFilePath = local.audioFilePath
                                )
                            } ?: song
                        }
                    )
                )
            }
        }.catch { e ->
            emit(ApiResult.Error(e.toException()))
        }.flowOn(Dispatchers.IO)
    }

    fun searchPlaylists(
        query: String,
        filter: SearchFilter,
    ): Flow<ApiResult<List<PlaylistInfo>>> {
        return flow {
            emit(ApiResult.Loading)
            val offlineMode = datastoreRepository?.getSettings()?.offlineMode == true
            if (offlineMode) {
                emit(ApiResult.Success(emptyList()))
            } else {
                emit(ApiResult.Success(songDataSource.searchPlaylists(query, filter)))
            }
        }.catch { e ->
            emit(ApiResult.Error(e.toException()))
        }.flowOn(Dispatchers.IO)
    }

    fun searchAutocomplete(query: String): Flow<ApiResult<List<String>>> {
        return flow {
            emit(ApiResult.Loading)
            val offlineMode = datastoreRepository?.getSettings()?.offlineMode == true
            if (offlineMode) {
                emit(ApiResult.Success(listOf()))
            } else {
                emit(ApiResult.Success(songDataSource.searchAutoComplete(query)))
            }
        }.catch { e ->
            emit(ApiResult.Error(e.toException()))
        }.flowOn(Dispatchers.IO)
    }


    fun getSongInfo(songId: String): Flow<ApiResult<Song>> {
        return flow {
            emit(ApiResult.Loading)
            emit(ApiResult.Success(songDataSource.getSongInfo(songId)))
        }.catch { e ->
            emit(ApiResult.Error(e.toException()))
        }.flowOn(Dispatchers.IO)
    }
}