package ca.ilianokokoro.umihi.music.models.enums

import androidx.annotation.StringRes
import ca.ilianokokoro.umihi.music.R

enum class SearchFilter(
    @param:StringRes val labelRes: Int,
    val params: String,
    val returnsPlaylists: Boolean,
) {
    SONGS(R.string.search_filter_songs, "EgWKAQIIAWoSEAMQBBAQEAUQFRAKEAkQERAO", false),
    VIDEOS(R.string.search_filter_videos, "EgWKAQIQAWoSEAMQBBAQEAUQFRAKEAkQERAO", false),
    ALBUMS(R.string.search_filter_albums, "EgWKAQIYAWoSEAMQBBAQEAUQFRAKEAkQERAO", true),
    PLAYLISTS(R.string.search_filter_playlists, "EgWKAQIoAWoSEAMQBBAQEAUQFRAKEAkQERAO", true);
}
