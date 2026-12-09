package ca.ilianokokoro.umihi.music.core.youtube

import ca.ilianokokoro.umihi.music.models.AddToPlaylistOption
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

object YoutubePlaylistParser {
    fun extractPlaylistMetadata(jsonString: String): Pair<String?, String?> =
        YoutubePlaylistListParser.extractPlaylistMetadata(jsonString)

    fun getSongInfo(songMap: JsonElement, songInfoIndex: SongInfoType): String =
        YoutubePlaylistSongsParser.getSongInfo(songMap, songInfoIndex)

    suspend fun extractPlaylists(
        jsonString: String,
        settings: UmihiSettings
    ): List<PlaylistInfo> = YoutubePlaylistListParser.extractPlaylists(jsonString, settings)

    fun extractAddToPlaylistOptions(jsonString: String): List<AddToPlaylistOption> =
        YoutubeAddToPlaylistParser.extractAddToPlaylistOptions(jsonString)

    fun extractTrackCount(runs: JsonArray?): Int? =
        YoutubePlaylistListParser.extractTrackCount(runs)

    fun extractCreatedPlaylist(jsonString: String): PlaylistInfo? =
        YoutubePlaylistListParser.extractCreatedPlaylist(jsonString)

    suspend fun extractSongList(
        jsonString: String,
        settings: UmihiSettings,
        onProgress: (Int) -> Unit = {},
        fallbackThumbnail: String = "",
        fallbackArtists: String = "",
    ): List<Song> = YoutubePlaylistSongsParser.extractSongList(
        jsonString = jsonString,
        settings = settings,
        onProgress = onProgress,
        fallbackThumbnail = fallbackThumbnail,
        fallbackArtists = fallbackArtists,
    )

    fun extractSong(
        json: JsonElement,
        fallbackThumbnail: String = "",
        fallbackArtists: String = "",
    ): Song? = YoutubePlaylistSongsParser.extractSong(
        json = json,
        fallbackThumbnail = fallbackThumbnail,
        fallbackArtists = fallbackArtists,
    )
}
