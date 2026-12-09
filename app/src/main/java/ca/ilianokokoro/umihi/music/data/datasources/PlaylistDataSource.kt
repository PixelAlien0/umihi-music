package ca.ilianokokoro.umihi.music.data.datasources

import ca.ilianokokoro.umihi.music.core.Constants
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeApiClient
import ca.ilianokokoro.umihi.music.core.youtube.YoutubeDataExtractor
import ca.ilianokokoro.umihi.music.models.AddToPlaylistOption
import ca.ilianokokoro.umihi.music.models.Playlist
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.models.enums.Privacy

class PlaylistDataSource {
    suspend fun retrieveAll(settings: UmihiSettings): List<PlaylistInfo> {
        return YoutubeDataExtractor.extractPlaylists(
            YoutubeApiClient.browse(
                Constants.YoutubeApi.Browse.PLAYLIST_BROWSE_ID,
                settings,
                //  fields = Constants.YoutubeApi.Browse.Fields.PLAYLISTS,
            ), settings
        )
    }

    suspend fun retrieveOne(
        playlist: Playlist,
        settings: UmihiSettings,
        onProgress: (Int) -> Unit = {}
    ): Playlist {
        val browseId = normalizeBrowseId(playlist.info.id)
        val response = YoutubeApiClient.browse(
            browseId,
            settings,
            //   fields = Constants.YoutubeApi.Browse.Fields.SONGS,
        )
        val updatedInfo = if (playlist.info.title.isBlank() || playlist.info.coverHref.isBlank()) {
            val (extractedTitle, extractedCover) = YoutubeDataExtractor.extractPlaylistMetadata(response)
            playlist.info.copy(
                title = playlist.info.title.ifBlank { extractedTitle.orEmpty() },
                coverHref = playlist.info.coverHref.ifBlank { extractedCover.orEmpty() },
            ).apply {
                songCount = playlist.info.songCount
            }
        } else {
            playlist.info
        }
        return playlist.copy(
            info = updatedInfo,
            songs = YoutubeDataExtractor.extractSongList(
                jsonString = response,
                settings = settings,
                onProgress = onProgress,
                fallbackThumbnail = updatedInfo.coverHref,
            )
        )
    }

    suspend fun create(
        title: String,
        description: String,
        privacy: Privacy,
        songs: List<Song> = listOf(),
        settings: UmihiSettings
    ): PlaylistInfo? {

        return YoutubeDataExtractor.extractCreatedPlaylist(
            YoutubeApiClient.createPlaylist(
                title = title,
                description = description,
                privacy = privacy,
                songs = songs,
                settings = settings
            )
        )
    }

    suspend fun delete(
        playlist: PlaylistInfo,
        settings: UmihiSettings
    ) {
        YoutubeApiClient.deletePlaylist(
            playlist,
            settings = settings
        )
    }

    suspend fun removeFromLibrary(
        playlist: PlaylistInfo,
        settings: UmihiSettings
    ) {
        YoutubeApiClient.removePlaylistFromLibrary(
            playlist,
            settings = settings
        )
    }

    suspend fun retrieveAddToPlaylistOptions(
        videoId: String,
        settings: UmihiSettings
    ): List<AddToPlaylistOption> {
        return YoutubeDataExtractor.extractAddToPlaylistOptions(
            YoutubeApiClient.getAddToPlaylists(
                videoId = videoId,
                settings = settings
            )
        )
    }

    suspend fun findSetVideoId(
        playlistId: String,
        videoId: String,
        settings: UmihiSettings
    ): String {
        val browseId = "VL${playlistId.removePrefix("VL")}"
        val playlist = retrieveOne(Playlist(PlaylistInfo(id = browseId)), settings)
        return playlist.songs
            .firstOrNull { it.youtubeId == videoId }
            ?.setVideoId
            ?: throw IllegalStateException("Track not found in playlist $browseId")
    }

    suspend fun edit(
        playlistId: String,
        settings: UmihiSettings,
        title: String? = null,
        description: String? = null,
        privacy: Privacy? = null,
        videoIdsToAdd: List<String>? = null,
        videosToRemove: List<Pair<String, String?>>? = null,
    ) {
        YoutubeApiClient.editPlaylist(
            playlistId = playlistId,
            settings = settings,
            title = title,
            description = description,
            privacy = privacy,
            videoIdsToAdd = videoIdsToAdd,
            videosToRemove = videosToRemove,
        )
    }

    companion object {
        fun normalizeBrowseId(id: String): String = when {
            id.startsWith("VL") ||
                id.startsWith("MPRE") ||
                id.startsWith("FEmusic_") ||
                id.startsWith("UC") ||
                id == Constants.Downloads.DOWNLOADED_PLAYLIST_ID -> id
            else -> "VL$id"
        }
    }
}
