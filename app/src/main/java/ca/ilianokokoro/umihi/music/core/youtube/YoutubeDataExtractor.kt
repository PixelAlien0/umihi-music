package ca.ilianokokoro.umihi.music.core.youtube

import android.content.Context
import ca.ilianokokoro.umihi.music.models.AddToPlaylistOption
import ca.ilianokokoro.umihi.music.models.PlaylistInfo
import ca.ilianokokoro.umihi.music.models.Song
import ca.ilianokokoro.umihi.music.models.UmihiSettings
import ca.ilianokokoro.umihi.music.models.youtube.MixPage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

@Volatile
var visitorData: String? = null

object YoutubeDataExtractor {
    fun extractYouTubeVideoId(url: String): String? =
        YoutubeUrlParser.extractYouTubeVideoId(url)

    fun extractYouTubePlaylistId(url: String): String? =
        YoutubeUrlParser.extractYouTubePlaylistId(url)

    fun extractPlaylistMetadata(jsonString: String): Pair<String?, String?> =
        YoutubePlaylistParser.extractPlaylistMetadata(jsonString)

    fun getBestThumbnailUrl(element: JsonElement?): String =
        YoutubeUrlParser.getBestThumbnailUrl(element)

    fun getSongInfo(songMap: JsonElement, songInfoIndex: SongInfoType): String =
        YoutubePlaylistParser.getSongInfo(songMap, songInfoIndex)

    suspend fun extractPlaylists(
        jsonString: String,
        settings: UmihiSettings
    ): List<PlaylistInfo> = YoutubePlaylistParser.extractPlaylists(jsonString, settings)

    fun extractAddToPlaylistOptions(jsonString: String): List<AddToPlaylistOption> =
        YoutubePlaylistParser.extractAddToPlaylistOptions(jsonString)

    fun extractTrackCount(runs: JsonArray?): Int? =
        YoutubePlaylistParser.extractTrackCount(runs)

    fun extractCreatedPlaylist(jsonString: String): PlaylistInfo? =
        YoutubePlaylistParser.extractCreatedPlaylist(jsonString)

    fun extractSearchAutocompleteResults(jsonString: String): List<String> =
        YoutubeSearchParser.extractSearchAutocompleteResults(jsonString)

    fun extractSearchResults(jsonString: String): List<Song> =
        YoutubeSearchParser.extractSearchResults(jsonString)

    fun extractPlaylistSearchResults(jsonString: String): List<PlaylistInfo> =
        YoutubeSearchParser.extractPlaylistSearchResults(jsonString)

    fun extractMixPage(jsonString: String): MixPage =
        YoutubeSearchParser.extractMixPage(jsonString)

    fun extractSongInfo(jsonString: String): Song =
        YoutubeSearchParser.extractSongInfo(jsonString)

    suspend fun extractSongList(
        jsonString: String,
        settings: UmihiSettings,
        onProgress: (Int) -> Unit = {},
        fallbackThumbnail: String = "",
        fallbackArtists: String = "",
    ): List<Song> = YoutubePlaylistParser.extractSongList(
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
    ): Song? = YoutubePlaylistParser.extractSong(
        json = json,
        fallbackThumbnail = fallbackThumbnail,
        fallbackArtists = fallbackArtists,
    )

    suspend fun getSongPlayerUrl(
        context: Context,
        song: Song,
        allowLocal: Boolean = false
    ): String = YoutubeStreamResolver.getSongPlayerUrl(context, song, allowLocal)

    fun <T> selectAudioFormatByBitrate(
        items: List<T>,
        bitrateSelector: (T) -> Int,
        maxBitrateBps: Int?,
    ): T? = YoutubeStreamResolver.selectAudioFormatByBitrate(items, bitrateSelector, maxBitrateBps)
}

enum class SongInfoType(val index: Int) {
    TITLE(0),
    ARTISTS(1),
}
